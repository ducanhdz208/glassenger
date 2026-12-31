package engine

import (
	"context"
	"database/sql"
	"strconv"
	"time"

	"go.mau.fi/whatsmeow/proto/waArmadilloApplication"
	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"

	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// What makes a chat unread. Three times belong to a chat: activity is when something last happened there, and orders the list. read_to is
// up to where it was read. news is the latest thing that somebody has yet to look at, and only news later than read_to makes a chat unread.
//
// Only two things are news: a message from somebody else that comes in live, and a chat of which Facebook itself says that more happened
// than was read. Whatever comes out of the past (the backup, a page of older messages, a chat found by searching) only raises activity.
// Up to 1.2.0 a chat was unread when activity was later than read_to, so an old chat became unread by being found.

const (
	// lately is how old something may be to be news when Facebook tells nothing about reading: a chat that nobody ever opened has no mark,
	// and neither have many that were read years ago.
	lately = 3 * day

	// sameMoment is how far Facebook's list and the encrypted connection may be apart about one message. The latter counts whole seconds.
	sameMoment = 10 * 1000
)

// pastIsRead repairs once what was unread for no reason. It is done while the column is added, so it never happens again. The last week is
// left as it was. Facebook is told nothing.
const pastIsRead = `
UPDATE glassenger_chats SET news = activity WHERE activity > read_to AND activity > (strftime('%s', 'now') - 7 * 86400) * 1000;
UPDATE glassenger_chats SET read_to = activity WHERE activity > read_to AND news = 0;`

// arrived tells a chat about a message that was stored.
func arrived(tx *sql.Tx, self int64, m message) error {
	const (
		own    = "?3"
		live   = "?5"
		sent   = "?6"
		secret = "type IN (15, 16)"
	)
	_, err := tx.Exec(`
		UPDATE glassenger_chats SET
			snippet = CASE WHEN ?1 >= activity THEN ?2 ELSE snippet END,
			activity = max(activity, ?1),
			-- Who says something has read what was there. While it is on its way it has the time of this phone, which may be wrong.
			read_to = CASE WHEN `+own+` AND `+sent+` THEN max(read_to, ?1) WHEN `+own+` THEN max(read_to, news) ELSE read_to END,
			news = CASE
				WHEN `+own+` OR ?1 <= read_to THEN news
				-- What Facebook gives out live is new, but without any mark it might also be an answer about something old.
				WHEN `+live+` AND (`+secret+` OR read_to > 0 OR ?1 > ?7) THEN max(news, ?1)
				-- Messages that were missed come as a page. Those after Facebook's mark that nobody knew of are new.
				WHEN NOT `+live+` AND NOT `+secret+` AND read_to > 0 AND ?1 > activity THEN max(news, ?1)
				ELSE news END
		WHERE id = ?4`,
		m.TS, m.line(), m.Sender == self, m.Chat, !m.Past && m.Kind != kindUnsent, m.State == stateSent, time.Now().UnixMilli()-lately)
	return err
}

// newsIn is when the last thing happened in a chat that Facebook describes, if it is something to look at. Otherwise it is 0, and the
// chat counts as read up to readTo.
func (a *applier) newsIn(t thread, id int64, known table.ThreadType) (news, readTo int64) {
	readTo = max(t.readTo, 0) // Facebook also writes -1 for "not known"
	switch {
	case t.activity <= readTo:
		return 0, readTo
	case t.lastSender != 0 && t.lastSender == a.self:
		return 0, t.activity
	case readTo == 0 && t.unread == 0 && t.activity < time.Now().UnixMilli()-lately:
		return 0, 0
	}
	if a.err == nil && (known.IsWhatsApp() || t.kind.IsWhatsApp()) {
		// Facebook only announces what the encrypted connection brings. The message may be here already, and read.
		var read, last int64
		_ = a.tx.QueryRow(`SELECT c.read_to, coalesce((SELECT max(ts) FROM glassenger_messages WHERE chat = c.id AND state = 0), 0) FROM glassenger_chats c WHERE c.id = ?`, id).Scan(&read, &last)
		if last > 0 && last <= read && t.activity-last < sameMoment {
			return 0, max(readTo, t.activity)
		}
	}
	return t.activity, readTo
}

// readUpTo takes Facebook's word that a chat was read, here or on another device.
func (a *applier) readUpTo(key, at int64) {
	if at > 0 {
		a.run(`UPDATE glassenger_chats SET read_to = max(read_to, ?1), told_to = max(told_to, ?1) WHERE id = ?2`, at, a.chat(key))
	}
}

// joined moves what is known about a chat to its other key, before the row of the first one is deleted.
func (a *applier) joined(key, chat int64) {
	var there int
	if a.err == nil {
		a.err = a.tx.QueryRow(`SELECT count(*) FROM glassenger_chats WHERE id = ?`, chat).Scan(&there)
	}
	if there == 0 {
		a.run(`UPDATE glassenger_chats SET id = ? WHERE id = ?`, chat, key)
		return
	}
	a.run(`UPDATE glassenger_chats SET read_to = max(glassenger_chats.read_to, o.read_to), told_to = max(glassenger_chats.told_to, o.told_to), news = max(glassenger_chats.news, o.news),
		activity = max(glassenger_chats.activity, o.activity), pinned = max(glassenger_chats.pinned, o.pinned), muted = CASE WHEN glassenger_chats.muted = 0 THEN o.muted ELSE glassenger_chats.muted END
		FROM (SELECT * FROM glassenger_chats WHERE id = ?1) o WHERE glassenger_chats.id = ?2`, key, chat)
	a.run(`DELETE FROM glassenger_chats WHERE id = ?`, key)
}

// Seen marks a chat as read, here and for the others in it.
func (e *Engine) Seen(chat string) {
	id := number(chat)
	go e.guard("faces", func() { e.fetchFaces(id) })
	go e.guard("cards", func() { e.lookAgain(id) })
	go e.guard("catch up", func() { e.catchUp(id) })
	go e.guard("pinned", func() { e.fetchMissingPins(id) })
	e.nowReading(id)
	e.unmark(id)
	kind, fbKey := e.store.chatType(id)
	go e.guard("warm", func() {
		if kind == table.UNKNOWN_THREAD_TYPE { // or the first message would have to wait for it
			kind = e.kindOf(id)
		}
		e.warm(id, kind)
	})
	var readTo, toldTo, news, latest, answered int64
	// Everything that is there was seen now. An own message that is still on its way has the time of this phone and does not count.
	if e.store.db.QueryRow(`
		SELECT read_to, told_to, news, max(news, CASE WHEN waiting >= activity THEN 0 ELSE activity END, last), own FROM (
			SELECT *, coalesce((SELECT max(ts) FROM glassenger_messages WHERE chat = c.id AND state <> 0), 0) AS waiting,
				coalesce((SELECT max(ts) FROM glassenger_messages WHERE chat = c.id AND state = 0), 0) AS last,
				coalesce((SELECT max(ts) FROM glassenger_messages WHERE chat = c.id AND state = 0 AND ts > 0 AND sender = ?2), 0) AS own
			FROM glassenger_chats c WHERE c.id = ?1)`, id, e.store.self.Load()).Scan(&readTo, &toldTo, &news, &latest, &answered) != nil {
		return
	}
	if latest <= readTo && latest <= toldTo {
		return
	}
	var unread map[waTypes.JID][]waTypes.MessageID
	if news > readTo {
		unread = e.notSeen(id, kind, max(readTo, answered))
	}
	e.writing.Lock()
	err := e.store.markRead(id, latest)
	e.writing.Unlock()
	if err != nil {
		return
	}
	if latest > readTo {
		e.listener.Changed("chats", "")
	}
	go e.guard("reading", func() { e.tellSeen(id, fbKey, latest, kind, unread) })
}

// notSeen are the messages of others since then, by who sent them. The latest are enough: nobody looks up how far back somebody has read.
func (e *Engine) notSeen(chat int64, kind table.ThreadType, since int64) map[waTypes.JID][]waTypes.MessageID {
	unread := make(map[waTypes.JID][]waTypes.MessageID)
	rows, err := e.store.db.Query(`SELECT id, sender FROM glassenger_messages WHERE chat = ? AND ts > ? AND sender <> ? ORDER BY ts DESC LIMIT 60`, chat, since, e.store.self.Load())
	if err != nil {
		return nil
	}
	defer rows.Close()
	for rows.Next() {
		var message string
		var sender int64
		if rows.Scan(&message, &sender) == nil {
			var from waTypes.JID // stays empty between two people
			if kind == table.ENCRYPTED_OVER_WA_GROUP {
				from = waTypes.JID{User: strconv.FormatInt(sender, 10), Server: waTypes.MessengerServer}
			}
			unread[from] = append(unread[from], message)
		}
	}
	return unread
}

// toldFacebook remembers how far Facebook knows that a chat was read. If it did not hear it, it is told again when the chat is next opened.
func (e *Engine) toldFacebook(chat, upTo int64) {
	e.writing.Lock()
	defer e.writing.Unlock()
	_, _ = e.store.db.Exec(`UPDATE glassenger_chats SET told_to = max(told_to, ?) WHERE id = ?`, upTo, chat)
}

const (
	catchUpEvery  = 3 * time.Minute // a chat in which nothing seems to be missing
	catchUpBehind = 4 * time.Second // one in which something is
)

// caught is when a chat was last checked for missed messages, and what its latest sign of life was then.
type caught struct {
	at       time.Time
	activity int64
}

// lastWord is when Facebook says that something last happened in a chat, and when the latest message is from that is stored.
func (s *archive) lastWord(chat int64) (kind table.ThreadType, activity, newest int64, err error) {
	err = s.db.QueryRow(`SELECT c.type, c.activity, coalesce((SELECT max(ts) FROM glassenger_messages WHERE chat = c.id AND state = 0), 0) FROM glassenger_chats c WHERE c.id = ?`, chat).Scan(&kind, &activity, &newest)
	return
}

// lacks tells whether Facebook knows of something later than what is stored. Encrypted messages carry whole seconds, Facebook's list counts
// in thousandths: without the allowance each of these chats would always seem to lack something.
func lacks(kind table.ThreadType, activity, newest int64) bool {
	if kind.IsWhatsApp() {
		return activity-newest > sameMoment
	}
	return activity > newest
}

// isBehind reports whether something seems to be missing in a chat.
func (e *Engine) isBehind(chat int64) bool {
	if chat == 0 {
		return false
	}
	kind, activity, newest, err := e.store.lastWord(chat)
	return err == nil && lacks(kind, activity, newest)
}

// catchUp pulls the latest messages of a chat, so that gaps from a time without connection or a message that could not be read are closed.
func (e *Engine) catchUp(chat int64) {
	kind, activity, newest, err := e.store.lastWord(chat)
	if chat == 0 || err != nil || inCommunity(kind) || kind == table.UNKNOWN_THREAD_TYPE { // community chats are asked for by openCommunity
		return
	}
	client, _ := e.clients()
	if client == nil && e.pretend == nil || !e.mayCatchUp(chat, activity, lacks(kind, activity, newest), time.Now()) {
		return
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	if kind.IsWhatsApp() {
		if e.historyState() == HistoryOpen {
			_ = e.recentSecret(ctx, client, chat, kind, 25)
		}
		return
	}
	news, err := e.execute(ctx, &socket.CreateThreadTask{ThreadFBID: chat, SyncGroup: 1})
	if err != nil {
		e.log.Err(err).Msg("Could not catch up a chat")
		e.caughtUp.Delete(chat)
		return
	}
	e.take(news)
	e.fillHole(ctx, chat)
}

// hasHole reports whether messages are known to be missing in the middle of a normal chat, see hole.
func (e *Engine) hasHole(chat int64) (is bool) {
	return chat != 0 && e.store.db.QueryRow(`SELECT EXISTS (SELECT 1 FROM glassenger_holes WHERE chat = ?)`, chat).Scan(&is) == nil && is
}

// expectMore writes down that something may lie before the messages of an answer that tells only the end of each chat. Facebook mostly says so
// itself, with the range of what it gives. Where it does not, nobody would ask for the others that were said in the same moment.
func (e *Engine) expectMore(news *table.LSTable) {
	known := make(map[int64]bool)
	for _, r := range news.LSInsertNewMessageRange {
		known[r.ThreadKey] = true
	}
	for _, m := range news.LSUpsertMessage {
		known[m.ThreadKey] = true
	}
	first := make(map[int64]*table.LSInsertNewMessageRange)
	for _, m := range news.LSInsertMessage {
		if r := first[m.ThreadKey]; known[m.ThreadKey] {
			continue
		} else if r == nil {
			first[m.ThreadKey] = &table.LSInsertNewMessageRange{ThreadKey: m.ThreadKey, MinTimestampMs: m.TimestampMs, MinMessageId: m.MessageId, MaxTimestampMs: m.TimestampMs, HasMoreBefore: true}
		} else if m.TimestampMs < r.MinTimestampMs {
			r.MinTimestampMs, r.MinMessageId = m.TimestampMs, m.MessageId
		} else {
			r.MaxTimestampMs = max(r.MaxTimestampMs, m.TimestampMs)
		}
	}
	if len(first) == 0 {
		return
	}
	e.writing.Lock()
	defer e.writing.Unlock()
	_ = e.store.write(func(tx *sql.Tx) error {
		a := applier{tx: tx, self: e.store.self.Load(), changed: make(map[int64]bool)}
		for _, r := range first {
			a.hole(r)
		}
		return a.err
	})
}

// isMuted reports whether somebody wants to hear nothing of a chat.
func (s *archive) isMuted(chat int64) (is bool) {
	_ = s.db.QueryRow(`SELECT muted < 0 OR muted > ? FROM glassenger_chats WHERE id = ?`, time.Now().UnixMilli(), chat).Scan(&is)
	return
}

const mostRounds = 8 // of bringing what is missing; by then a chat is either whole or Facebook does not have it

// bringUp fetches what is missing in a chat, and comes back for what it may not ask for yet. Without that, whatever was said within the few
// seconds after a look stayed away until something else happened there: until the person answered, and then it appeared above their words.
func (e *Engine) bringUp(ctx context.Context, chat int64) {
	e.lock.Lock()
	if _, on := e.bringing[chat]; on || chat == 0 {
		if on {
			e.bringing[chat] = true
		}
		e.lock.Unlock()
		return
	}
	if e.bringing == nil {
		e.bringing = make(map[int64]bool)
	}
	e.bringing[chat] = false
	e.lock.Unlock()
	for round := 1; ; round++ {
		e.bringOnce(ctx, chat)
		e.lock.Lock()
		if !e.bringing[chat] || round == mostRounds || ctx.Err() != nil {
			delete(e.bringing, chat)
			e.lock.Unlock()
			return
		}
		e.bringing[chat] = false
		e.lock.Unlock()
	}
}

func (e *Engine) bringOnce(ctx context.Context, chat int64) {
	if e.hasHole(chat) {
		short, cancel := context.WithTimeout(e.log.WithContext(ctx), 30*time.Second)
		e.fillHole(short, chat)
		cancel()
	}
	kind, activity, newest, err := e.store.lastWord(chat)
	if err != nil || !lacks(kind, activity, newest) {
		return
	}
	if known, ok := e.caughtUp.Load(chat); ok {
		last := known.(caught)
		if last.activity == activity && time.Since(last.at) < catchUpEvery {
			return // the last look was after the same thing
		}
		pause(ctx, catchUpBehind-time.Since(last.at))
	}
	if ctx.Err() == nil && e.isBehind(chat) {
		e.catchUp(chat)
	}
}

const mostPages = 6 // of a hole at a time; the rest follows when the chat is opened again

// fillHole asks for what is missing in the middle of a normal chat, see hole.
func (e *Engine) fillHole(ctx context.Context, chat int64) {
	for range mostPages {
		task := &socket.FetchMessagesTask{ThreadKey: chat, SyncGroup: 1}
		if e.store.db.QueryRow(`SELECT before, id FROM glassenger_holes WHERE chat = ?`, chat).Scan(&task.ReferenceTimestampMs, &task.ReferenceMessageId) != nil {
			return
		}
		if client, _ := e.clients(); client != nil {
			task.Cursor = client.GetCursor(1)
		}
		from := task.ReferenceTimestampMs
		news, err := e.execute(ctx, task)
		if err != nil {
			e.log.Err(err).Msg("Could not fill a gap in a chat")
			return
		}
		e.take(news)
		var now int64
		if e.store.db.QueryRow(`SELECT before FROM glassenger_holes WHERE chat = ?`, chat).Scan(&now) == nil && now >= from { // nothing came
			e.writing.Lock()
			_, _ = e.store.db.Exec(`DELETE FROM glassenger_holes WHERE chat = ?`, chat)
			e.writing.Unlock()
			return
		}
		pause(ctx, 300*time.Millisecond)
	}
}

// mayCatchUp keeps this from becoming a habit. What the last look did not bring will not come with the next one either, unless something
// has happened since: some things that Facebook counts are no messages.
func (e *Engine) mayCatchUp(chat, activity int64, behind bool, now time.Time) bool {
	if known, ok := e.caughtUp.Load(chat); ok {
		last := known.(caught)
		if every := now.Sub(last.at); every < catchUpBehind || every < catchUpEvery && (!behind || last.activity == activity) {
			return false
		}
	}
	e.caughtUp.Store(chat, caught{now, activity})
	return true
}

// ---- What was read on another device ----

// ownRead takes the receipt that another device of the same person has sent for encrypted messages.
func (e *Engine) ownRead(news *events.Receipt) {
	var upTo int64
	chat := number(news.Chat.User)
	for _, id := range news.MessageIDs {
		var at int64
		if e.store.db.QueryRow(`SELECT ts FROM glassenger_messages WHERE chat = ? AND id = ?`, chat, id).Scan(&at) == nil {
			upTo = max(upTo, at)
		}
	}
	e.readThere(chat, upTo)
}

// readElsewhere takes the note that the person's other devices leave for each other. Glassenger only needs to know what was read.
func (e *Engine) readElsewhere(info waTypes.MessageInfo, notes *waArmadilloApplication.Armadillo_ApplicationData_MetadataSyncNotification) bool {
	if number(info.Sender.User) != e.store.self.Load() {
		return true
	}
	for _, note := range notes.GetActions() {
		if read := note.GetChatAction().GetChatRead(); read.GetRead() {
			chat, _ := waTypes.ParseJID(note.GetChatAction().GetChatID())
			id := number(chat.User)
			if id == 0 { // also comes without the server
				id = number(note.GetChatAction().GetChatID())
			}
			upTo := milliseconds(read.GetMessageRange().GetLastMessageTimestamp())
			if upTo > 0 && upTo%1000 == 0 { // all that was said in that second, see moment
				upTo += 999
			}
			e.readThere(id, upTo)
		}
	}
	return true
}

func (e *Engine) readThere(chat, upTo int64) {
	if chat == 0 || upTo <= 0 {
		return
	}
	e.writing.Lock()
	done, err := e.store.db.Exec(`UPDATE glassenger_chats SET read_to = ?1 WHERE id = ?2 AND read_to < ?1`, upTo, chat)
	e.writing.Unlock()
	if err != nil {
		e.log.Err(err).Msg("Could not store what was read elsewhere")
	} else if changed, _ := done.RowsAffected(); changed > 0 {
		e.listener.Changed("chats", "")
	}
}
