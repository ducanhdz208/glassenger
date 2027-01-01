package engine

import (
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"io/fs"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	_ "github.com/mattn/go-sqlite3"
	"go.mau.fi/whatsmeow/proto/waCommon"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// archive keeps chats, people and messages. Encrypted messages are delivered only once,
// so this is the only copy that Glassenger will ever have of them.
//
// There are two ways in. Through db a change is in the file at once, but the phone's memory may still hold it for a moment: that outlives
// the app, and only a battery that is pulled out can lose it. sure waits until everything up to then lies on the storage, which takes a
// phone some ten milliseconds each time. Before a message is confirmed that will never come again, it has to; for the many small changes
// of keys around it that would only make everything slow.
type archive struct {
	db   *sql.DB
	sure *sql.DB
	self atomic.Int64 // whose account this is, which many read while one logs in or out

	unseen atomic.Bool // the person does not want to be seen as active, and so is not told when others were there

	closeLock sync.Mutex
	close     closeness
}

const (
	stateSent    = 0
	stateSending = 1
	stateFailed  = 2
)

const schema = `
CREATE TABLE IF NOT EXISTS glassenger_chats (
	id INTEGER PRIMARY KEY,
	fb_key INTEGER NOT NULL DEFAULT 0,
	type INTEGER NOT NULL DEFAULT 0,
	name TEXT NOT NULL DEFAULT '',
	picture TEXT NOT NULL DEFAULT '',
	snippet TEXT NOT NULL DEFAULT '',
	activity INTEGER NOT NULL DEFAULT 0,
	read_to INTEGER NOT NULL DEFAULT 0,
	folder TEXT NOT NULL DEFAULT ''
);
CREATE TABLE IF NOT EXISTS glassenger_keys (fb_key INTEGER PRIMARY KEY, chat INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS glassenger_people (
	id INTEGER PRIMARY KEY,
	name TEXT NOT NULL DEFAULT '',
	first TEXT NOT NULL DEFAULT '',
	picture TEXT NOT NULL DEFAULT ''
);
CREATE TABLE IF NOT EXISTS glassenger_members (chat INTEGER NOT NULL, person INTEGER NOT NULL, PRIMARY KEY (chat, person));
CREATE TABLE IF NOT EXISTS glassenger_messages (
	chat INTEGER NOT NULL,
	id TEXT NOT NULL,
	sender INTEGER NOT NULL,
	ts INTEGER NOT NULL,
	kind TEXT NOT NULL,
	text TEXT NOT NULL DEFAULT '',
	url TEXT NOT NULL DEFAULT '',
	otid TEXT NOT NULL DEFAULT '',
	state INTEGER NOT NULL DEFAULT 0,
	PRIMARY KEY (chat, id)
);
CREATE INDEX IF NOT EXISTS glassenger_messages_by_time ON glassenger_messages (chat, ts);
CREATE INDEX IF NOT EXISTS glassenger_messages_by_id ON glassenger_messages (id);
CREATE INDEX IF NOT EXISTS glassenger_messages_by_otid ON glassenger_messages (otid) WHERE otid <> '';
CREATE TABLE IF NOT EXISTS glassenger_media (chat INTEGER NOT NULL, id TEXT NOT NULL, data TEXT NOT NULL, PRIMARY KEY (chat, id));
CREATE TABLE IF NOT EXISTS glassenger_reactions (chat INTEGER NOT NULL, id TEXT NOT NULL, person INTEGER NOT NULL, emoji TEXT NOT NULL, ts INTEGER NOT NULL, PRIMARY KEY (chat, id, person));
CREATE INDEX IF NOT EXISTS glassenger_reactions_by_time ON glassenger_reactions (ts);
CREATE TABLE IF NOT EXISTS glassenger_named (chat INTEGER NOT NULL, id TEXT NOT NULL, PRIMARY KEY (chat, id));
CREATE TABLE IF NOT EXISTS glassenger_reads (chat INTEGER NOT NULL, person INTEGER NOT NULL, upto INTEGER NOT NULL, PRIMARY KEY (chat, person));
CREATE TABLE IF NOT EXISTS glassenger_holes (chat INTEGER PRIMARY KEY, after INTEGER NOT NULL, before INTEGER NOT NULL, id TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS glassenger_tray (person INTEGER PRIMARY KEY, rank INTEGER NOT NULL, note TEXT NOT NULL, at INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS glassenger_notes (name TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS glassenger_themes (id INTEGER PRIMARY KEY, data TEXT NOT NULL DEFAULT '', rank INTEGER NOT NULL DEFAULT -1, asked INTEGER NOT NULL DEFAULT 0);
`

func openStore(dir string) (*archive, error) {
	file := filepath.Join(dir, "glassenger.db")
	if err := keepPrivate(dir, file); err != nil {
		return nil, fmt.Errorf("could not prepare the database: %w", err)
	}
	// What is deleted is written over, and does not stay in the file until something else happens to need the room.
	address := "file:" + file + "?_foreign_keys=on&_journal_mode=WAL&_busy_timeout=5000&_txlock=immediate&_secure_delete=on&_synchronous="
	db, err := sql.Open(driver, address+"NORMAL")
	if err != nil {
		return nil, err
	}
	sure, err := sql.Open(driver, address+"FULL")
	if err != nil {
		return nil, err
	}
	db.SetMaxIdleConns(6) // two are kept by default, and every other one is opened and closed again for a single question
	if _, err = db.Exec(schema + changes); err == nil {
		err = addColumns(db)
	}
	if err == nil {
		_, err = db.Exec(askAgain)
	}
	if err == nil {
		_, err = db.Exec(moved)
	}
	if err == nil {
		_, err = db.Exec(manageSchema + extras + callsByTime + searchSchema)
	}
	if err != nil {
		_, _ = db.Close(), sure.Close()
		return nil, fmt.Errorf("could not prepare the database: %w", err)
	}
	return &archive{db: db, sure: sure}, nil
}

// keepPrivate lets nobody but Glassenger read the database: the keys of the encrypted chats lie in it. SQLite gives the two files beside it the
// rights of the first one, so that one is made here. Those of an earlier version are changed.
func keepPrivate(dir, file string) error {
	if _, err := os.Stat(file); errors.Is(err, fs.ErrNotExist) {
		made, err := os.OpenFile(file, os.O_CREATE|os.O_EXCL|os.O_WRONLY, 0o600)
		if err == nil {
			err = made.Close()
		}
		if err != nil && !errors.Is(err, fs.ErrExist) {
			return err
		}
	}
	// Where the rights can't be changed, what is there is opened all the same.
	_ = os.Chmod(dir, 0o700)
	for _, ending := range []string{"", "-wal", "-shm"} {
		_ = os.Chmod(file+ending, 0o600)
	}
	return nil
}

// What came after 0.1.0. A phone that is updated keeps its database, so every column is added on its own.
var laterColumns = []struct{ table, column, kind string }{
	{"glassenger_chats", "muted", "INTEGER NOT NULL DEFAULT 0"},      // until when, -1 for ever
	{"glassenger_chats", "emoji", "TEXT NOT NULL DEFAULT ''"},        // the one that the people in it have chosen
	{"glassenger_chats", "pinned", "INTEGER NOT NULL DEFAULT 0"},     // when it was pinned, in Glassenger only
	{"glassenger_chats", "open_id", "INTEGER NOT NULL DEFAULT 0"},    // the chat before it was encrypted
	{"glassenger_chats", "archive_to", "INTEGER NOT NULL DEFAULT 0"}, // how far back the locked history was read
	{"glassenger_chats", "archive_end", "INTEGER NOT NULL DEFAULT 0"},
	{"glassenger_members", "nick", "TEXT NOT NULL DEFAULT ''"},
	{"glassenger_messages", "width", "INTEGER NOT NULL DEFAULT 0"}, // of a picture, so that its room is known before it is loaded
	{"glassenger_messages", "height", "INTEGER NOT NULL DEFAULT 0"},
	{"glassenger_messages", "link", "TEXT NOT NULL DEFAULT ''"},  // where a card leads
	{"glassenger_messages", "quote", "TEXT NOT NULL DEFAULT ''"}, // the note that was answered
	{"glassenger_tray", "story", "TEXT NOT NULL DEFAULT ''"},     // by which a note is answered, empty where that is not wanted
	{"glassenger_tray", "ends", "INTEGER NOT NULL DEFAULT 0"},
	{"glassenger_tray", "audience", "TEXT NOT NULL DEFAULT ''"},    // of the own note, as far as it is known
	{"glassenger_people", "seen", "INTEGER NOT NULL DEFAULT 0"},    // when somebody was certainly there the last time
	{"glassenger_chats", "parent", "INTEGER NOT NULL DEFAULT 0"},   // the community
	{"glassenger_chats", "sync_seq", "INTEGER NOT NULL DEFAULT 0"}, // how much of a community chat Facebook has given out
	{"glassenger_chats", "sync_at", "INTEGER NOT NULL DEFAULT 0"},
	{"glassenger_people", "detour", "TEXT NOT NULL DEFAULT ''"}, // a path that leads to the picture, see detour.go
	{"glassenger_chats", "detour", "TEXT NOT NULL DEFAULT ''"},
	{"glassenger_people", "searched", "INTEGER NOT NULL DEFAULT 0"}, // when the backup was last looked through for a chat with them
	{"glassenger_people", "asked", "INTEGER NOT NULL DEFAULT 0"},    // when Facebook was last asked for the picture
	{"glassenger_chats", "theme_color", "INTEGER NOT NULL DEFAULT 0"},
	{"glassenger_messages", "reply_id", "TEXT NOT NULL DEFAULT ''"},
	{"glassenger_messages", "reply_sender", "TEXT NOT NULL DEFAULT ''"},
	{"glassenger_messages", "reply_text", "TEXT NOT NULL DEFAULT ''"},
	{"glassenger_messages", "reply_url", "TEXT NOT NULL DEFAULT ''"},
	{"glassenger_chats", "muted_mentions", "INTEGER NOT NULL DEFAULT 0"}, // until when, as with muted
	{"glassenger_chats", "theme", "INTEGER NOT NULL DEFAULT 0"},          // see themes.go
	{"glassenger_chats", "theme_by", "INTEGER NOT NULL DEFAULT 0"},       // who told it
	{"glassenger_chats", "theme_asked", "INTEGER NOT NULL DEFAULT 0"},    // when Facebook was asked for it
	{"glassenger_chats", "theme_at", "INTEGER NOT NULL DEFAULT 0"},       // when it was told, or chosen
	{"glassenger_messages", "duration", "INTEGER NOT NULL DEFAULT 0"},    // of a voice message or a video, and what follows of files as well: see details.go
	{"glassenger_messages", "size", "INTEGER NOT NULL DEFAULT 0"},
	{"glassenger_messages", "mime", "TEXT NOT NULL DEFAULT ''"},
	{"glassenger_messages", "name", "TEXT NOT NULL DEFAULT ''"},
	{"glassenger_messages", "wave", "TEXT NOT NULL DEFAULT ''"},
	{"glassenger_messages", "play", "TEXT NOT NULL DEFAULT ''"},
	{"glassenger_messages", "about", "TEXT NOT NULL DEFAULT ''"}, // whether the answer is to a note, a story or a post
	{"glassenger_messages", "thumb", "TEXT NOT NULL DEFAULT ''"},
	{"glassenger_messages", "edited", "INTEGER NOT NULL DEFAULT 0"},
	{"glassenger_chats", "told_to", "INTEGER NOT NULL DEFAULT 0"},     // up to where Facebook knows that it was read
	{"glassenger_chats", "news", "INTEGER NOT NULL DEFAULT 0"},        // see unread.go
	{"glassenger_chats", "unread_mark", "INTEGER NOT NULL DEFAULT 0"}, // how far it had come when the person marked it as unread
	{"glassenger_chats", "archived_at", "INTEGER NOT NULL DEFAULT 0"}, // the same for the archive, see manage.go
	{"glassenger_chats", "left_at", "INTEGER NOT NULL DEFAULT 0"},     // when the person left this group
	{"glassenger_members", "admin", "INTEGER NOT NULL DEFAULT 0"},
	{"glassenger_people", "blocked", "INTEGER NOT NULL DEFAULT 0"},
	{"glassenger_messages", "changed", "INTEGER NOT NULL DEFAULT 0"}, // this and what follows: see marks.go
	{"glassenger_messages", "forwarded", "INTEGER NOT NULL DEFAULT 0"},
	{"glassenger_messages", "big", "INTEGER NOT NULL DEFAULT 0"},
	{"glassenger_messages", "expires", "INTEGER NOT NULL DEFAULT 0"},
	{"glassenger_messages", "poll", "TEXT NOT NULL DEFAULT ''"},
	{"glassenger_messages", "source", "TEXT NOT NULL DEFAULT ''"}, // the message that this one passes on, until it is sent
	{"glassenger_chats", "timer", "INTEGER NOT NULL DEFAULT 0"},   // after how many seconds messages disappear
	{"glassenger_chats", "timer_at", "INTEGER NOT NULL DEFAULT 0"},
	{"glassenger_chats", "invite", "TEXT NOT NULL DEFAULT ''"},        // the link by which others can join a group
	{"glassenger_messages", "mentions", "TEXT NOT NULL DEFAULT ''"},   // who is named in it, see mentions.go
	{"glassenger_messages", "edits", "INTEGER NOT NULL DEFAULT 0"},    // how often the words were changed
	{"glassenger_messages", "once", "INTEGER NOT NULL DEFAULT 0"},     // may be looked at one time: 1, or has been: 2, see viewonce.go
	{"glassenger_messages", "lasting", "INTEGER NOT NULL DEFAULT 0"},  // after how many seconds it disappears once it is seen, see marks.go
	{"glassenger_chats", "muted_calls", "INTEGER NOT NULL DEFAULT 0"}, // until when, as with muted
	{"glassenger_chats", "names_muted", "INTEGER NOT NULL DEFAULT 0"}, // chosen on this phone: 1 muted, -1 not, 0 as Messenger says in muted_mentions
	{"glassenger_chats", "knocked", "INTEGER NOT NULL DEFAULT 0"},     // a request that the person has seen in its list
	{"glassenger_chats", "asks", "INTEGER NOT NULL DEFAULT 0"},        // whether an admin has to let in who comes by the link
	{"glassenger_chats", "no_picture", "INTEGER NOT NULL DEFAULT 0"},  // when Facebook last gave none for this group, see detour.go
}

// askAgain forgets once whom 0.2.0 and 0.2.1 had asked for a picture: they noted it even when no answer came.
const askAgain = `
UPDATE glassenger_people SET asked = 0 WHERE NOT EXISTS (SELECT 1 FROM glassenger_notes WHERE name = 'asked again');
INSERT OR IGNORE INTO glassenger_notes VALUES ('asked again', '1');
-- Up to 0.2.1 encrypted pictures were stored without their keys. The history has them, so it is read once more.
UPDATE glassenger_chats SET archive_to = 0, archive_end = 0 WHERE NOT EXISTS (SELECT 1 FROM glassenger_notes WHERE name = 'pictures again')
	AND id IN (SELECT chat FROM glassenger_messages WHERE kind IN ('Photo', 'Sticker') AND url = '');
INSERT OR IGNORE INTO glassenger_notes VALUES ('pictures again', '1');
-- Up to 0.3.1 reactions were left out.
UPDATE glassenger_chats SET archive_to = 0, archive_end = 0 WHERE type IN (15, 16) AND NOT EXISTS (SELECT 1 FROM glassenger_notes WHERE name = 'reactions again');
INSERT OR IGNORE INTO glassenger_notes VALUES ('reactions again', '1');
-- Up to 0.9.0 cards had no words.
UPDATE glassenger_chats SET archive_to = 0, archive_end = 0 WHERE type IN (15, 16) AND NOT EXISTS (SELECT 1 FROM glassenger_notes WHERE name = 'cards again')
	AND id IN (SELECT chat FROM glassenger_messages WHERE kind = 'Link' AND text = '');
INSERT OR IGNORE INTO glassenger_notes VALUES ('cards again', '1');
-- Up to 1.2.0 voice messages, videos and files in encrypted chats were stored without their keys.
UPDATE glassenger_chats SET archive_to = 0, archive_end = 0 WHERE type IN (15, 16) AND NOT EXISTS (SELECT 1 FROM glassenger_notes WHERE name = 'voices again')
	AND id IN (SELECT chat FROM glassenger_messages WHERE kind IN ('Voice message', 'Video', 'File'));
INSERT OR IGNORE INTO glassenger_notes VALUES ('voices again', '1');
-- Up to 1.2.0 answers to notes and stories came without the words, and without what they answer.
UPDATE glassenger_chats SET archive_to = 0, archive_end = 0 WHERE type IN (15, 16) AND NOT EXISTS (SELECT 1 FROM glassenger_notes WHERE name = 'answers again')
	AND id IN (SELECT chat FROM glassenger_messages WHERE kind = 'Text' AND text = 'Answered a story' OR kind = 'Link' AND text LIKE 'Shared something%');
INSERT OR IGNORE INTO glassenger_notes VALUES ('answers again', '1');
-- Up to 0.8.0 a detour was taken for the address of a picture.
UPDATE glassenger_people SET detour = picture, picture = '', asked = 0 WHERE picture LIKE '/%';
UPDATE glassenger_chats SET detour = picture, picture = '' WHERE picture LIKE '/%';`

// tidied goes through all messages, so it is done once and not at every start.
const tidied = `
-- Up to 0.11.0 a picture that Facebook had named twice was shown twice.
DELETE FROM glassenger_messages WHERE instr(id, '#') > 0 AND url LIKE 'http%' AND EXISTS (SELECT 1 FROM glassenger_messages o WHERE o.chat = glassenger_messages.chat
	AND o.id = substr(glassenger_messages.id, 1, instr(glassenger_messages.id, '#') - 1) AND substr(o.url, 1, instr(o.url || '?', '?')) = substr(glassenger_messages.url, 1, instr(glassenger_messages.url || '?', '?')));
-- Up to 0.10.0 the thumb was shown as the sticker that it is for Facebook.
UPDATE glassenger_messages SET kind = 'Text', text = '👍', url = '' WHERE kind = 'Sticker' AND (url LIKE '%39178562_1505197616293642%' OR url LIKE '%369239%');`

func (s *archive) tidyOnce() error {
	if s.note("tidied") != "" {
		return nil
	}
	if _, err := s.db.Exec(tidied); err != nil {
		return err
	}
	return s.setNote("tidied", "1")
}

func addColumns(db *sql.DB) error {
	for _, c := range laterColumns {
		var known int
		if err := db.QueryRow(`SELECT count(*) FROM pragma_table_info(?) WHERE name = ?`, c.table, c.column).Scan(&known); err != nil {
			return err
		} else if known > 0 {
			continue
		}
		if _, err := db.Exec("ALTER TABLE " + c.table + " ADD COLUMN " + c.column + " " + c.kind); err != nil {
			return err
		}
		var repair string
		switch c.column {
		case "news":
			repair = pastIsRead
		case "muted_calls": // muting has always muted both
			repair = `UPDATE glassenger_chats SET muted_calls = muted`
		}
		if repair != "" {
			if _, err := db.Exec(repair); err != nil {
				return err
			}
		}
	}
	return nil
}

func (s *archive) note(name string) (value string) {
	_ = s.db.QueryRow(`SELECT value FROM glassenger_notes WHERE name = ?`, name).Scan(&value)
	return
}

func (s *archive) setNote(name, value string) error {
	_, err := s.db.Exec(`INSERT INTO glassenger_notes VALUES (?, ?) ON CONFLICT (name) DO UPDATE SET value = excluded.value`, name, value)
	return err
}

// ---- Writing ----

type message struct {
	Chat        int64
	ID          string
	Sender      int64
	TS          int64
	Kind        string
	Text        string
	URL         string
	OTID        string
	Link        string
	ReplyID     string
	ReplySender string
	ReplyText   string
	ReplyURL    string
	State       int
	Width       int64
	Height      int64
	Media       *media // what is needed to open something encrypted
	details
	// Reactions that came along out of the history, by person.
	Reactions map[int64]string
	reactedAt map[int64]int64
	Edited    int64                 // when the words were last changed, in an encrypted chat
	Past      bool                  // it comes from an old page or out of the backup, see unread.go
	spoken    *waCommon.MessageText // what was said in an encrypted chat, with whom it names
	secret    *onceKey              // opens what may be looked at one time
	seenBy    []int64               // who has looked at it, as far as the backup tells
	screen    int                   // a picture of the screen was taken (1) or a film of it (2)
	theme     *themeChosen          // somebody chose another one for the chat, see rethemed.go
	more      []message             // the other pictures or contacts of an encrypted message, or the card below its words
	aside                           // the note or story that it answers
	marks
	encrypted bool     // it came from somebody's device or out of the backup, with an ID that its sender chose
	namesMe   bool     // the person is mentioned in it, see telling.go
	choices   []string // the answers of a poll in an encrypted chat
	// Outgoing-only wire metadata (not stored in SQLite).
	mentionsJSON string
	load         *load // what it carries, on its way to Facebook, see ahead.go
}

// put stores a message. A message that was sent from here comes back from Facebook with an ID of
// its own; the two are recognised by their otid and become one.
func put(tx *sql.Tx, self int64, m message) error {
	if m.encrypted && reserved(m.ID) {
		return errNotTheirs
	}
	if isGone(tx, m) || m.Expires > 0 && m.Expires <= time.Now().UnixMilli() {
		return nil
	}
	m, stays, err := asItIs(tx, m)
	if err != nil {
		return err
	} else if stays {
		return arrived(tx, self, m)
	}
	// Only now that it is known to be theirs. The answers of a poll go by chat and message, or one chat could change those of another.
	if len(m.choices) > 0 {
		m.Poll = sealed + strconv.FormatInt(m.Chat, 10) + "/" + m.ID
		if err = putChoices(tx, m.Poll, m.choices); err != nil {
			return err
		}
	}
	if m.Media != nil {
		if m.Media.pictured() {
			m.URL = secretURL + m.ID
		}
		if m.Media.Kind == mediaGIF {
			m.Kind = kindGIF // it comes as a video
		}
		m.Width, m.Height, m.details = m.Media.Width, m.Media.Height, m.Media.details
		text, err := json.Marshal(m.Media)
		if err != nil {
			return err
		}
		if _, err = tx.Exec(`INSERT INTO glassenger_media VALUES (?, ?, ?) ON CONFLICT (chat, id) DO UPDATE SET data = excluded.data`, m.Chat, m.ID, string(text)); err != nil {
			return err
		}
	}
	if m.OTID != "" && m.Sender == self {
		m.details.inherit(tx, m.Chat, m.OTID, m.ID)
		if _, err := tx.Exec(`DELETE FROM glassenger_messages WHERE chat = ? AND otid = ? AND otid <> '' AND id <> ?`, m.Chat, m.OTID, m.ID); err != nil {
			return err
		}
	}
	_, err = tx.Exec(`
		INSERT INTO glassenger_messages (chat, id, sender, ts, kind, text, url, otid, state, width, height, quote, link, reply_id, reply_sender, reply_text, reply_url) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
		ON CONFLICT (chat, id) DO UPDATE SET
			ts = CASE WHEN ts / 1000 = excluded.ts / 1000 THEN ts ELSE excluded.ts END, kind = excluded.kind, text = excluded.text,
			url = CASE WHEN excluded.kind = 'Text' THEN excluded.url WHEN excluded.url = '' THEN url ELSE excluded.url END,
			link = CASE WHEN excluded.link = '' THEN link ELSE excluded.link END,
			quote = CASE WHEN excluded.quote = '' THEN quote ELSE excluded.quote END,
			reply_id = CASE WHEN excluded.reply_id = '' THEN reply_id ELSE excluded.reply_id END,
			reply_sender = CASE WHEN excluded.reply_sender = '' THEN reply_sender ELSE excluded.reply_sender END,
			reply_text = CASE WHEN excluded.reply_text = '' THEN reply_text ELSE excluded.reply_text END,
			reply_url = CASE WHEN excluded.reply_url = '' THEN reply_url ELSE excluded.reply_url END,
			state = excluded.state, width = excluded.width, height = excluded.height`,
		m.Chat, m.ID, m.Sender, m.TS, m.Kind, m.Text, m.URL, m.OTID, m.State, m.Width, m.Height, m.quote, m.Link, m.ReplyID, m.ReplySender, m.ReplyText, m.ReplyURL)
	if err != nil {
		return err
	}
	if m.Kind == kindUnsent {
		if err = erase(tx, m.Chat, m.ID); err != nil {
			return err
		}
		return arrived(tx, self, m)
	}
	if _, err = tx.Exec(`UPDATE glassenger_messages SET edited = ? WHERE chat = ? AND id = ?`, m.Edited, m.Chat, m.ID); err != nil {
		return err
	}
	if err = m.details.write(tx, m.Chat, m.ID); err != nil {
		return err
	}
	if err = m.marks.write(tx, m.Chat, m.ID); err != nil {
		return err
	}
	if err = m.aside.put(tx, m); err != nil {
		return err
	}
	if err = m.beside(tx, self); err != nil {
		return err
	}
	if m.namesMe {
		if _, err = tx.Exec(keepNamed, m.Chat, m.ID); err != nil {
			return err
		}
	}
	for person, emoji := range m.Reactions {
		at := max(m.reactedAt[person], m.TS)
		var known int64 // the backup lags behind what came in live
		if tx.QueryRow(`SELECT ts FROM glassenger_reactions WHERE chat = ? AND id = ? AND person = ?`, m.Chat, m.ID, person).Scan(&known) == nil && known/1000 > at/1000 {
			continue
		}
		if err = react(tx, m.Chat, m.ID, person, emoji, at); err != nil {
			return err
		}
	}
	if m.Sender != self && m.Kind != kindInfo {
		if _, err = tx.Exec(`UPDATE glassenger_people SET seen = max(seen, ?) WHERE id = ?`, m.TS, m.Sender); err != nil {
			return err
		}
	}
	return arrived(tx, self, m)
}

// line is what the chat list shows of a message.
func (m message) line() string {
	if m.Text != "" {
		return m.Text
	}
	return m.Kind
}

// ensureChat makes sure that a message has a chat to be in, even if Facebook has not described it yet.
func ensureChat(tx *sql.Tx, id int64, kind table.ThreadType) error {
	_, err := tx.Exec(`
		INSERT INTO glassenger_chats (id, type, folder) VALUES (?, ?, 'inbox')
		ON CONFLICT (id) DO UPDATE SET type = CASE WHEN type = 0 THEN excluded.type ELSE type END`, id, int64(kind))
	if err == nil && kind.IsWhatsApp() { // it was a normal chat so far, and is encrypted from now on
		_, err = tx.Exec(`UPDATE glassenger_chats SET type = ?, open_id = id, fb_key = 0, theme_by = min(theme_by, 1), folder = CASE WHEN folder LIKE 'e2ee_cutover%' THEN 'inbox' ELSE folder END
			WHERE id = ? AND type NOT IN (15, 16)`, int64(kind), id)
	}
	return err
}

func (s *archive) shut() { _, _ = s.sure.Close(), s.db.Close() }

func (s *archive) write(do func(tx *sql.Tx) error) error { return within(s.db, do) }

// writeForGood is for what is delivered only once.
func (s *archive) writeForGood(do func(tx *sql.Tx) error) error { return within(s.sure, do) }

func within(db *sql.DB, do func(tx *sql.Tx) error) error {
	tx, err := db.Begin()
	if err != nil {
		return err
	}
	defer tx.Rollback()
	if err = do(tx); err != nil {
		return err
	}
	return tx.Commit()
}

func (s *archive) putMessage(m message, kind table.ThreadType) error {
	return s.write(func(tx *sql.Tx) error { return s.putInto(tx, m, kind) })
}

// putForGood is putMessage for what is delivered only once. When it returns, not even an empty battery can take it away.
func (s *archive) putForGood(m message, kind table.ThreadType) error {
	return s.writeForGood(func(tx *sql.Tx) error {
		m.TS = moment(tx, m.Chat, m.ID, m.TS)
		return s.putInto(tx, m, kind)
	})
}

// putAll stores a page out of the past in one go. Each message on its own would keep the live ones waiting.
func (s *archive) putAll(list []message, kind table.ThreadType) (stored int, err error) {
	err = s.write(func(tx *sql.Tx) error {
		for _, m := range list {
			if err := s.putInto(tx, m, kind); err == nil {
				stored++
			} else if !errors.Is(err, errNotTheirs) {
				return err
			}
		}
		return nil
	})
	return
}

func (s *archive) putInto(tx *sql.Tx, m message, kind table.ThreadType) error {
	if err := ensureChat(tx, m.Chat, kind); err != nil {
		return err
	}
	if m.theme != nil {
		if err := wearArchived(tx, m); err != nil {
			return err
		}
	}
	return put(tx, s.self.Load(), m)
}

// moment sets apart what was said in one second. The encrypted connection counts in whole ones, but a message with the time of another
// would be read and told as soon as that one is. They come in their order. One that is here already keeps its time.
func moment(tx *sql.Tx, chat int64, id string, at int64) int64 {
	if at <= 0 || at%1000 != 0 {
		return at
	}
	var known, last int64
	if tx.QueryRow(`SELECT coalesce((SELECT ts FROM glassenger_messages WHERE chat = ?1 AND id = ?2), 0), coalesce((SELECT max(ts) FROM glassenger_messages WHERE chat = ?1 AND ts >= ?3 AND ts < ?3 + 1000), 0)`,
		chat, id, at).Scan(&known, &last) != nil {
		return at
	} else if known/1000 == at/1000 {
		return known
	} else if last > 0 {
		return min(last+1, at+998)
	}
	return at
}

// settle ends the sending of a message, with the ID that Facebook gave it if there is one.
func (s *archive) settle(chat int64, id, newID string, ts int64, state int) error {
	return s.write(func(tx *sql.Tx) error {
		ts = moment(tx, chat, id, ts)
		if ts > 0 && state == stateSent { // up to now it had the time of this phone
			if _, err := tx.Exec(`UPDATE glassenger_chats SET read_to = max(read_to, ?1), activity = CASE WHEN activity = (SELECT ts FROM glassenger_messages WHERE chat = ?2 AND id = ?3) THEN max(?1, news) ELSE max(activity, ?1) END
				WHERE id = ?2`, ts, chat, id); err != nil {
				return err
			}
			for _, name := range []string{"delivered", "reads"} { // another phone may have been faster than this answer
				if _, err := tx.Exec(`UPDATE glassenger_`+name+` SET upto = ?1 WHERE chat = ?2 AND upto = (SELECT ts FROM glassenger_messages WHERE chat = ?2 AND id = ?3)`, ts, chat, id); err != nil {
					return err
				}
			}
		}
		if newID != "" && newID != id {
			var known int
			if err := tx.QueryRow(`SELECT count(*) FROM glassenger_messages WHERE chat = ? AND id = ?`, chat, newID).Scan(&known); err != nil {
				return err
			}
			if known > 0 { // it has already come back over the live connection
				_, err := tx.Exec(`DELETE FROM glassenger_messages WHERE chat = ? AND id = ?`, chat, id)
				return err
			}
		} else {
			newID = id
		}
		// What somebody has got was sent, even if the answer never came, see wasSent.
		_, err := tx.Exec(`UPDATE glassenger_messages SET id = ?1, state = CASE WHEN ?2 = ?7 AND state = ?8 THEN state ELSE ?2 END, ts = CASE WHEN ?3 > 0 THEN ?3 ELSE ts END,
			url = CASE WHEN url = ?6 || id THEN ?6 || ?1 ELSE url END WHERE chat = ?4 AND id = ?5`, newID, state, ts, chat, id, secretURL, stateFailed, stateSent)
		return err
	})
}

func (s *archive) markRead(chat, upTo int64) error {
	_, err := s.db.Exec(`UPDATE glassenger_chats SET read_to = max(read_to, ?) WHERE id = ?`, upTo, chat)
	return err
}

// interrupted marks what was still on its way when the app was closed. It may or may not have arrived,
// so it is never sent again by itself.
func (s *archive) interrupted() error {
	_, err := s.db.Exec(`UPDATE glassenger_messages SET state = ? WHERE state <> 0 AND state = ?`, stateFailed, stateSending) // the first part leads to the index
	return err
}

// ---- Reading ----

type Chat struct {
	ID         string   `json:"id"`
	Name       string   `json:"name"`
	Called     string   `json:"called,omitempty"` // for short: the nickname or the first name of the other one, if it is known
	Picture    string   `json:"picture"`
	Spare      string   `json:"spare"` // another address, for when the first one is dead
	Faces      []string `json:"faces"` // of a group without a picture of its own
	Snippet    string   `json:"snippet"`
	Mine       bool     `json:"mine"`   // the snippet was said by the person themself
	Sender     string   `json:"sender"` // who said it, in a group
	Activity   int64    `json:"activity"`
	Unread     bool     `json:"unread"`
	Encrypted  bool     `json:"encrypted"`
	Group      bool     `json:"group"`
	Muted      bool     `json:"muted"`
	Pinned     bool     `json:"pinned"`
	Emoji      string   `json:"emoji"`
	ThemeColor int64    `json:"themeColor,omitempty"`
	Theme      string   `json:"theme,omitempty"` // its number, see themes.go
	Close      float64  `json:"close"`           // how much was said there lately, see close.go
	Seen       int64    `json:"seen"`            // when the other one was there the last time, as far as is known

	// These are added by adorn, see manage.go.
	Folder     string `json:"folder,omitempty"`     // the list beside the chats that it lies in
	MutedUntil int64  `json:"mutedUntil,omitempty"` // -1 for ever
	ReadTo     int64  `json:"readTo,omitempty"`
	Left       bool   `json:"left,omitempty"`    // the person is not in this group any more
	Blocked    bool   `json:"blocked,omitempty"` // by the person
	Timer      int64  `json:"timer,omitempty"`   // after how many seconds messages disappear
	CallsMuted bool   `json:"callsMuted,omitempty"`
	NamesMuted bool   `json:"namesMuted,omitempty"` // being named there is not told while the chat is muted

	Mark string `json:"mark,omitempty"` // how far the latest message has come, if it is an own one, see ownMark
}

type Message struct {
	ID     string `json:"id"`
	From   string `json:"from"`
	Sender string `json:"sender"`           // the name
	Called string `json:"called,omitempty"` // as Chat.Called
	Face   string `json:"face"`             // the picture
	Mine   bool   `json:"mine"`
	TS     int64  `json:"ts"`
	Kind   string `json:"kind"`
	Text   string `json:"text"`
	URL    string `json:"url"`
	Width  int64  `json:"width"`
	Height int64  `json:"height"`
	State  int    `json:"state"`
	Tag    string `json:"tag,omitempty"` // of an own message: stays the same while the ID changes

	Quote       string     `json:"quote,omitempty"`
	About       string     `json:"about,omitempty"` // what is answered and is no message: a note, a story or a post, see stories.go
	Thumb       string     `json:"thumb,omitempty"` // the picture of that story
	Link        string     `json:"link,omitempty"`
	ReplyID     string     `json:"replyId,omitempty"`
	ReplySender string     `json:"replySender,omitempty"`
	ReplyText   string     `json:"replyText,omitempty"`
	ReplyURL    string     `json:"replyUrl,omitempty"`
	ReplyKind   string     `json:"replyKind,omitempty"`
	Reactions   []Reaction `json:"reactions,omitempty"`
	Named       bool       `json:"named,omitempty"` // the person was mentioned, see telling.go
	Ballot      *Ballot    `json:"ballot,omitempty"`
	Mentions    []Mention  `json:"mentions,omitempty"` // who is named in the words
	details
	marks
}

// A chat between two people that was moved to encryption keeps its number. Facebook does not always send the encrypted one, neither
// to its own web page nor to Glassenger, so the old one becomes it. moved does that.
const moved = `UPDATE glassenger_chats SET type = 15, open_id = id, fb_key = 0, folder = 'inbox', theme_by = min(theme_by, 1) WHERE type = 1 AND folder = 'e2ee_cutover'`

// The groups of a community stand among the other chats, as in the app.
// A group that is moved to encryption gets another number. The old one is shown as long as the new one is not there.
const lonely = `(c.folder = 'community' AND c.type IN ` + communityTypes + ` OR c.folder = 'e2ee_cutover' AND c.type = 2 AND NOT EXISTS (
	SELECT 1 FROM glassenger_keys k JOIN glassenger_chats o ON o.id = k.chat WHERE k.fb_key = c.id AND o.id <> c.id AND o.activity > 0))`

// hidden folders hold message requests, spam, archived chats and old chats that were replaced by an encrypted one.
const hidden = `('other', 'spam', 'pending', 'montage', 'hidden', 'legacy', 'disabled', 'blocked', 'community', 'restricted', 'archived', 'e2ee_cutover', 'e2ee_cutover_archived', 'e2ee_cutover_pending', 'e2ee_cutover_other', 'salsa_restricted', 'messenger_marketing_message')`

func (s *archive) chats() ([]Chat, error) { return s.chatsWhere(listed) }

func (s *archive) chatsWhere(which string) ([]Chat, error) {
	close := s.closest(time.Now())
	rows, err := s.db.Query(`
		SELECT c.id, c.type, c.name, c.picture, c.snippet, c.activity, c.news > c.read_to, c.news, c.muted, c.pinned, c.emoji, c.theme_color, coalesce(nullif(c.theme, 0), ''), coalesce(f.name, ''), coalesce(f.picture, ''),
			coalesce(p.name, ''), coalesce(p.first, ''), coalesce(p.picture, ''), coalesce(p.seen, 0), coalesce(own.nick, ''),
			coalesce(l.sender, 0), coalesce(l.ts, 0), coalesce(l.kind, ''), coalesce(l.text, ''),
			coalesce(nullif(ln.nick, ''), nullif(lp.first, ''), lp.name, ''), coalesce(l.state, 0),
			coalesce((SELECT max(upto) FROM glassenger_delivered WHERE chat = c.id), 0), coalesce((SELECT max(upto) FROM glassenger_reads WHERE chat = c.id), 0),
			coalesce((SELECT group_concat(called, ', ') FROM (
				SELECT coalesce(nullif(m.nick, ''), nullif(q.first, ''), q.name) AS called
				FROM glassenger_members m JOIN glassenger_people q ON q.id = m.person
				WHERE m.chat = c.id AND m.person <> ?1 AND q.name <> '' ORDER BY q.name LIMIT 4)), ''),
			coalesce((SELECT group_concat(picture, ' ') FROM (
				SELECT q.picture FROM glassenger_members m JOIN glassenger_people q ON q.id = m.person
				WHERE m.chat = c.id AND m.person <> ?1 AND q.picture <> '' ORDER BY q.name LIMIT 2)), '')
		FROM glassenger_chats c
			LEFT JOIN glassenger_people p ON p.id = c.id
			LEFT JOIN glassenger_chats f ON f.id = c.parent AND c.parent > 0
			LEFT JOIN glassenger_members own ON own.chat = c.id AND own.person = c.id
			LEFT JOIN glassenger_messages l ON l.chat = c.id AND l.id = (
				SELECT id FROM glassenger_messages WHERE chat = c.id ORDER BY ts DESC, id DESC LIMIT 1)
			LEFT JOIN glassenger_people lp ON lp.id = l.sender
			LEFT JOIN glassenger_members ln ON ln.chat = c.id AND ln.person = l.sender
		WHERE `+which+` AND c.activity > 0
			AND NOT (c.type IN (17, 27) AND EXISTS (SELECT 1 FROM glassenger_chats child WHERE child.parent = c.id)) -- the community itself is no chat
		ORDER BY c.pinned = 0, c.activity DESC`, s.self.Load())
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	list := []Chat{}
	now := time.Now().UnixMilli()
	for rows.Next() {
		var id, news, muted, pinned, lastSender, lastTS, delivered, read int64
		var lastState int
		var kind table.ThreadType
		var c Chat
		var community, communityPicture string
		var personName, personFirst, personPicture, nick, lastKind, lastText, lastName, members, faces string
		if err = rows.Scan(&id, &kind, &c.Name, &c.Picture, &c.Snippet, &c.Activity, &c.Unread, &news, &muted, &pinned, &c.Emoji, &c.ThemeColor, &c.Theme, &community, &communityPicture,
			&personName, &personFirst, &personPicture, &c.Seen, &nick, &lastSender, &lastTS, &lastKind, &lastText, &lastName, &lastState, &delivered, &read, &members, &faces); err != nil {
			return nil, err
		}
		if !isChat(kind) {
			continue
		}
		if s.unseen.Load() {
			c.Seen = 0
		}
		c.ID = fmt.Sprint(id)
		c.Encrypted = kind.IsWhatsApp()
		c.Group = !kind.IsOneToOne()
		c.Name = firstOf(nick, c.Name, personName, members)
		if !c.Group {
			c.Called = firstOf(nick, personFirst)
		}
		// Every community has a "Main chat": without the name of the community it says nothing.
		if community != "" && community != c.Name {
			c.Name = community + " · " + c.Name
			if communityPicture != "" {
				c.Picture, c.Spare = communityPicture, c.Picture
			}
		}
		// Facebook also names a picture for a chat between two people, but that address is often dead. The person's own is the real one.
		if !c.Group && personPicture != "" {
			c.Picture, c.Spare = personPicture, c.Picture
		}
		c.Faces = strings.Fields(faces)
		// Facebook does not know what is said in an encrypted chat. In others its own line may be newer than what is stored.
		if c.Encrypted {
			c.Snippet = "" // what is left from the time before it was encrypted
		}
		if lastTS > 0 && (c.Encrypted || lastTS >= c.Activity) {
			c.Snippet = message{Kind: lastKind, Text: lastText}.line()
			c.Mine = lastSender == s.self.Load() && lastKind != kindInfo
			if c.Mine && lastKind != kindCall && lastKind != kindUnsent && id != s.self.Load() {
				c.Mark = ownMark(lastState, lastTS, delivered, read)
			}
			if c.Group && !c.Mine && lastKind != kindInfo {
				c.Sender = lastName
			}
		}
		// Who has the last word has read the rest, unless Facebook knows of something later that is not here yet.
		c.Unread = c.Unread && (lastSender == 0 || lastSender != s.self.Load() || lastState != stateSending && lacks(kind, news, lastTS))
		c.Muted = muted < 0 || muted > now
		c.Pinned = pinned > 0
		// Where nothing is stored yet, the last sign of life has to do.
		c.Close = close[id] + 0.5*faded(float64(now-c.Activity)/86_400_000)
		list = append(list, c)
	}
	return list, rows.Err()
}

func (s *archive) messages(chat int64, limit int) ([]Message, error) {
	list, err := s.said(chat, limit, "")
	if err != nil {
		return nil, err
	}
	if len(list) == 0 {
		return list, nil
	}
	all, err := s.reactions(chat, list[0].TS)
	if err != nil {
		return nil, err
	}
	named, err := s.named(chat)
	for i := range list {
		list[i].Named = named[list[i].ID]
		if list[i].Kind != kindUnsent { // they went with the words
			list[i].Reactions = all[list[i].ID]
		}
	}
	return list, err
}

// said reads messages of a chat, all of them or those that fit the condition.
func (s *archive) said(chat int64, limit int, only string) ([]Message, error) {
	limit = max(limit, 0) // to SQLite a negative one is none at all
	rows, err := s.db.Query(`
		SELECT * FROM (
			SELECT m.id, m.sender, m.ts, m.kind, m.text, m.url, m.width, m.height, m.state, m.quote, m.about, m.thumb, m.link,
				m.reply_id,
				coalesce(nullif(m.reply_sender, ''), CASE WHEN rm.sender = ?1 THEN 'You' ELSE coalesce(nullif(rn.nick, ''), nullif(rp.first, ''), rp.name, '') END, ''),
				CASE WHEN rm.id IS NULL THEN m.reply_text ELSE coalesce(nullif(rm.text, ''), rm.kind) END, -- it may have been edited since
				coalesce(nullif(rm.url, ''), m.reply_url, ''),
				coalesce(rm.kind, ''),
				CASE WHEN rm.url IS NOT NULL AND rm.url <> '' THEN 1 ELSE 0 END,
				CASE WHEN m.sender = ?1 THEN m.otid ELSE '' END,
				coalesce(nullif(n.nick, ''), nullif(p.first, ''), p.name, ''), coalesce(nullif(n.nick, ''), p.first, ''), coalesce(p.picture, ''),
				m.changed > 0 OR m.edited > 0, m.forwarded > 0, m.big, m.expires, m.poll
			FROM glassenger_messages m
				LEFT JOIN glassenger_people p ON p.id = m.sender
				LEFT JOIN glassenger_members n ON n.chat = m.chat AND n.person = m.sender
				LEFT JOIN glassenger_messages rm ON rm.chat = m.chat AND rm.id = m.reply_id AND m.reply_id <> ''
				LEFT JOIN glassenger_people rp ON rp.id = rm.sender
				LEFT JOIN glassenger_members rn ON rn.chat = m.chat AND rn.person = rm.sender
			WHERE m.chat = ?2 AND (m.expires = 0 OR m.expires > ?4) `+only+` ORDER BY m.ts DESC, m.id DESC LIMIT ?3
		) ORDER BY 3, 1`, s.self.Load(), chat, limit, time.Now().UnixMilli())
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	list, now := []Message{}, time.Now()
	for rows.Next() {
		var m Message
		var sender int64
		var fromParent int
		if err = rows.Scan(&m.ID, &sender, &m.TS, &m.Kind, &m.Text, &m.URL, &m.Width, &m.Height, &m.State, &m.Quote, &m.About, &m.Thumb, &m.Link, &m.ReplyID, &m.ReplySender, &m.ReplyText, &m.ReplyURL, &m.ReplyKind, &fromParent, &m.Tag, &m.Sender, &m.Called, &m.Face,
			&m.Changed, &m.Forwarded, &m.Big, &m.Expires, &m.Poll); err != nil {
			return nil, err
		}
		m.Mine = sender == s.self.Load()
		m.From = fmt.Sprint(sender)
		if strings.HasPrefix(m.URL, detourPath) || expired(m.URL, now) {
			m.URL = secretURL + m.ID // the engine has to fetch it, as it does with encrypted ones
		}
		if strings.HasPrefix(m.Thumb, detourPath) {
			m.Thumb = secretURL + m.ID + thumbMark
		}
		if strings.HasPrefix(m.ReplyURL, detourPath) || expired(m.ReplyURL, now) {
			if fromParent == 1 && m.ReplyID != "" {
				m.ReplyURL = secretURL + m.ReplyID
			} else {
				m.ReplyURL = secretURL + m.ID + replyMark
			}
		}
		if m.Quote != "" && m.About == "" { // stored before there was anything else to answer
			m.About = aboutNote
		}
		list = append(list, m)
	}
	if err = rows.Err(); err != nil {
		return nil, err
	}
	if err = s.addBallots(chat, list); err != nil {
		return nil, err
	}
	return list, s.addDetails(chat, list)
}

func (s *archive) pin(chat int64, on bool) error {
	at := int64(0)
	if on {
		at = time.Now().UnixMilli()
	}
	_, err := s.db.Exec(`UPDATE glassenger_chats SET pinned = ? WHERE id = ?`, at, chat)
	return err
}

// withoutPicture are the people in the chat list whose own picture is not known, and who were not asked for since then.
func (s *archive) withoutPicture(since int64, limit int) (ids []int64, err error) {
	rows, err := s.db.Query(`
		SELECT p.id FROM glassenger_people p JOIN glassenger_chats c ON c.id = p.id
		WHERE p.picture = '' AND p.asked < ? AND c.activity > 0 AND c.folder NOT IN `+hidden+`
		ORDER BY c.activity DESC LIMIT ?`, since, limit)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	for rows.Next() {
		var id int64
		if err = rows.Scan(&id); err != nil {
			return nil, err
		}
		ids = append(ids, id)
	}
	return ids, rows.Err()
}

// facesMissing are the people in a chat, those who spoke last first, whose picture or name is not known.
func (s *archive) facesMissing(chat, since int64, limit int) (ids []int64, err error) {
	rows, err := s.db.Query(speakers+`
		SELECT m.who FROM (
			SELECT person AS who, (SELECT max(ts) FROM glassenger_messages WHERE chat = ?1 AND ts > 0 AND sender = speakers.person) AS ts FROM speakers WHERE person IS NOT NULL
			UNION ALL SELECT person, 0 FROM glassenger_members WHERE chat = ?1
		) m LEFT JOIN glassenger_people p ON p.id = m.who
		WHERE m.who NOT IN (0, ?2) AND (p.id IS NULL OR p.picture = '' AND p.asked < ?3)
		GROUP BY m.who ORDER BY max(m.ts) DESC LIMIT ?4`, chat, s.self.Load(), since, limit)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	for rows.Next() {
		var id int64
		if err = rows.Scan(&id); err != nil {
			return nil, err
		}
		ids = append(ids, id)
	}
	return ids, rows.Err()
}

func (s *archive) chatType(id int64) (kind table.ThreadType, fbKey int64) {
	_ = s.db.QueryRow(`SELECT type, fb_key FROM glassenger_chats WHERE id = ?`, id).Scan(&kind, &fbKey)
	return
}

// isChat leaves out folders, stories and community channels, which are not conversations.
func isChat(kind table.ThreadType) bool {
	switch kind {
	case table.ONE_TO_ONE, table.GROUP_THREAD, table.MARKETPLACE, table.ENCRYPTED_OVER_WA_ONE_TO_ONE,
		table.ENCRYPTED_OVER_WA_GROUP, table.AI_BOT, table.TINCAN_ONE_TO_ONE, table.UNKNOWN_THREAD_TYPE, table.ROOM, table.TINCAN_GROUP_DISAPPEARING,
		table.TINCAN_ONE_TO_ONE_DISAPPEARING, table.LWG, table.COMMUNITY_GROUP, communityChat, table.COMMUNITY_SUB_THREAD, table.COMMUNITY_PRIVATE_HIDDEN_JOINED_THREAD, table.COMMUNITY_BROADCAST_JOINED_THREAD, table.DISCOVERABLE_PUBLIC_CHAT, table.DISCOVERABLE_PUBLIC_BROADCAST_CHAT, table.DISCOVERABLE_PUBLIC_CHAT_V2:
		return true
	}
	return false
}

func firstOf(words ...string) string {
	for _, word := range words {
		if strings.TrimSpace(word) != "" {
			return word
		}
	}
	return ""
}

// tables are all that hold something of the account: Glassenger's own, and those of the encrypted connection with its keys. The one that tells how
// far the latter were brought up to date stays, or they would be made a second time.
func (s *archive) tables() (names []string, err error) {
	rows, err := s.db.Query(`SELECT name FROM sqlite_master WHERE type = 'table' AND (name LIKE 'glassenger\_%' ESCAPE '\' OR name LIKE 'whatsmeow\_%' ESCAPE '\')
		AND name <> 'whatsmeow_version'`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	for rows.Next() {
		var name string
		if err = rows.Scan(&name); err != nil {
			return nil, err
		}
		names = append(names, name)
	}
	return names, rows.Err()
}

// wipe deletes everything of the account.
func (s *archive) wipe() error {
	names, err := s.tables()
	if err != nil {
		return err
	}
	return s.writeForGood(func(tx *sql.Tx) error {
		for _, name := range names {
			if _, err := tx.Exec("DELETE FROM " + name); err != nil {
				return err
			}
		}
		return nil
	})
}

// scrub leaves nothing of what was deleted in the database or beside it. Building it anew drops the room that was freed before what is
// deleted was written over, and the log beside it still holds what was there.
func (s *archive) scrub() error {
	if _, err := s.db.Exec("VACUUM"); err != nil {
		return err
	}
	var busy, frames, moved int
	if err := s.db.QueryRow("PRAGMA wal_checkpoint(TRUNCATE)").Scan(&busy, &frames, &moved); err != nil {
		return err
	} else if busy != 0 {
		return errors.New("the log of the database is in use")
	}
	return nil
}
