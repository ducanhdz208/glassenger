package engine

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"strconv"
	"time"

	"github.com/google/uuid"

	"go.mau.fi/mautrix-meta/pkg/messagix/methods"
	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// What can be done with a chat besides talking in it: archive, delete, mark as unread, mute, block, leave. Facebook is asked once.
// What it refuses is taken back here, and the person is told.

// glassenger_gone remembers when a chat was deleted here, so that neither the backup nor a list of groups brings its past back.
//
// A chat that is archived comes back by itself when something is said in it. In an encrypted one Facebook does not tell so, hence
// archived_at: how far the chat had come when it was put away.
const manageSchema = `
CREATE TABLE IF NOT EXISTS glassenger_gone (chat INTEGER PRIMARY KEY, at INTEGER NOT NULL);
DROP TRIGGER IF EXISTS glassenger_put_away; -- up to 1.4.6 a chat that had come back with something new went away again when Facebook named its folder
CREATE TRIGGER IF NOT EXISTS glassenger_put_away_again AFTER UPDATE OF folder ON glassenger_chats WHEN NEW.folder = 'archived' AND (OLD.folder <> 'archived' OR NEW.news <= NEW.read_to) BEGIN
	UPDATE glassenger_chats SET archived_at = NEW.activity WHERE id = NEW.id;
END;
CREATE TRIGGER IF NOT EXISTS glassenger_put_away_new AFTER INSERT ON glassenger_chats WHEN NEW.folder = 'archived' BEGIN
	UPDATE glassenger_chats SET archived_at = NEW.activity WHERE id = NEW.id;
END;
CREATE TRIGGER IF NOT EXISTS glassenger_gone_again AFTER INSERT ON glassenger_chats WHEN EXISTS (SELECT 1 FROM glassenger_gone WHERE chat = NEW.id) BEGIN
	UPDATE glassenger_chats SET archive_end = 1 WHERE id = NEW.id;
END;
UPDATE glassenger_chats SET archived_at = activity WHERE folder = 'archived' AND archived_at = 0; -- from before 1.3.0
`

// Which chats the list shows, and which lie beside it.
const (
	putAway = `(c.folder = 'archived' AND c.activity <= c.archived_at)`
	deleted = `EXISTS (SELECT 1 FROM glassenger_gone g WHERE g.chat = c.id AND g.at >= c.activity)`
	listed  = `(c.folder NOT IN ` + hidden + ` OR ` + lonely + ` OR c.folder = 'archived' AND c.activity > c.archived_at) AND NOT ` + deleted
	beside  = `(c.folder IN ('pending', 'other', 'spam', 'restricted', 'salsa_restricted') OR ` + putAway + `) AND NOT ` + deleted
)

// adorn adds to the chats what is told by few of them, and what only matters to the person at this phone.
func (s *archive) adorn(list []Chat) error {
	rows, err := s.db.Query(`
		SELECT c.id, CASE WHEN c.folder = 'archived' AND NOT ` + putAway + ` THEN 'inbox' ELSE c.folder END, c.unread_mark >= c.activity, c.muted, c.read_to, c.left_at > 0, coalesce(p.blocked, 0), CASE WHEN c.type IN (15, 16) THEN c.timer ELSE 0 END,
			c.muted_calls, c.muted_mentions, c.names_muted
		FROM glassenger_chats c LEFT JOIN glassenger_people p ON p.id = c.id WHERE c.activity > 0`)
	if err != nil {
		return err
	}
	defer rows.Close()
	at := make(map[string]int, len(list))
	for i := range list {
		at[list[i].ID] = i
	}
	now := time.Now().UnixMilli()
	for rows.Next() {
		var id, folder string
		var marked, left, blocked bool
		var muted, readTo, timer, calls, names, namesHere int64
		if err = rows.Scan(&id, &folder, &marked, &muted, &readTo, &left, &blocked, &timer, &calls, &names, &namesHere); err != nil {
			return err
		}
		if i, ok := at[id]; ok {
			c := &list[i]
			c.Folder, c.MutedUntil, c.ReadTo, c.Left, c.Blocked, c.Timer = asideOf(folder), muted, readTo, left, blocked, timer
			if !stillMuted(muted, now) {
				c.MutedUntil = 0 // it has run out
			}
			c.CallsMuted, c.NamesMuted = stillMuted(calls, now), namesMuted(names, namesHere, now)
			c.Unread = c.Unread || marked
		}
	}
	return rows.Err()
}

// stillMuted reads a time until which something is muted, -1 for ever.
func stillMuted(until, now int64) bool { return until < 0 || until > now }

// namesMuted is whether somebody wants to hear nothing of being named. What was chosen on this phone counts before what Messenger says.
func namesMuted(said, here, now int64) bool { return here > 0 || here == 0 && stillMuted(said, now) }

// asideOf is the list beside the chats that a folder of Facebook belongs to: "requests", "spam", "archived", "restricted", or none.
func asideOf(folder string) string {
	switch folder {
	case "pending":
		return asideRequests
	case "other", "spam":
		return asideSpam
	case "archived":
		return asideArchived
	case "restricted", "salsa_restricted":
		return asideRestricted
	}
	return ""
}

// Aside are the message requests, the spam, the archived and the restricted chats as JSON, each with the name of its list in "folder".
func (e *Engine) Aside() (string, error) {
	list, err := e.store.chatsWhere(beside)
	if err == nil {
		err = e.store.adorn(list)
	}
	return toJSON(list), err
}

// manage stores what Facebook tells about chats and people beyond their messages. It runs after the chats themselves are stored.
func (a *applier) manage(news *table.LSTable) {
	into := func(folder string, key int64) {
		a.run(`UPDATE glassenger_chats SET folder = ? WHERE id = ?`, folder, a.chat(key))
	}
	for _, t := range news.LSDeleteThenInsertThread {
		if t.FolderName == "" && t.ParentThreadKey == keyArchived {
			into("archived", t.ThreadKey)
		}
	}
	for _, t := range news.LSUpdateOrInsertThread {
		if t.FolderName == "" && t.ParentThreadKey == keyArchived {
			into("archived", t.ThreadKey)
		}
	}
	for _, t := range news.LSMoveThreadToArchivedFolder {
		into("archived", t.ThreadKey)
	}
	for _, t := range news.LSMoveThreadToInboxAndUpdateParent {
		// Only for these: what else it is sent for is not known, and a request stays one until it is accepted.
		a.run(`UPDATE glassenger_chats SET folder = 'inbox' WHERE id = ? AND folder = 'archived'`, a.chat(t.ThreadKey))
	}
	for _, t := range news.LSMarkThreadRead {
		a.run(`UPDATE glassenger_chats SET unread_mark = 0 WHERE id = ? AND activity <= ?`, a.chat(t.ThreadKey), t.LastReadWatermarkTimestampMs)
	}
	for _, t := range news.LSMarkThreadReadV2 {
		a.run(`UPDATE glassenger_chats SET unread_mark = 0 WHERE id = ? AND activity <= ?`, a.chat(t.ThreadKey), t.LastReadWatermarkTimestampMs)
	}
	for _, m := range news.LSAddParticipantIdToGroupThread {
		chat := a.chat(m.ThreadKey)
		a.run(`UPDATE glassenger_members SET admin = ? WHERE chat = ? AND person = ?`, m.IsAdmin || m.IsSuperAdmin, chat, m.ContactId)
		if m.ContactId == a.self {
			a.run(`UPDATE glassenger_chats SET left_at = 0 WHERE id = ?`, chat)
		}
	}
	for _, m := range news.LSRemoveParticipantFromThread {
		if m.ParticipantId == a.self {
			a.run(`UPDATE glassenger_chats SET left_at = ? WHERE id = ?`, time.Now().UnixMilli(), a.chat(m.ThreadKey))
		}
	}
	for _, m := range news.LSOverwriteAllThreadParticipantsAdminStatus {
		a.run(`UPDATE glassenger_members SET admin = ? WHERE chat = ?`, m.IsAdmin, a.chat(m.ThreadKey))
	}
	for _, m := range news.LSUpdateThreadParticipantAdminStatus {
		a.run(`UPDATE glassenger_members SET admin = ? WHERE chat = ? AND person = ?`, m.IsAdmin, a.chat(m.ThreadKey), m.ContactId)
	}
	for _, p := range news.LSSetThreadImageURL {
		picture, detour := sorted(p.ImageURL, p.ImageFallbackURL)
		a.run(`UPDATE glassenger_chats SET picture = ?, detour = ?, no_picture = 0 WHERE id = ?`, picture, detour, a.chat(p.ThreadKey))
	}
	invite := func(key int64, link string) {
		if !fromAnywhere(link) {
			link = ""
		}
		a.run(`UPDATE glassenger_chats SET invite = ? WHERE id = ?`, link, a.chat(key))
	}
	for _, t := range news.LSDeleteThenInsertThread {
		if t.ThreadInviteLink != "" {
			invite(t.ThreadKey, t.ThreadInviteLink)
		}
	}
	for _, t := range news.LSUpdateOrInsertThread {
		if t.ThreadInviteLink != "" {
			invite(t.ThreadKey, t.ThreadInviteLink)
		}
	}
	for _, t := range news.LSUpdateThreadApprovalMode {
		a.run(`UPDATE glassenger_chats SET asks = ? WHERE id = ?`, t.Value, a.chat(t.ThreadKey))
	}
	for _, t := range news.LSUpdateThreadInviteLinksInfo {
		if t.ThreadInvitesEnabled == 0 {
			t.ThreadInviteLink = ""
		}
		invite(t.ThreadKey, t.ThreadInviteLink)
	}
	block := func(person int64, on bool) { a.run(`UPDATE glassenger_people SET blocked = ? WHERE id = ?`, on, person) }
	for _, p := range news.LSDeleteThenInsertContact {
		block(p.Id, p.BlockedByViewerStatus != 0)
	}
	for _, p := range news.LSVerifyContactRowExists {
		if p.BlockedByViewerStatus != 0 { // a zero may only mean that it was not said
			block(p.ContactId, true)
		}
	}
	for _, p := range news.LSResetUserBlockStatus {
		if p.Success && p.BlockedByViewerStatus != nil {
			block(p.ContactID, *p.BlockedByViewerStatus != 0)
		}
	}
}

// ---- Asking Facebook ----

var (
	errOffline = errors.New("Not connected")
	errUnknown = errors.New("Messenger hasn't told enough about this chat yet")
)

// once asks Facebook to change something. It is never tried again by itself: that is what gets accounts locked. The answer is stored
// like any other news. what is for the journal.
func (e *Engine) once(what string, tasks ...socket.Task) (*table.LSTable, error) {
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	answer, err := e.execute(ctx, tasks...)
	if errors.Is(err, errOffline) {
		return nil, err
	} else if err != nil {
		e.log.Err(err).Msg("No answer about " + what)
		return nil, errors.New("Messenger didn't answer")
	}
	if refusal := refused(answer); refusal != "" {
		e.log.Error().Msg("Messenger refused " + what + ": " + refusal)
		return nil, errors.New("Messenger refused")
	}
	e.take(answer)
	return answer, nil
}

func (e *Engine) execute(ctx context.Context, tasks ...socket.Task) (*table.LSTable, error) {
	if e.pretend != nil {
		return e.pretend(tasks)
	}
	client := e.waitClient(ctx, 10*time.Second)
	if client == nil || client.WaitUntilCanSendMessages(ctx, 10*time.Second) != nil {
		return nil, errOffline
	}
	return client.ExecuteTasks(ctx, tasks...)
}

// place is under which key and in which of its lists Facebook knows a chat. An encrypted one has another key there than the address
// that its messages go to, and in the wrong list Facebook says yes and does nothing.
func (e *Engine) place(chat int64) (key, group int64, err error) {
	kind, fbKey := e.store.chatType(chat)
	if !kind.IsWhatsApp() {
		if inCommunity(kind) {
			return chat, 104, nil
		}
		return chat, 1, nil
	}
	if fbKey == 0 {
		_ = e.store.db.QueryRow(`SELECT fb_key FROM glassenger_keys WHERE chat = ? AND fb_key <> chat LIMIT 1`, chat).Scan(&fbKey)
	}
	if fbKey == 0 && kind == table.ENCRYPTED_OVER_WA_ONE_TO_ONE && chat != e.store.self.Load() {
		if fbKey, err = e.openSecret(chat); err != nil {
			return 0, 95, err
		}
	}
	if fbKey == 0 {
		return 0, 95, errUnknown
	}
	return fbKey, 95, nil
}

// placeQuietly is place for what is no answer to a request. To ask Facebook for the key of an encrypted chat would put it among the others,
// and so let somebody in who was not.
func (e *Engine) placeQuietly(chat int64) (key, group int64, err error) {
	if kind, fbKey := e.store.chatType(chat); kind.IsWhatsApp() && fbKey == 0 && e.store.isRequest(chat) {
		var known bool
		_ = e.store.db.QueryRow(`SELECT EXISTS (SELECT 1 FROM glassenger_keys WHERE chat = ? AND fb_key <> chat)`, chat).Scan(&known)
		if !known {
			return 0, 95, errUnknown
		}
	}
	return e.place(chat)
}

// openSecret has Facebook list an encrypted chat with somebody, as its own page does for a new one, and tells the key it has there.
func (e *Engine) openSecret(person int64) (key int64, err error) {
	at := time.Now().UnixMilli()
	_ = e.store.db.QueryRow(`SELECT activity FROM glassenger_chats WHERE id = ? AND activity > 0`, person).Scan(&at)
	answer, err := e.once("the key of an encrypted chat", &socket.CreateWhatsAppThreadTask{
		WAJID: person, OfflineThreadKey: methods.GenerateEpochID(), ThreadType: table.ENCRYPTED_OVER_WA_ONE_TO_ONE, FolderType: table.INBOX, BumpTimestampMS: at,
	})
	if err != nil || len(answer.LSIssueNewTask) == 0 {
		return 0, err
	}
	var rest []socket.Task
	for _, task := range answer.LSIssueNewTask {
		if task.GetLabel() == socket.TaskLabels["CreateThreadTask"] {
			var made struct {
				Key int64 `json:"thread_fbid"`
			}
			if json.Unmarshal([]byte(task.TaskValue), &made) == nil {
				key = made.Key
			}
		}
		rest = append(rest, task)
	}
	if _, err = e.once("the key of an encrypted chat", rest...); err != nil || key == 0 || key == person {
		return 0, err
	}
	e.writing.Lock()
	defer e.writing.Unlock()
	return key, e.store.write(func(tx *sql.Tx) error {
		if _, err := tx.Exec(`INSERT INTO glassenger_keys VALUES (?, ?) ON CONFLICT (fb_key) DO UPDATE SET chat = excluded.chat`, key, person); err != nil {
			return err
		}
		_, err := tx.Exec(`UPDATE glassenger_chats SET fb_key = ? WHERE id = ?`, key, person)
		return err
	})
}

// here changes something in the database and spreads the word.
func (e *Engine) here(chat int64, query string, args ...any) error {
	e.writing.Lock()
	_, err := e.store.db.Exec(query, args...)
	e.writing.Unlock()
	e.listener.Changed("messages", strconv.FormatInt(chat, 10))
	e.listener.Changed("chats", "")
	e.knock()
	return err
}

// ---- Deeds ----

// markUnreadTask and unarchiveTask are not in the library. Label, queue and fields are those of LSOptimisticMarkThreadUnread and
// LSOptimisticUnarchiveThread in the script of Messenger's own page.
type markUnreadTask struct {
	ThreadKey int64 `json:"thread_key"`
	Watermark int64 `json:"last_read_watermark_timestamp_ms"`
	SyncGroup int64 `json:"sync_group"`
}

func (t *markUnreadTask) GetLabel() string      { return "49" }
func (t *markUnreadTask) Create() (any, string) { return t, strconv.FormatInt(t.ThreadKey, 10) }

type unarchiveTask struct {
	ThreadID  int64 `json:"thread_id"`
	SyncGroup int64 `json:"sync_group"`
}

func (t *unarchiveTask) GetLabel() string      { return "242" }
func (t *unarchiveTask) Create() (any, string) { return t, "unarchive_thread" }

// How a chat is removed from the list, see LSOptimisticRemoveThread in the script of Messenger's own page.
const (
	removeForGood = 0
	removeToShelf = 1
)

// Unread marks a chat as unread, until it is opened or something is said in it.
func (e *Engine) Unread(chat string) error {
	id := number(chat)
	if err := e.here(id, `UPDATE glassenger_chats SET unread_mark = activity, news = max(news, activity) WHERE id = ?`, id); err != nil {
		return err
	}
	key, group, err := e.place(id)
	var latest int64
	_ = e.store.db.QueryRow(`SELECT min(c.activity, coalesce((SELECT max(ts) FROM glassenger_messages WHERE chat = c.id), c.activity)) FROM glassenger_chats c WHERE c.id = ?`, id).Scan(&latest)
	if err == nil {
		_, err = e.once("marking as unread", &markUnreadTask{ThreadKey: key, Watermark: latest - 1, SyncGroup: group})
	}
	if err != nil {
		return errors.New("Marked as unread on this phone only: " + err.Error())
	}
	return nil
}

// unmark takes the mark away when a chat is opened, for Facebook as well.
func (e *Engine) unmark(chat int64) {
	var latest int64
	if e.store.db.QueryRow(`SELECT activity FROM glassenger_chats WHERE id = ? AND unread_mark > 0`, chat).Scan(&latest) != nil {
		return
	}
	_ = e.here(chat, `UPDATE glassenger_chats SET unread_mark = 0, read_to = max(read_to, news, activity) WHERE id = ?`, chat)
	kind, fbKey := e.store.chatType(chat)
	go e.guard("reading", func() { e.tellSeen(chat, fbKey, latest, kind, nil) })
}

// Archive puts a chat away, or brings it back.
func (e *Engine) Archive(chat string, away bool) error {
	id := number(chat)
	var before string
	if err := e.store.db.QueryRow(`SELECT folder FROM glassenger_chats WHERE id = ?`, id).Scan(&before); err != nil {
		return errors.New("There is no such chat any more")
	}
	folder := "inbox"
	if away {
		folder = "archived"
	}
	if err := e.here(id, `UPDATE glassenger_chats SET folder = ?1, archived_at = CASE WHEN ?1 = 'archived' THEN activity ELSE archived_at END WHERE id = ?2`, folder, id); err != nil {
		return err
	}
	key, group, err := e.place(id)
	if err == errUnknown {
		return errors.New("Done on this phone only: " + err.Error())
	}
	var task socket.Task = &unarchiveTask{ThreadID: key, SyncGroup: group}
	if away {
		task = &socket.DeleteThreadTask{ThreadKey: key, RemoveType: removeToShelf, SyncGroup: group}
	}
	if err == nil {
		_, err = e.once("archiving", task)
	}
	if err != nil {
		_ = e.here(id, `UPDATE glassenger_chats SET folder = ? WHERE id = ?`, before, id)
		return err
	}
	// The answer may name the folder that it was in before.
	return e.here(id, `UPDATE glassenger_chats SET folder = ? WHERE id = ?`, folder, id)
}

// DeleteChat deletes a chat for oneself, at Facebook and on this phone. The others keep theirs.
func (e *Engine) DeleteChat(chat string) error {
	id := number(chat)
	key, group, unknown := e.placeQuietly(id) // declining a request must not let anybody in
	if unknown == nil {
		if _, err := e.once("deleting a chat", &socket.DeleteThreadTask{ThreadKey: key, RemoveType: removeForGood, SyncGroup: group}); err != nil {
			return err
		}
	} else if unknown != errUnknown {
		return unknown
	}
	e.writing.Lock()
	gone, err := e.store.forget(id)
	e.writing.Unlock()
	e.forgetFiles(gone)
	e.listener.Changed("messages", chat)
	e.listener.Changed("chats", "")
	e.knock()
	if err == nil && unknown != nil {
		return errors.New("Deleted on this phone only: " + unknown.Error())
	}
	return err
}

// forget deletes what was said in a chat, and tells which messages may have left files. Who is in it stays, for when somebody writes there again.
func (s *archive) forget(chat int64) (gone []place, err error) {
	err = s.write(func(tx *sql.Tx) error {
		rows, err := tx.Query(`SELECT id FROM glassenger_messages WHERE chat = ? AND (kind NOT IN (?, ?) OR thumb <> '' OR reply_url <> '')`, chat, kindText, kindInfo)
		if err != nil {
			return err
		}
		for rows.Next() {
			p := place{chat: chat}
			if rows.Scan(&p.id) == nil {
				gone = append(gone, p)
			}
		}
		_ = rows.Close()
		if _, err := tx.Exec(`INSERT INTO glassenger_gone SELECT ?1, max(coalesce((SELECT activity FROM glassenger_chats WHERE id = ?1), 0), coalesce((SELECT max(ts) FROM glassenger_messages WHERE chat = ?1), 0), 1)
			ON CONFLICT (chat) DO UPDATE SET at = max(at, excluded.at)`, chat); err != nil {
			return err
		}
		for _, name := range []string{"messages", "media", "reactions", "reads", "delivered", "pins"} {
			if _, err := tx.Exec(`DELETE FROM glassenger_`+name+` WHERE chat = ?`, chat); err != nil {
				return err
			}
		}
		_, err = tx.Exec(`UPDATE glassenger_chats SET activity = 0, snippet = '', pinned = 0, unread_mark = 0, archive_end = 1, folder = 'inbox', knocked = 0 WHERE id = ?`, chat)
		return err
	})
	return gone, err
}

// isGone tells whether a message is from before its chat was deleted here.
func isGone(tx *sql.Tx, m message) bool {
	var at int64
	if tx.QueryRow(`SELECT at FROM glassenger_gone WHERE chat = ?`, m.Chat).Scan(&at) == nil && m.TS <= at {
		return true
	}
	return tx.QueryRow(`SELECT at FROM glassenger_changes WHERE chat = ? AND id = ? AND sender = 0`, m.Chat, m.ID).Scan(&at) == nil // see DeleteForMe
}

// MuteUntil turns the notifications and calls of a chat off until a moment, for ever with -1, or on again with 0. In Messenger as well.
func (e *Engine) MuteUntil(chat string, until int64) error {
	id := number(chat)
	key, group, err := e.place(id)
	if err != nil {
		return err
	}
	if _, err = e.once("muting",
		&socket.MuteThreadTask{ThreadKey: key, MuteExpireTimeMS: until, SyncGroup: group},
		&socket.MuteCallsFromThreadTask{ThreadKey: key, MuteCallsExpireTimeMS: until, RequestID: uuid.NewString(), SyncGroup: group}); err != nil {
		return err
	}
	return e.here(id, `UPDATE glassenger_chats SET muted = ?1, muted_calls = ?1 WHERE id = ?2`, until, id)
}

// MuteCalls keeps only the calls of a chat from ringing, for ever, or lets them ring again. In Messenger as well.
func (e *Engine) MuteCalls(chat string, on bool) error {
	id := number(chat)
	key, group, err := e.place(id)
	if err != nil {
		return err
	}
	until := int64(0)
	if on {
		until = -1
	}
	if _, err = e.once("muting calls", &socket.MuteCallsFromThreadTask{ThreadKey: key, MuteCallsExpireTimeMS: until, RequestID: uuid.NewString(), SyncGroup: group}); err != nil {
		return err
	}
	return e.here(id, `UPDATE glassenger_chats SET muted_calls = ? WHERE id = ?`, until, id)
}

// MuteNames keeps quiet about being named in a muted chat, or tells of it again. Messenger's own page has no way that is known here to say
// that, so it only counts on this phone.
func (e *Engine) MuteNames(chat string, on bool) error {
	id, here := number(chat), -1
	if on {
		here = 1
	}
	return e.here(id, `UPDATE glassenger_chats SET names_muted = ? WHERE id = ?`, here, id)
}

// Block keeps somebody from writing and calling, or lets them again.
func (e *Engine) Block(person string, on bool) error {
	id := number(person)
	if id == 0 || id == e.store.self.Load() {
		return errors.New("Nobody to block")
	}
	task := &socket.SetUserBlockStatusTask{BlockeeID: id, RequestID: uuid.NewString()}
	if on {
		task.UserBlockAction = 1
	}
	answer, err := e.once("blocking", task)
	if err != nil {
		return err
	}
	for _, p := range answer.LSResetUserBlockStatus {
		if p.ContactID == id && !p.Success {
			return errors.New("Messenger refused")
		}
	}
	return e.here(id, `INSERT INTO glassenger_people (id, blocked) VALUES (?1, ?2) ON CONFLICT (id) DO UPDATE SET blocked = ?2`, id, on)
}
