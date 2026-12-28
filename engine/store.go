package engine

import (
	"database/sql"
	"fmt"
	"path/filepath"
	"strings"

	_ "github.com/mattn/go-sqlite3"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// archive keeps chats, people and messages. Encrypted messages are delivered only once,
// so this is the only copy that Orbit will ever have of them.
type archive struct {
	db   *sql.DB
	self int64
}

const (
	stateSent    = 0
	stateSending = 1
	stateFailed  = 2
)

const schema = `
CREATE TABLE IF NOT EXISTS orbit_chats (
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
CREATE TABLE IF NOT EXISTS orbit_keys (fb_key INTEGER PRIMARY KEY, chat INTEGER NOT NULL);
CREATE TABLE IF NOT EXISTS orbit_people (
	id INTEGER PRIMARY KEY,
	name TEXT NOT NULL DEFAULT '',
	first TEXT NOT NULL DEFAULT '',
	picture TEXT NOT NULL DEFAULT ''
);
CREATE TABLE IF NOT EXISTS orbit_members (chat INTEGER NOT NULL, person INTEGER NOT NULL, PRIMARY KEY (chat, person));
CREATE TABLE IF NOT EXISTS orbit_messages (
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
CREATE INDEX IF NOT EXISTS orbit_messages_by_time ON orbit_messages (chat, ts);
CREATE INDEX IF NOT EXISTS orbit_messages_by_otid ON orbit_messages (otid) WHERE otid <> '';
CREATE TABLE IF NOT EXISTS orbit_notes (name TEXT PRIMARY KEY, value TEXT NOT NULL);
`

func openStore(dir string) (*archive, error) {
	address := "file:" + filepath.Join(dir, "orbit.db") + "?_foreign_keys=on&_journal_mode=WAL&_busy_timeout=5000&_txlock=immediate"
	db, err := sql.Open("sqlite3", address)
	if err != nil {
		return nil, err
	}
	if _, err = db.Exec(schema); err != nil {
		_ = db.Close()
		return nil, fmt.Errorf("could not prepare the database: %w", err)
	}
	return &archive{db: db}, nil
}

func (s *archive) note(name string) (value string) {
	_ = s.db.QueryRow(`SELECT value FROM orbit_notes WHERE name = ?`, name).Scan(&value)
	return
}

func (s *archive) setNote(name, value string) error {
	_, err := s.db.Exec(`INSERT INTO orbit_notes VALUES (?, ?) ON CONFLICT (name) DO UPDATE SET value = excluded.value`, name, value)
	return err
}

// ---- Writing ----

type message struct {
	Chat   int64
	ID     string
	Sender int64
	TS     int64
	Kind   string
	Text   string
	URL    string
	OTID   string
	State  int
}

// put stores a message. A message that was sent from here comes back from Facebook with an ID of
// its own; the two are recognised by their otid and become one.
func put(tx *sql.Tx, self int64, m message) error {
	if m.OTID != "" && m.Sender == self {
		if _, err := tx.Exec(`DELETE FROM orbit_messages WHERE chat = ? AND otid = ? AND id <> ?`, m.Chat, m.OTID, m.ID); err != nil {
			return err
		}
	}
	_, err := tx.Exec(`
		INSERT INTO orbit_messages (chat, id, sender, ts, kind, text, url, otid, state) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
		ON CONFLICT (chat, id) DO UPDATE SET
			ts = excluded.ts, kind = excluded.kind, text = excluded.text,
			url = CASE WHEN excluded.url = '' THEN url ELSE excluded.url END,
			state = excluded.state`,
		m.Chat, m.ID, m.Sender, m.TS, m.Kind, m.Text, m.URL, m.OTID, m.State)
	if err != nil {
		return err
	}
	_, err = tx.Exec(`
		UPDATE orbit_chats SET
			snippet = CASE WHEN ?1 >= activity THEN ?2 ELSE snippet END,
			activity = max(activity, ?1),
			read_to = CASE WHEN ?3 THEN max(read_to, ?1) ELSE read_to END
		WHERE id = ?4`, m.TS, m.line(), m.Sender == self, m.Chat)
	return err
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
		INSERT INTO orbit_chats (id, type, folder) VALUES (?, ?, 'inbox')
		ON CONFLICT (id) DO UPDATE SET type = CASE WHEN type = 0 THEN excluded.type ELSE type END`, id, int64(kind))
	return err
}

func (s *archive) write(do func(tx *sql.Tx) error) error {
	tx, err := s.db.Begin()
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
	return s.write(func(tx *sql.Tx) error {
		if err := ensureChat(tx, m.Chat, kind); err != nil {
			return err
		}
		return put(tx, s.self, m)
	})
}

// settle ends the sending of a message, with the ID that Facebook gave it if there is one.
func (s *archive) settle(chat int64, id, newID string, ts int64, state int) error {
	return s.write(func(tx *sql.Tx) error {
		if newID != "" && newID != id {
			var known int
			if err := tx.QueryRow(`SELECT count(*) FROM orbit_messages WHERE chat = ? AND id = ?`, chat, newID).Scan(&known); err != nil {
				return err
			}
			if known > 0 { // it has already come back over the live connection
				_, err := tx.Exec(`DELETE FROM orbit_messages WHERE chat = ? AND id = ?`, chat, id)
				return err
			}
		} else {
			newID = id
		}
		_, err := tx.Exec(`UPDATE orbit_messages SET id = ?, state = ?, ts = CASE WHEN ? > 0 THEN ? ELSE ts END WHERE chat = ? AND id = ?`,
			newID, state, ts, ts, chat, id)
		return err
	})
}

func (s *archive) markRead(chat, upTo int64) error {
	_, err := s.db.Exec(`UPDATE orbit_chats SET read_to = max(read_to, ?) WHERE id = ?`, upTo, chat)
	return err
}

// interrupted marks what was still on its way when the app was closed. It may or may not have arrived,
// so it is never sent again by itself.
func (s *archive) interrupted() error {
	_, err := s.db.Exec(`UPDATE orbit_messages SET state = ? WHERE state = ?`, stateFailed, stateSending)
	return err
}

// ---- Reading ----

type Chat struct {
	ID        string `json:"id"`
	Name      string `json:"name"`
	Picture   string `json:"picture"`
	Snippet   string `json:"snippet"`
	Activity  int64  `json:"activity"`
	Unread    bool   `json:"unread"`
	Encrypted bool   `json:"encrypted"`
	Group     bool   `json:"group"`
}

type Message struct {
	ID     string `json:"id"`
	Sender string `json:"sender"`
	Mine   bool   `json:"mine"`
	TS     int64  `json:"ts"`
	Kind   string `json:"kind"`
	Text   string `json:"text"`
	URL    string `json:"url"`
	State  int    `json:"state"`
}

// hidden folders hold message requests, spam, archived chats and old chats that were replaced by an encrypted one.
const hidden = `('other', 'spam', 'pending', 'montage', 'hidden', 'legacy', 'disabled', 'blocked', 'community', 'restricted', 'archived', 'e2ee_cutover', 'e2ee_cutover_archived', 'e2ee_cutover_pending', 'e2ee_cutover_other', 'salsa_restricted', 'messenger_marketing_message')`

func (s *archive) chats() ([]Chat, error) {
	rows, err := s.db.Query(`
		SELECT c.id, c.type, c.name, c.picture, c.snippet, c.activity, c.read_to,
			coalesce(p.name, ''), coalesce(p.picture, ''),
			coalesce((SELECT sender FROM orbit_messages WHERE chat = c.id ORDER BY ts DESC LIMIT 1), 0),
			coalesce((SELECT group_concat(first, ', ') FROM (
				SELECT CASE WHEN q.first = '' THEN q.name ELSE q.first END AS first
				FROM orbit_members m JOIN orbit_people q ON q.id = m.person
				WHERE m.chat = c.id AND m.person <> ? AND q.name <> '' ORDER BY q.name LIMIT 4)), '')
		FROM orbit_chats c LEFT JOIN orbit_people p ON p.id = c.id
		WHERE c.folder NOT IN `+hidden+` AND c.activity > 0
		ORDER BY c.activity DESC`, s.self)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	list := []Chat{}
	for rows.Next() {
		var id, readTo, lastSender int64
		var kind table.ThreadType
		var c Chat
		var personName, personPicture, members string
		if err = rows.Scan(&id, &kind, &c.Name, &c.Picture, &c.Snippet, &c.Activity, &readTo,
			&personName, &personPicture, &lastSender, &members); err != nil {
			return nil, err
		}
		if !isChat(kind) {
			continue
		}
		c.ID = fmt.Sprint(id)
		c.Encrypted = kind.IsWhatsApp()
		c.Group = !kind.IsOneToOne()
		c.Name = firstOf(c.Name, personName, members)
		c.Picture = firstOf(c.Picture, personPicture)
		c.Unread = c.Activity > readTo && (lastSender == 0 || lastSender != s.self)
		list = append(list, c)
	}
	return list, rows.Err()
}

func (s *archive) messages(chat int64, limit int) ([]Message, error) {
	rows, err := s.db.Query(`
		SELECT * FROM (
			SELECT m.id, m.sender, m.ts, m.kind, m.text, m.url, m.state,
				coalesce(CASE WHEN p.first = '' THEN p.name ELSE p.first END, '')
			FROM orbit_messages m LEFT JOIN orbit_people p ON p.id = m.sender
			WHERE m.chat = ? ORDER BY m.ts DESC, m.id DESC LIMIT ?
		) ORDER BY 3, 1`, chat, limit)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	list := []Message{}
	for rows.Next() {
		var m Message
		var sender int64
		if err = rows.Scan(&m.ID, &sender, &m.TS, &m.Kind, &m.Text, &m.URL, &m.State, &m.Sender); err != nil {
			return nil, err
		}
		m.Mine = sender == s.self
		list = append(list, m)
	}
	return list, rows.Err()
}

func (s *archive) chatType(id int64) (kind table.ThreadType, fbKey int64) {
	_ = s.db.QueryRow(`SELECT type, fb_key FROM orbit_chats WHERE id = ?`, id).Scan(&kind, &fbKey)
	return
}

// isChat leaves out folders, stories and community channels, which are not conversations.
func isChat(kind table.ThreadType) bool {
	switch kind {
	case table.ONE_TO_ONE, table.GROUP_THREAD, table.MARKETPLACE, table.ENCRYPTED_OVER_WA_ONE_TO_ONE,
		table.ENCRYPTED_OVER_WA_GROUP, table.AI_BOT, table.TINCAN_ONE_TO_ONE, table.UNKNOWN_THREAD_TYPE:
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
