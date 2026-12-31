package engine

import (
	"context"
	"database/sql"
	"errors"
	"strconv"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waMsgApplication"
	"go.mau.fi/whatsmeow/types/events"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/methods"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// marks are the small things that stand beside a message: that its words were changed, that it was passed on, how large an emoji was
// sent, when it disappears, and which poll it is about.
type marks struct {
	Changed   bool   `json:"edited,omitempty"`
	Forwarded bool   `json:"forwarded,omitempty"`
	Big       int    `json:"big,omitempty"`     // from 1 to 3
	Expires   int64  `json:"expires,omitempty"` // when it disappears, in an encrypted chat
	Poll      string `json:"poll,omitempty"`    // see polls.go
	Once      int    `json:"once,omitempty"`    // may be looked at one time, or has been: see viewonce.go
	Lasting   int64  `json:"-"`                 // after how many seconds it disappears, counted from when it is seen
	edits     int    // how often the words were changed, as far as Facebook tells
	source    string // the message that an own one passes on as it is, until it is sent
}

// extras is what came with 1.6.0. It needs the later columns, so it runs after them.
// An index with a condition is only used by a query in which the same condition stands, and is in nobody's way otherwise.
const extras = `
CREATE INDEX IF NOT EXISTS glassenger_messages_to_go ON glassenger_messages (expires) WHERE expires > 0;
CREATE INDEX IF NOT EXISTS glassenger_messages_unseen ON glassenger_messages (chat, ts) WHERE lasting > 0 AND expires = 0;
CREATE INDEX IF NOT EXISTS glassenger_messages_waiting ON glassenger_messages (chat, ts) WHERE state <> 0;
CREATE INDEX IF NOT EXISTS glassenger_messages_by_sender ON glassenger_messages (chat, sender, ts) WHERE ts > 0;
CREATE TABLE IF NOT EXISTS glassenger_delivered (chat INTEGER NOT NULL, person INTEGER NOT NULL, upto INTEGER NOT NULL, PRIMARY KEY (chat, person));
CREATE TABLE IF NOT EXISTS glassenger_pins (chat INTEGER NOT NULL, id TEXT NOT NULL, at INTEGER NOT NULL, PRIMARY KEY (chat, id));
CREATE TABLE IF NOT EXISTS glassenger_pin_data (chat INTEGER NOT NULL, id TEXT NOT NULL, data TEXT NOT NULL, PRIMARY KEY (chat, id));
CREATE TABLE IF NOT EXISTS glassenger_options (poll TEXT NOT NULL, id INTEGER NOT NULL, text TEXT NOT NULL, rank INTEGER NOT NULL, PRIMARY KEY (poll, id));
CREATE TABLE IF NOT EXISTS glassenger_votes (poll TEXT NOT NULL, option INTEGER NOT NULL, person INTEGER NOT NULL, at INTEGER NOT NULL, PRIMARY KEY (poll, option, person));
CREATE TABLE IF NOT EXISTS glassenger_once (chat INTEGER NOT NULL, id TEXT NOT NULL, data TEXT NOT NULL, PRIMARY KEY (chat, id));
CREATE TRIGGER IF NOT EXISTS glassenger_once_gone AFTER DELETE ON glassenger_messages BEGIN
	DELETE FROM glassenger_once WHERE chat = OLD.chat AND id = OLD.id;
END;
`

// write stores the marks. What is not told now may have been told before, and stays.
func (m marks) write(tx *sql.Tx, chat int64, id string) error {
	if m == (marks{}) {
		return nil
	}
	_, err := tx.Exec(`UPDATE glassenger_messages SET changed = max(changed, ?1), forwarded = max(forwarded, ?2), big = max(big, ?3),
		expires = CASE WHEN ?4 > 0 THEN ?4 ELSE expires END, poll = CASE WHEN ?5 <> '' THEN ?5 ELSE poll END, source = ?8, edits = max(edits, ?9), once = max(once, ?10),
		lasting = CASE WHEN ?11 > 0 THEN ?11 ELSE lasting END WHERE chat = ?6 AND id = ?7`,
		m.Changed, m.Forwarded, m.Big, m.Expires, m.Poll, chat, id, m.source, m.edits, m.Once, m.Lasting)
	return err
}

// beside stores what belongs to a message that was just stored, besides its row and its marks.
func (m message) beside(tx *sql.Tx, self int64) error {
	if err := m.keepOnce(tx); err != nil {
		return err
	}
	for _, part := range m.parts() {
		if err := put(tx, self, part); err != nil {
			return err
		}
	}
	if m.mentionsJSON != "" {
		if _, err := tx.Exec(`UPDATE glassenger_messages SET mentions = ? WHERE chat = ? AND id = ?`, m.mentionsJSON, m.Chat, m.ID); err != nil {
			return err
		}
	}
	return nil
}

// marksOf reads them off a message that is not encrypted.
func marksOf(m *table.WrappedMessage) marks {
	found := marks{
		Changed: m.EditCount > 0, Forwarded: m.IsForwarded || m.ForwardScore > 0 || m.ReplySourceTypeV2 == table.ReplySourceTypeForward,
		Big: int(min(max(m.HotEmojiSize, 0), 3)), edits: int(max(m.EditCount, 0)),
	}
	if m.IsAdminMessage || m.IsUnsent {
		return marks{}
	}
	return found
}

// secretMarks reads them off an encrypted one. at is when it was sent.
func secretMarks(news *events.FBMessage, at int64) marks {
	about := news.FBApplication.GetMetadata()
	set := about.GetChatEphemeralSetting()
	return marks{Forwarded: about.GetIsForwarded() || about.GetForwardingScore() > 0, Expires: endOf(set, at), Lasting: onceSeenFor(set)}
}

// ---- Messages that disappear ----

// Only encrypted chats have them. Whoever sends a message says with it how long it lasts, counted from when it was sent or from when it
// was seen. Nobody deletes it but the phones themselves, so Glassenger has to do it as well.

// longestTimer is what Messenger allows. Anything above is no time at all, and deletes nothing.
const longestTimer = 90 * 24 * 60 * 60

func endOf(set *waMsgApplication.MessageApplication_EphemeralSetting, at int64) int64 {
	seconds := int64(set.GetEphemeralExpiration())
	if seconds <= 0 || seconds > longestTimer || at <= 0 || onceSeenFor(set) > 0 {
		return 0
	}
	return at + seconds*1000
}

// afterSeeing is how long a message of the vanish mode stays once it was seen, as mautrix-meta has it. Gone at once, nobody could follow
// who still wants to read it.
const afterSeeing = 5 * 60

// onceSeenFor is after how many seconds a message goes that only starts to run out when it is seen, or 0 for every other one.
func onceSeenFor(set *waMsgApplication.MessageApplication_EphemeralSetting) int64 {
	switch set.GetEphemeralityType() {
	case waMsgApplication.MessageApplication_EphemeralSetting_SEEN_ONCE:
		return afterSeeing
	case waMsgApplication.MessageApplication_EphemeralSetting_SEEN_BASED_WITH_TIMER:
		if seconds := int64(set.GetEphemeralExpiration()); seconds > 0 && seconds <= longestTimer {
			return seconds
		}
	}
	return 0
}

// unseen are those whose time has not begun to run, and seen those of them that have been: what others wrote when the person has read
// that far, and what the person wrote when somebody else has.
const (
	unseen = `lasting > 0 AND expires = 0 AND state = 0`
	seen   = unseen + ` AND (sender <> ?1 AND ts <= (SELECT read_to FROM glassenger_chats WHERE id = glassenger_messages.chat)
		OR sender = ?1 AND ts <= (SELECT coalesce(max(upto), 0) FROM glassenger_reads WHERE chat = glassenger_messages.chat AND person <> ?1))`
)

// startClocks begins to count for what was seen since the last look.
func (e *Engine) startClocks(now int64) {
	self := e.store.self.Load()
	rows, err := e.store.db.Query(`SELECT DISTINCT chat FROM glassenger_messages WHERE `+seen, self)
	if err != nil {
		return
	}
	var chats []int64
	for rows.Next() {
		var chat int64
		if rows.Scan(&chat) == nil {
			chats = append(chats, chat)
		}
	}
	_ = rows.Close()
	if len(chats) == 0 {
		return
	}
	e.writing.Lock()
	_, err = e.store.db.Exec(`UPDATE glassenger_messages SET expires = ?2 + lasting * 1000 WHERE `+seen, self, now)
	e.writing.Unlock()
	if err != nil {
		e.log.Err(err).Msg("Could not note when messages disappear")
		return
	}
	for _, chat := range chats {
		e.listener.Changed("messages", strconv.FormatInt(chat, 10))
	}
}

// timerOf is what goes along with what is said in a chat, or nothing where it stays.
func (e *Engine) timerOf(chat int64) (set *waMsgApplication.MessageApplication_Metadata_ChatEphemeralSetting) {
	var seconds, since int64
	if e.store.db.QueryRow(`SELECT timer, timer_at FROM glassenger_chats WHERE id = ? AND type IN (15, 16)`, chat).Scan(&seconds, &since) != nil || seconds <= 0 {
		return nil
	}
	return ephemeral(seconds, since)
}

// settingOf is what stands in it, or nothing.
func settingOf(of *waMsgApplication.MessageApplication_Metadata_ChatEphemeralSetting) *waMsgApplication.MessageApplication_EphemeralSetting {
	if of == nil {
		return nil
	}
	return of.ChatEphemeralSetting
}

func ephemeral(seconds, since int64) *waMsgApplication.MessageApplication_Metadata_ChatEphemeralSetting {
	set := &waMsgApplication.MessageApplication_EphemeralSetting{
		EphemeralExpiration: proto.Uint32(uint32(seconds)), EphemeralityType: waMsgApplication.MessageApplication_EphemeralSetting_UNKNOWN.Enum(),
	}
	if since > 0 {
		set.EphemeralSettingTimestamp = proto.Int64(since)
	}
	return &waMsgApplication.MessageApplication_Metadata_ChatEphemeralSetting{ChatEphemeralSetting: set}
}

// hearTimer notes what an encrypted message says about the timer of its chat. It tells whether that is something new.
func (e *Engine) hearTimer(chat, at int64, set *waMsgApplication.MessageApplication_EphemeralSetting) (seconds int64, changed bool) {
	seconds = int64(set.GetEphemeralExpiration())
	if set == nil || seconds > longestTimer {
		return 0, false
	}
	since := milliseconds(set.GetEphemeralSettingTimestamp())
	if since <= 0 || since > at { // nobody chose it after they spoke of it, and one from the far future would hold for good
		since = at
	}
	e.writing.Lock()
	defer e.writing.Unlock()
	var before, beforeAt int64
	_ = e.store.db.QueryRow(`SELECT timer, timer_at FROM glassenger_chats WHERE id = ?`, chat).Scan(&before, &beforeAt)
	if beforeAt > time.Now().UnixMilli()+day { // such a time was taken at its word before
		beforeAt = 0
	}
	if since <= beforeAt || before == seconds && beforeAt > 0 {
		return seconds, false
	}
	err := e.store.write(func(tx *sql.Tx) error {
		if err := ensureChat(tx, chat, table.UNKNOWN_THREAD_TYPE); err != nil {
			return err
		}
		_, err := tx.Exec(`UPDATE glassenger_chats SET timer = ?, timer_at = ? WHERE id = ?`, seconds, since, chat)
		return err
	})
	return seconds, err == nil && before != seconds
}

// SetTimer lets what is said from now on in an encrypted chat of two disappear after so many seconds, or stay with 0. The other one is
// told, and it holds for both. Not in groups: mautrix-meta refuses that too, and nobody knows whether the others would heed it. A timer
// that somebody else has set there is followed all the same.
func (e *Engine) SetTimer(chat string, seconds int64) error {
	id := number(chat)
	kind, _ := e.store.chatType(id)
	if kind == table.ENCRYPTED_OVER_WA_GROUP {
		return errGroupTimer
	} else if kind != table.ENCRYPTED_OVER_WA_ONE_TO_ONE {
		return errNoTimer
	} else if seconds < 0 || seconds > longestTimer {
		return errNoTimer
	}
	now := time.Now().UnixMilli()
	if err := e.sendTimer(id, kind, ephemeral(seconds, now)); err != nil {
		return err
	}
	e.writing.Lock()
	m := e.outgoing(id, kind, now)
	m.State, m.Kind, m.Text = stateSent, kindInfo, "You "+timerWords(seconds)
	err := e.store.putMessage(m, kind)
	e.writing.Unlock()
	if err != nil {
		return err
	}
	return e.here(id, `UPDATE glassenger_chats SET timer = ?, timer_at = ? WHERE id = ?`, seconds, now, id)
}

var (
	errNoTimer    = errors.New("Messages only disappear in encrypted chats between two people")
	errGroupTimer = errors.New("Glassenger can't set disappearing messages for a group yet. You can do that in Messenger itself.")
)

func (e *Engine) sendTimer(chat int64, kind table.ThreadType, set *waMsgApplication.MessageApplication_Metadata_ChatEphemeralSetting) error {
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	secret := e.waitSecret(ctx, 10*time.Second)
	if secret == nil || !secret.WaitForConnection(10*time.Second) {
		return errors.New("Encrypted chats are not connected")
	}
	// Without anything said in it, a message only carries the setting.
	if _, err := secret.SendFBMessage(ctx, address(chat, kind), nil, &waMsgApplication.MessageApplication_Metadata{Ephemeral: set},
		whatsmeow.SendRequestExtra{ID: strconv.FormatInt(methods.GenerateEpochID()&^deviceKindBits, 10)}); err != nil {
		e.log.Err(err).Msg("Could not set when messages disappear")
		return errors.New("Messenger didn't take the change")
	}
	return nil
}

func timerWords(seconds int64) string {
	const minute, hour, day = 60, 60 * 60, 24 * 60 * 60
	several := func(count int64, one string) string {
		if count == 1 {
			return "1 " + one
		}
		return strconv.FormatInt(count, 10) + " " + one + "s"
	}
	switch {
	case seconds <= 0:
		return "turned off disappearing messages"
	case seconds%day == 0 && seconds > day:
		return "set messages to disappear after " + several(seconds/day, "day")
	case seconds%hour == 0:
		return "set messages to disappear after " + several(seconds/hour, "hour")
	case seconds%minute == 0:
		return "set messages to disappear after " + several(seconds/minute, "minute")
	}
	return "set messages to disappear after " + several(seconds, "second")
}

// vanish deletes what has had its time, and comes back when the next one has. Nothing brings it back: put knows how long it lasted.
func (e *Engine) vanish() {
	now := time.Now().UnixMilli()
	e.startClocks(now)
	var gone []place
	latest := make(map[int64]int64) // of those in each chat
	rows, err := e.store.db.Query(`SELECT chat, id, ts FROM glassenger_messages WHERE expires > 0 AND expires <= ?`, now)
	if err != nil {
		return
	}
	for rows.Next() {
		var p place
		var at int64
		if rows.Scan(&p.chat, &p.id, &at) == nil {
			gone, latest[p.chat] = append(gone, p), max(latest[p.chat], at)
		}
	}
	_ = rows.Close()
	if len(gone) > 0 {
		e.writing.Lock()
		err = e.store.write(func(tx *sql.Tx) error {
			for _, p := range gone {
				// Its time is not told by the message itself, so the backup, which still has it, would bring it back.
				var lasting bool
				if err := tx.QueryRow(`SELECT lasting > 0 FROM glassenger_messages WHERE chat = ? AND id = ?`, p.chat, p.id).Scan(&lasting); err != nil && err != sql.ErrNoRows {
					return err
				}
				for _, name := range []string{"messages", "media", "reactions", "pins", "named", "changes"} {
					if _, err := tx.Exec(`DELETE FROM glassenger_`+name+` WHERE chat = ? AND id = ?`, p.chat, p.id); err != nil {
						return err
					}
				}
				if lasting { // as with what was deleted for oneself, see isGone
					if _, err := tx.Exec(`INSERT INTO glassenger_changes (chat, id, sender, gone, at) VALUES (?, ?, 0, 1, ?) ON CONFLICT DO NOTHING`, p.chat, p.id, now); err != nil {
						return err
					}
				}
			}
			for chat, at := range latest {
				if err := nothingNew(tx, e.store.self.Load(), chat, at); err != nil {
					return err
				}
			}
			return nil
		})
		e.writing.Unlock()
		if err != nil {
			e.log.Err(err).Msg("Could not delete what has had its time")
			return
		}
		e.forgetFiles(gone)
		for chat := range latest {
			e.listener.Changed("messages", strconv.FormatInt(chat, 10))
		}
		e.listener.Changed("chats", "")
	}
	var next int64
	if e.store.db.QueryRow(`SELECT coalesce(min(expires), 0) FROM glassenger_messages WHERE expires > 0 AND expires > ?`, now).Scan(&next) != nil || next == 0 {
		return
	}
	e.lock.Lock()
	defer e.lock.Unlock()
	if e.toGo != nil {
		e.toGo.Stop()
	}
	e.toGo = time.AfterFunc(min(time.Duration(next-now)*time.Millisecond+50*time.Millisecond, time.Hour), func() { e.guard("disappearing", e.vanish) })
}

// overdue looks whether something should be gone by now: the clock that vanish set stands still while the phone sleeps.
func (e *Engine) overdue() {
	var due bool
	if e.store.db.QueryRow(`SELECT EXISTS (SELECT 1 FROM glassenger_messages WHERE expires > 0 AND expires <= ?2) OR EXISTS (SELECT 1 FROM glassenger_messages WHERE `+seen+`)`,
		e.store.self.Load(), time.Now().UnixMilli()).Scan(&due) == nil && due {
		e.vanish()
	}
}

// calledHere is what somebody goes by in a chat.
func (e *Engine) calledHere(chat, person int64) (name string) {
	if person == e.store.self.Load() {
		return "You"
	}
	_ = e.store.db.QueryRow(`SELECT coalesce(nullif(n.nick, ''), nullif(p.first, ''), p.name) FROM glassenger_people p LEFT JOIN glassenger_members n ON n.chat = ? AND n.person = p.id WHERE p.id = ?`,
		chat, person).Scan(&name)
	return firstOf(name, "Somebody")
}

// ---- What arrived ----

// hasReceived notes up to where the phone of somebody has got what was said, and tells whether that is new.
func hasReceived(tx *sql.Tx, chat, person, upTo int64) (bool, error) {
	done, err := tx.Exec(`INSERT INTO glassenger_delivered VALUES (?, ?, ?) ON CONFLICT (chat, person) DO UPDATE SET upto = excluded.upto WHERE excluded.upto > upto`, chat, person, upTo)
	if err != nil {
		return false, err
	}
	moved, _ := done.RowsAffected()
	return moved > 0, nil
}

func (a *applier) delivered(news *table.LSTable) {
	got := func(key, person, upTo int64) {
		if person == a.self || person == 0 || upTo <= 0 {
			return
		}
		if chat := a.chat(key); a.err == nil {
			_, a.err = hasReceived(a.tx, chat, person, upTo)
		}
	}
	for _, m := range news.LSAddParticipantIdToGroupThread {
		got(m.ThreadKey, m.ContactId, m.DeliveredWatermarkTimestampMs)
	}
	for _, r := range news.LSUpdateDeliveryReceipt {
		got(r.ThreadKey, r.ContactId, r.DeliveredWatermarkTimestampMs)
	}
}

// ownMark is how far the latest message has come, when it is an own one: "sending", "failed", "sent", "delivered" or "seen".
func ownMark(state int, at, delivered, read int64) string {
	switch {
	case state == stateSending:
		return "sending"
	case state == stateFailed:
		return "failed"
	case read >= at:
		return "seen"
	case delivered >= at:
		return "delivered"
	}
	return "sent"
}

// ---- Who may know that something was read ----

// SetReceipts tells whether others learn that the person has read what they wrote. Off, the other devices of the person still learn it in
// encrypted chats. In the others Messenger has no way of saying it only to oneself, so those stay unread elsewhere.
func (e *Engine) SetReceipts(on bool) { e.discreet.Store(!on) }
