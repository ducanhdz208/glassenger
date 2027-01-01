package engine

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"regexp"
	"strconv"
	"strings"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waArmadilloBackupMessage"
	"go.mau.fi/whatsmeow/proto/waMsgApplication"
	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/httpclient"
	"go.mau.fi/mautrix-meta/pkg/messagix/securehistory"
	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
	"go.mau.fi/mautrix-meta/pkg/messagix/types"
)

// What was said in encrypted chats before this phone was logged in lies in a backup at Facebook, locked
// with a PIN of six digits that the person chose in Messenger. The PIN is used once and never stored.

const (
	HistoryUnknown = ""
	HistoryLocked  = "locked"
	HistoryOpen    = "open"
	HistoryNone    = "none" // the account has no such backup
)

// Beginning and Locked are the errors of Older that are none: there is nothing before, or the PIN is needed first.
const (
	Beginning = "beginning"
	Locked    = "locked"
)

var sixDigits = regexp.MustCompile(`^[0-9]{6}$`)

// Unlocked is the answer to a PIN.
type Unlocked struct {
	Result string `json:"result"` // open, wrong, blocked, none, login, retry
	Left   int    `json:"left"`   // tries that are left after a wrong PIN, -1 if Messenger did not say
}

func (e *Engine) historyDevice() *securehistory.Device {
	var device securehistory.Device
	if json.Unmarshal([]byte(e.store.note("history")), &device) != nil {
		return nil
	}
	return &device
}

func (e *Engine) keepHistoryDevice(device *securehistory.Device) error {
	if device == nil {
		return e.store.setNote("history", "")
	}
	text, err := json.Marshal(device)
	if err != nil {
		return err
	}
	return e.store.setNote("history", string(text))
}

func (e *Engine) historyState() string {
	if device := e.historyDevice(); device != nil && device.ID != "" {
		return HistoryOpen
	}
	return e.store.note("backup")
}

// lookForHistory finds out whether there is a backup to unlock, so that nobody is asked for a PIN without need.
func (e *Engine) lookForHistory(ctx context.Context, client *messagix.Client) {
	if e.historyState() == HistoryOpen {
		e.fillChats(ctx, client)
		return
	}
	_, err := client.GetSecureHistoryClient().GetBackup(ctx)
	switch {
	case errors.Is(err, securehistory.ErrNoPINBackup):
		_ = e.store.setNote("backup", HistoryNone)
	case err != nil:
		e.log.Err(err).Msg("Could not look for the encrypted history")
		return
	default:
		_ = e.store.setNote("backup", HistoryLocked)
	}
	e.setState(func(s *status) { s.History = e.historyState() })
}

// Unlock opens the encrypted history with the PIN and answers with an Unlocked as JSON. Messenger allows only a
// few wrong PINs, so nothing here is ever tried twice.
func (e *Engine) Unlock(pin string) string {
	e.unlocking.Lock()
	defer e.unlocking.Unlock()
	if !sixDigits.MatchString(pin) {
		return toJSON(Unlocked{Result: "wrong", Left: -1})
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 90*time.Second)
	defer cancel()
	client, secret := e.clients()
	if client == nil || secret == nil || !secret.WaitForConnection(15*time.Second) {
		return toJSON(Unlocked{Result: "retry", Left: -1})
	}
	if err := e.unlock(ctx, client, secret, pin); err != nil {
		e.log.Err(err).Msg("The encrypted history stays locked")
		return toJSON(refusal(err))
	}
	e.setState(func(s *status) { s.History = HistoryOpen })
	go e.guard("history", func() { e.fillChats(e.log.WithContext(context.Background()), client) })
	return toJSON(Unlocked{Result: "open", Left: -1})
}

func refusal(err error) Unlocked {
	var wrong *securehistory.RecoveryError
	switch {
	case errors.As(err, &wrong) && wrong.AttemptsRemaining != nil && *wrong.AttemptsRemaining == 0:
		return Unlocked{Result: "blocked", Left: 0}
	case errors.As(err, &wrong) && wrong.AttemptsRemaining != nil:
		return Unlocked{Result: "wrong", Left: *wrong.AttemptsRemaining}
	case errors.As(err, &wrong):
		return Unlocked{Result: "wrong", Left: -1}
	case errors.Is(err, securehistory.ErrNoPINBackup):
		return Unlocked{Result: "none", Left: -1}
	case errors.Is(err, securehistory.ErrRecoveryUnavailable), errors.Is(err, httpclient.ErrTokenInvalidated), errors.Is(err, types.ErrPleaseLogIn):
		return Unlocked{Result: "login", Left: -1}
	}
	return Unlocked{Result: "retry", Left: -1}
}

func (e *Engine) unlock(ctx context.Context, client *messagix.Client, secret *whatsmeow.Client, pin string) error {
	history := client.GetSecureHistoryClient()
	backup, err := history.GetBackup(ctx)
	if err != nil {
		return err
	}
	recovery, err := history.RecoverPIN(ctx, backup, pin)
	if err != nil {
		return err
	}
	virtual, err := history.GetVirtualDevice(ctx, backup, e.store.self.Load(), recovery.Code)
	if err != nil {
		return err
	}
	epochs, err := virtual.DeriveEpochs()
	if err != nil {
		return err
	}
	enrollment, err := virtual.PrepareDevice(backup.ID, history.RegistrationID, secret.Store.IdentityKey, epochs)
	if err != nil {
		return err
	}
	device, err := history.AddDevice(ctx, enrollment)
	if err != nil {
		return err
	}
	return e.keepHistoryDevice(device)
}

// olderSecret stores one page of an encrypted chat's past. It tells whether there may be more.
func (e *Engine) olderSecret(ctx context.Context, client *messagix.Client, chat int64, kind table.ThreadType, count int) (bool, error) {
	e.reading.Lock()
	defer e.reading.Unlock()
	device := e.historyDevice()
	if device == nil || device.ID == "" {
		if e.store.note("backup") == HistoryNone {
			return false, nil
		}
		return false, errors.New(Locked)
	}
	var from, end int64
	_ = e.store.db.QueryRow(`SELECT archive_to, archive_end FROM glassenger_chats WHERE id = ?`, chat).Scan(&from, &end)
	if end != 0 {
		return false, nil
	} else if from == 0 {
		from = time.Now().Add(time.Minute).UnixMilli()
	}
	page, err := client.GetSecureHistoryClient().FetchMessages(ctx, device, strconv.FormatInt(chat, 10), true, from, count)
	switch {
	case errors.Is(err, securehistory.ErrArchiveThreadNotFound), errors.Is(err, securehistory.ErrArchiveRangeRejected) && chat == e.store.self.Load():
		return false, e.readTo(chat, from, true)
	case errors.Is(err, securehistory.ErrArchiveDeleted), errors.Is(err, securehistory.ErrArchiveBackupMismatch):
		// The person made a new backup, which has a PIN of its own.
		_ = e.keepHistoryDevice(nil)
		_ = e.store.setNote("backup", HistoryLocked)
		e.setState(func(s *status) { s.History = HistoryLocked })
		return false, errors.New(Locked)
	case errors.Is(err, securehistory.ErrArchiveRangeRejected):
		e.log.Warn().Msg("The server refused the history of one chat")
		return false, errRefusedOne
	case err != nil:
		e.log.Err(err).Msg("Could not read the encrypted history")
		return false, errors.New(plain(err))
	}
	if page.Epochs != nil && len(page.Epochs.Edges) > 0 {
		if device, err = device.WithEpochs(page.Epochs); err != nil {
			return false, err
		} else if err = e.keepHistoryDevice(device); err != nil {
			return false, err
		}
	}
	group := kind == table.ENCRYPTED_OVER_WA_GROUP
	found := page.Decrypt(ctx, device, strconv.FormatInt(chat, 10), e.store.self.Load(), group)
	if len(found) < len(page.Messages) {
		e.log.Warn().Msg("Some old messages could not be decrypted: " + strconv.Itoa(len(page.Messages)-len(found)))
	}
	list := e.fromPage(found, chat)
	e.writing.Lock()
	_, err = e.store.putAll(list, kind)
	e.writing.Unlock()
	if err != nil {
		return false, err
	}
	more := *page.Range.HasMoreBefore && page.Range.Before < from
	if err = e.readTo(chat, page.Range.Before, !more); err != nil {
		return false, err
	}
	e.listener.Changed("messages", strconv.FormatInt(chat, 10))
	e.listener.Changed("chats", "")
	return more, nil
}

func (e *Engine) readTo(chat, to int64, end bool) error {
	_, err := e.store.db.Exec(`UPDATE glassenger_chats SET archive_to = ?, archive_end = ? WHERE id = ?`, to, end, chat)
	return err
}

// recentSecret fetches the latest messages of an encrypted chat from the backup to fill any gap
// missed while offline or after a failed decrypt, without resetting an older archive_to cursor.
func (e *Engine) recentSecret(ctx context.Context, client *messagix.Client, chat int64, kind table.ThreadType, count int) error {
	e.reading.Lock()
	defer e.reading.Unlock()
	device := e.historyDevice()
	if device == nil || device.ID == "" {
		return nil
	}
	from := time.Now().Add(time.Minute).UnixMilli()
	page, err := client.GetSecureHistoryClient().FetchMessages(ctx, device, strconv.FormatInt(chat, 10), true, from, count)
	switch {
	case errors.Is(err, securehistory.ErrArchiveThreadNotFound), errors.Is(err, securehistory.ErrArchiveRangeRejected):
		return nil
	case errors.Is(err, securehistory.ErrArchiveDeleted), errors.Is(err, securehistory.ErrArchiveBackupMismatch):
		_ = e.keepHistoryDevice(nil)
		_ = e.store.setNote("backup", HistoryLocked)
		e.setState(func(s *status) { s.History = HistoryLocked })
		return nil
	case err != nil:
		e.log.Err(err).Msg("Could not catch up an encrypted chat")
		return err
	}
	if page.Epochs != nil && len(page.Epochs.Edges) > 0 {
		if device, err = device.WithEpochs(page.Epochs); err != nil {
			return err
		} else if err = e.keepHistoryDevice(device); err != nil {
			return err
		}
	}
	group := kind == table.ENCRYPTED_OVER_WA_GROUP
	found := page.Decrypt(ctx, device, strconv.FormatInt(chat, 10), e.store.self.Load(), group)
	list := e.fromPage(found, chat)
	e.writing.Lock()
	wrote, err := e.store.putAll(list, kind)
	// Only initialize archive_to if pagination has never started; never overwrite an older cursor.
	if err == nil && page.Range != nil {
		more := page.Range.HasMoreBefore != nil && *page.Range.HasMoreBefore && page.Range.Before < from
		_, _ = e.store.db.Exec(`UPDATE glassenger_chats SET archive_to = ?, archive_end = ? WHERE id = ? AND archive_to = 0 AND archive_end = 0`, page.Range.Before, !more, chat)
	}
	e.writing.Unlock()
	if err != nil {
		return err
	}
	if wrote > 0 {
		e.listener.Changed("messages", strconv.FormatInt(chat, 10))
		e.listener.Changed("chats", "")
	}
	return nil
}

// fromPage turns a page of the backup into messages.
func (e *Engine) fromPage(found []*securehistory.DecryptedMessage, chat int64) (list []message) {
	for _, old := range found {
		if m, ok := fromArchive(old, chat); ok {
			e.complete(&m)
			list = append(list, m)
		}
	}
	return
}

// fromArchive turns an entry of the backup into a message, with its last edit. Entries that are none say false.
func fromArchive(old *securehistory.DecryptedMessage, chat int64) (message, bool) {
	if old == nil || old.Message == nil {
		return message{}, false
	}
	about := old.Message.Message.GetMetadata()
	if chosen := themeArchived(old.Message.Message); chosen != nil && about.GetMessageID() != "" {
		return message{Chat: chat, ID: themeLine + about.GetMessageID(), Sender: number(about.GetSenderID()), TS: old.Message.TimestampMS, Kind: kindInfo, Past: true, theme: chosen}, true
	}
	content := openArchived(old.Message.Message)
	if content == nil || about.GetMessageID() == "" {
		return message{}, false
	}
	kind, text, isMessage := describeSecret(content)
	if !isMessage {
		return message{}, false
	}
	words := said(content)
	var replyID string
	if qm := content.FBApplication.GetMetadata().GetQuotedMessage(); qm != nil {
		replyID = qm.GetStanzaID()
	}
	m := message{
		Chat: chat, ID: about.GetMessageID(), Sender: number(about.GetSenderID()), TS: old.Message.TimestampMS, Kind: kind, Text: text, Link: linkOf(content), ReplyID: replyID, Past: true,
		Media: openMedia(words, old.Attachments), aside: answeredSecret(content),
		marks: secretMarks(content, old.Message.TimestampMS), choices: choicesOf(words), encrypted: true,
	}
	m.read(content, old.Attachments)
	reacted := make(map[int64]int64)
	for _, later := range old.Supplementals {
		if later == nil {
			continue
		}
		change := openArchived(later.Message)
		if change == nil {
			continue
		}
		payload := change.GetConsumerApplication().GetPayload()
		// The same rule as in takeBack and rewrite: only the author counts.
		at, who := later.Message.GetMetadata().GetTimestampMS(), number(later.Message.GetMetadata().GetSenderID())
		m.sawIt(change, who)
		if revoke := payload.GetApplicationData().GetRevoke(); revoke != nil && who == m.Sender && firstOf(revoke.GetKey().GetID(), m.ID) == m.ID {
			return m.takenBack(), true
		}
		if r := payload.GetContent().GetReactionMessage(); r != nil {
			if at >= reacted[who] {
				if m.Reactions == nil {
					m.Reactions = make(map[int64]string)
				}
				m.Reactions[who], reacted[who] = r.GetText(), at
			}
		}
		if edit := payload.GetContent().GetEditMessage(); edit.GetMessage() != nil && editedAt(edit, at) >= m.Edited && who == m.Sender {
			m.Text, m.spoken, m.Edited = edit.GetMessage().GetText(), edit.GetMessage(), editedAt(edit, at)
		}
	}
	m.reactedAt = reacted
	return m, true
}

func openArchived(entry *waArmadilloBackupMessage.BackupMessage) *events.FBMessage {
	var application waMsgApplication.MessageApplication
	packed := entry.GetEncryptedTransportMessage()
	if len(packed) == 0 || proto.Unmarshal(packed, &application) != nil {
		return nil
	}
	opened, err := whatsmeow.DecodeFBApplication(&application)
	if err != nil {
		return nil
	}
	opened.Info = waTypes.MessageInfo{}
	return &opened
}

// fillChats reads the end of the latest encrypted chats, so that the list can show what was said last.
// One chat after the other and with pauses: a person who scrolls would not be faster.
func (e *Engine) fillChats(ctx context.Context, client *messagix.Client) {
	rows, err := e.store.db.Query(`
		SELECT id, type FROM glassenger_chats
		WHERE type IN (15, 16) AND archive_to = 0 AND archive_end = 0 AND folder NOT IN ` + hidden + `
		ORDER BY activity DESC LIMIT 40`)
	if err != nil {
		return
	}
	type unread struct {
		id   int64
		kind table.ThreadType
	}
	var list []unread
	for rows.Next() {
		var c unread
		if rows.Scan(&c.id, &c.kind) == nil {
			list = append(list, c)
		}
	}
	_ = rows.Close()
	for _, c := range list {
		if now, _ := e.clients(); now != client || ctx.Err() != nil {
			return // hung up in the meantime; the rest follows next time
		}
		if _, err = e.olderSecret(ctx, client, c.id, c.kind, 20); err != nil && !errors.Is(err, errRefusedOne) {
			return
		}
		time.Sleep(350 * time.Millisecond)
	}
	e.searchChats(ctx, client)
}

var errRefusedOne = errors.New("Messenger does not give out these messages")

// searchChats looks into the backup for chats with people of whom there is none in the list. Facebook does not name every
// encrypted chat to a new device, but the backup has them. A few people each time, slowly, and nobody twice in a month.
func (e *Engine) searchChats(ctx context.Context, client *messagix.Client) {
	rows, err := e.store.db.Query(`
		SELECT p.id FROM glassenger_tray t JOIN glassenger_people p ON p.id = t.person LEFT JOIN glassenger_chats c ON c.id = p.id
		WHERE p.id <> ? AND p.searched < ? AND (c.id IS NULL OR c.activity = 0) ORDER BY t.rank LIMIT 40`, e.store.self.Load(), time.Now().UnixMilli()-30*day)
	if err != nil {
		return
	}
	var people []int64
	for rows.Next() {
		var id int64
		if rows.Scan(&id) == nil {
			people = append(people, id)
		}
	}
	_ = rows.Close()
	looked, found, wrong := 0, 0, 0
	for _, id := range people {
		if now, _ := e.clients(); now != client || ctx.Err() != nil {
			break
		}
		if _, err = e.olderSecret(ctx, client, id, table.ENCRYPTED_OVER_WA_ONE_TO_ONE, 20); errors.Is(err, errRefusedOne) && wrong < 5 {
			wrong++ // the server stumbles over some people; the others are still worth a look
		} else if err != nil {
			break // it is written down there already
		}
		looked++
		_, _ = e.store.db.Exec(`UPDATE glassenger_people SET searched = ? WHERE id = ?`, time.Now().UnixMilli(), id)
		var there int
		if _ = e.store.db.QueryRow(`SELECT count(*) FROM glassenger_chats WHERE id = ? AND activity > 0`, id).Scan(&there); there > 0 {
			found++
		}
		time.Sleep(600 * time.Millisecond)
	}
	if looked > 0 {
		e.result("search for chats", fmt.Sprintf("%d people looked up in the backup, %d chats found, %d refused", looked, found, wrong))
	}
}

// ---- Pictures ----

const day = 24 * 60 * 60 * 1000

// fetchPictures asks for the people whose picture did not come with the chat list, which is so for most encrypted chats.
func (e *Engine) fetchPictures(ctx context.Context, client *messagix.Client) {
	select {
	case <-ctx.Done():
		return
	case <-time.After(1500 * time.Millisecond): // the list itself comes first
	}
	ids, err := e.store.withoutPicture(time.Now().UnixMilli()-day, 60)
	if err != nil {
		return
	}
	var own int64 // the person's own picture stands for the account
	if e.store.db.QueryRow(`SELECT id FROM glassenger_people WHERE id = ? AND picture = '' AND asked < ?`, e.store.self.Load(), time.Now().UnixMilli()-day).Scan(&own) == nil {
		ids = append([]int64{own}, ids...)
	}
	for _, id := range ids {
		if ctx.Err() != nil || !e.askFor(ctx, client, id) {
			return
		}
	}
	e.findGroups(ctx, client)
	var all, with int
	_ = e.store.db.QueryRow(`SELECT count(*), count(nullif(picture, '')) FROM glassenger_people WHERE id IN (SELECT id FROM glassenger_chats)`).Scan(&all, &with)
	e.log.Info().Msg("Pictures known: " + strconv.Itoa(with) + " of " + strconv.Itoa(all))
}

// askFor asks for one person, as Facebook's own page does, and leaves it a moment before the next. Only an answer
// counts as asked: after an error the person has their turn again with the next connection.
func (e *Engine) askFor(ctx context.Context, client *messagix.Client, id int64) bool {
	if e.find(ctx, client, "glassenger_people", id) == nil {
		_, _ = e.store.db.Exec(`UPDATE glassenger_people SET asked = ? WHERE id = ?`, time.Now().UnixMilli(), id)
		e.listener.Changed("chats", "")
		time.Sleep(150 * time.Millisecond)
		return true
	}
	news, err := client.ExecuteTasks(ctx, &socket.GetContactsFullTask{ContactID: id})
	if err != nil {
		e.log.Err(err).Msg("Could not ask for a picture")
		return false
	}
	e.take(news)
	if err = e.find(ctx, client, "glassenger_people", id); err != nil && !errors.Is(err, errNoDetour) {
		e.log.Err(err).Msg("Could not find the picture of somebody")
	}
	_, _ = e.store.db.Exec(`INSERT INTO glassenger_people (id, asked) VALUES (?1, ?2) ON CONFLICT (id) DO UPDATE SET asked = ?2`, id, time.Now().UnixMilli())
	time.Sleep(200 * time.Millisecond)
	return true
}

// fetchFaces asks for the people in one chat, who may be strangers to the chat list. It does so when the chat is looked at.
func (e *Engine) fetchFaces(chat int64) {
	client, _ := e.clients()
	if client == nil {
		return
	}
	ids, err := e.store.facesMissing(chat, time.Now().UnixMilli()-day, 20)
	if err != nil || len(ids) == 0 {
		return
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 60*time.Second)
	defer cancel()
	for _, id := range ids {
		if !e.askFor(ctx, client, id) {
			return
		}
		e.listener.Changed("messages", strconv.FormatInt(chat, 10))
	}
}

// NoPicture tells that the address of a picture no longer works: they expire after some days. why is for the journal.
func (e *Engine) NoPicture(chat, why string) {
	e.log.Warn().Msg("A picture did not load: " + why)
	client, _ := e.clients()
	id := number(chat)
	if _, again := e.lost.LoadOrStore(id, true); client == nil || again { // once while the app runs
		return
	}
	if strings.Contains(why, "HTTP 4") || strings.Contains(why, "FileNotFound") { // it is gone, and not only out of reach
		e.writing.Lock()
		_, _ = e.store.db.Exec(`UPDATE glassenger_people SET picture = '' WHERE id = ?`, id)
		_, _ = e.store.db.Exec(`UPDATE glassenger_chats SET picture = '' WHERE id = ?`, id)
		e.writing.Unlock()
	}
	go e.guard("pictures", func() {
		ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
		defer cancel()
		if kind, _ := e.store.chatType(id); kind == table.GROUP_THREAD || kind == table.ENCRYPTED_OVER_WA_GROUP {
			_ = e.find(ctx, client, "glassenger_chats", id)
			e.listener.Changed("chats", "")
			return
		}
		e.askFor(ctx, client, id)
		e.listener.Changed("people", "")
		e.lock.Lock()
		reading := e.reads
		e.lock.Unlock()
		if reading != 0 {
			e.listener.Changed("messages", strconv.FormatInt(reading, 10))
		}
	})
}

// Pin keeps a chat at the top of the list, in Glassenger only.
func (e *Engine) Pin(chat string, on bool) error {
	if err := e.store.pin(number(chat), on); err != nil {
		return err
	}
	e.listener.Changed("chats", "")
	return nil
}
