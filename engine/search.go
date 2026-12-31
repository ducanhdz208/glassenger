package engine

import (
	"context"
	"database/sql"
	"strconv"
	"strings"
	"time"
	"unicode"
	"unicode/utf8"

	sqlite "github.com/mattn/go-sqlite3"
	"golang.org/x/text/unicode/norm"
)

// Searching what was said, as far as it is on this phone. Accents don't count: "duc" finds "Đức".
//
// glassenger_words holds the words of every message once more, as plainWords has them, in the order of time. A search reads that from the latest
// on and stops when it has enough, without folding or sorting anything. The database keeps it right itself, whoever changes a message. SQLite's
// own index for words was measured against it: larger, slower for common words, which have to be sorted afterwards, and no help for short ones.

// driver is SQLite with glassenger_fold, by which the database folds words.
const driver = "sqlite3_glassenger"

func init() {
	sql.Register(driver, &sqlite.SQLiteDriver{ConnectHook: func(c *sqlite.SQLiteConn) error { return c.RegisterFunc("glassenger_fold", plainWords, true) }})
}

// found is what of a message may be searched: nothing of what was taken back, could not be read, or may be looked at one time.
func found(of string) string {
	return of + `.once = 0 AND ` + of + `.kind NOT IN ('` + kindUnsent + `', '` + kindInfo + `', '` + kindOnce + `', '` + kindLocked + `')`
}

var searchSchema = `
CREATE TABLE IF NOT EXISTS glassenger_words (ts INTEGER NOT NULL, chat INTEGER NOT NULL, id TEXT NOT NULL, words TEXT NOT NULL, PRIMARY KEY (ts, chat, id)) WITHOUT ROWID;
CREATE INDEX IF NOT EXISTS glassenger_words_by_id ON glassenger_words (chat, id);
CREATE TRIGGER IF NOT EXISTS glassenger_words_new AFTER INSERT ON glassenger_messages BEGIN
	DELETE FROM glassenger_words WHERE chat = NEW.chat AND id = NEW.id;
	INSERT INTO glassenger_words SELECT NEW.ts, NEW.chat, NEW.id, glassenger_fold(NEW.text) WHERE NEW.text <> '' AND ` + found("NEW") + `;
END;
CREATE TRIGGER IF NOT EXISTS glassenger_words_changed AFTER UPDATE ON glassenger_messages
	WHEN NEW.text IS NOT OLD.text OR NEW.ts IS NOT OLD.ts OR NEW.id IS NOT OLD.id OR NEW.chat IS NOT OLD.chat OR NEW.kind IS NOT OLD.kind OR NEW.once IS NOT OLD.once BEGIN
	DELETE FROM glassenger_words WHERE chat = OLD.chat AND id = OLD.id;
	INSERT OR REPLACE INTO glassenger_words SELECT NEW.ts, NEW.chat, NEW.id, glassenger_fold(NEW.text) WHERE NEW.text <> '' AND ` + found("NEW") + `;
END;
CREATE TRIGGER IF NOT EXISTS glassenger_words_gone AFTER DELETE ON glassenger_messages BEGIN
	DELETE FROM glassenger_words WHERE chat = OLD.chat AND id = OLD.id;
END;`

// ---- What was there before the index ----

const (
	indexNote = "words indexed" // "all", or up to which row of the messages it has come
	indexStep = 500
)

// indexOld puts the messages of an earlier version into glassenger_words, a few at a time, so that neither the start nor news have to wait.
func (e *Engine) indexOld(ctx context.Context, between time.Duration) {
	for {
		e.writing.Lock()
		done, err := e.store.indexSome()
		e.writing.Unlock()
		if err != nil {
			e.log.Err(err).Msg("Could not prepare the search")
			return
		} else if done {
			e.indexed.Store(true)
			return
		}
		select {
		case <-ctx.Done():
			return
		case <-time.After(between):
		}
	}
}

func (s *archive) indexSome() (done bool, err error) {
	err = s.write(func(tx *sql.Tx) error {
		var reached string
		if err := tx.QueryRow(`SELECT value FROM glassenger_notes WHERE name = ?`, indexNote).Scan(&reached); err != nil && err != sql.ErrNoRows {
			return err
		}
		if reached == "all" {
			done = true
			return nil
		}
		from := number(reached)
		var to sql.NullInt64
		if err := tx.QueryRow(`SELECT max(rowid) FROM (SELECT rowid FROM glassenger_messages WHERE rowid > ? ORDER BY rowid LIMIT ?)`, from, indexStep).Scan(&to); err != nil {
			return err
		}
		reached = "all"
		if to.Valid {
			reached = strconv.FormatInt(to.Int64, 10)
			if _, err := tx.Exec(`INSERT OR IGNORE INTO glassenger_words SELECT ts, chat, id, glassenger_fold(text) FROM glassenger_messages m WHERE rowid > ? AND rowid <= ? AND text <> '' AND `+found("m"),
				from, to.Int64); err != nil {
				return err
			}
		}
		done = !to.Valid
		if done && from == 0 {
			return nil // nothing was there, and nothing has to be written down: whoever has logged out left nothing behind
		}
		_, err := tx.Exec(`INSERT INTO glassenger_notes VALUES (?, ?) ON CONFLICT (name) DO UPDATE SET value = excluded.value`, indexNote, reached)
		return err
	})
	return done, err
}

// ---- Searching ----

// Hit is a message in which the words were found.
type Hit struct {
	Chat   string `json:"chat"`
	ID     string `json:"id"`
	TS     int64  `json:"ts"`
	Sender string `json:"sender"`
	Mine   bool   `json:"mine"`
	Text   string `json:"text"` // or what kind of message it is, where it has no words
}

// sieve is what a search leaves out. Empty means nothing.
type sieve struct {
	from         int64
	kind         string
	since, until int64
}

// Search tells as JSON in which messages all the words stand, the latest first: in one chat, or in all that are shown when chat is empty.
func (e *Engine) Search(words, chat string, limit int) (string, error) {
	return e.SearchWith(words, chat, "", "", 0, 0, limit)
}

// SearchWith is Search without what was said by others than from, is of another kind, or is from before since or after until. With any of
// these and no words, all that fits is told.
func (e *Engine) SearchWith(words, chat, from, kind string, since, until int64, limit int) (string, error) {
	list, err := e.store.search(words, number(chat), sieve{number(from), kind, since, until}, limit, e.indexed.Load())
	return toJSON(list), err
}

func (s *archive) search(words string, chat int64, without sieve, limit int, indexed bool) ([]Hit, error) {
	list := []Hit{}
	wanted := strings.Fields(plainWords(words))
	if len(wanted) == 0 && without == (sieve{}) || limit <= 0 {
		return list, nil
	}
	from, at, order, where, args := `glassenger_messages m`, `m`, `m.ts DESC, m.id DESC`, []string{found("m"), `(m.expires = 0 OR m.expires > ?)`}, []any{time.Now().UnixMilli()}
	add := func(condition string, values ...any) { where, args = append(where, condition), append(args, values...) }
	switch {
	case len(wanted) > 0 && indexed:
		from = `glassenger_words w CROSS JOIN glassenger_messages m ON m.chat = w.chat AND m.id = w.id`
		at, order = `w`, `w.ts DESC, w.chat DESC, w.id DESC`
		for _, word := range wanted {
			add(`instr(w.words, ?) > 0`, word)
		}
	case len(wanted) > 0: // until the index is whole
		add(`m.text <> ''`)
		for _, word := range wanted {
			add(`instr(glassenger_fold(m.text), ?) > 0`, word)
		}
	}
	if chat != 0 {
		add(at+`.chat = ?`, chat)
	} else {
		add(`c.activity > 0 AND (` + listed + ` OR ` + putAway + `)`)
	}
	if without.from != 0 {
		add(`m.sender = ?`, without.from)
	}
	if without.kind == kindPhoto {
		add(`m.kind IN (?, ?)`, kindPhoto, kindAlbum)
	} else if without.kind != "" {
		add(`m.kind = ?`, without.kind)
	}
	if without.since > 0 {
		add(at+`.ts >= ?`, without.since)
	}
	if without.until > 0 {
		add(at+`.ts <= ?`, without.until)
	}
	rows, err := s.db.Query(`SELECT m.chat, m.id, m.ts, m.sender, coalesce(nullif(m.text, ''), m.kind) FROM `+from+` CROSS JOIN glassenger_chats c ON c.id = m.chat
		WHERE `+strings.Join(where, " AND ")+` ORDER BY `+order+` LIMIT ?`, append(args, limit)...)
	if err != nil {
		return nil, err
	}
	var senders []int64
	for rows.Next() {
		var in, sender int64
		var h Hit
		if err = rows.Scan(&in, &h.ID, &h.TS, &sender, &h.Text); err != nil {
			break
		}
		h.Chat, h.Mine = strconv.FormatInt(in, 10), sender == s.self.Load()
		list, senders = append(list, h), append(senders, sender)
	}
	if err == nil {
		err = rows.Err()
	}
	_ = rows.Close()
	for i := range list {
		_ = s.db.QueryRow(`SELECT coalesce(nullif(n.nick, ''), nullif(p.first, ''), p.name, '') FROM glassenger_people p LEFT JOIN glassenger_members n ON n.chat = ? AND n.person = p.id WHERE p.id = ?`,
			number(list[i].Chat), senders[i]).Scan(&list[i].Sender)
	}
	return list, err
}

// plainWords is a text in small letters and without accents.
func plainWords(text string) string {
	simple := true
	for i := 0; i < len(text) && simple; i++ {
		simple = text[i] < utf8.RuneSelf
	}
	text = strings.ToLower(text)
	if simple {
		return text
	}
	return strings.Map(func(r rune) rune {
		switch {
		case r == 'đ':
			return 'd'
		case unicode.Is(unicode.Mn, r):
			return -1
		}
		return r
	}, norm.NFD.String(text))
}

// Depth tells how many messages of a chat have to be read, from the latest on, to reach this one. Zero when it is not there.
func (e *Engine) Depth(chat, id string) int {
	var depth int
	_ = e.store.db.QueryRow(`SELECT count(*) FROM glassenger_messages m JOIN glassenger_messages o ON o.chat = m.chat AND o.id = ?2
		WHERE m.chat = ?1 AND (m.ts > o.ts OR m.ts = o.ts AND m.id >= o.id) AND (m.expires = 0 OR m.expires > ?3) AND (o.expires = 0 OR o.expires > ?3)`,
		number(chat), id, time.Now().UnixMilli()).Scan(&depth)
	return depth
}
