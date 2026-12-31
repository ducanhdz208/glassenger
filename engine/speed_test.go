package engine

import (
	"fmt"
	"regexp"
	"strings"
	"testing"
	"time"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// How long the app waits for what it asks most often, on a phone that has been used for years: 200 chats, 60 000 messages, half of them in
// one chat. Run with: go test -run xxx -bench Speed .
func BenchmarkSpeed(b *testing.B) {
	e, err := Open(b.TempDir(), &quiet{})
	if err != nil {
		b.Fatal(err)
	}
	defer e.store.shut()
	e.store.self.Store(me)
	now := time.Now().UnixMilli()
	for _, query := range []string{
		`WITH RECURSIVE n(i) AS (SELECT 0 UNION ALL SELECT i + 1 FROM n WHERE i < 199) INSERT INTO glassenger_people (id, name, first, picture) SELECT 1000 + i, 'Somebody ' || i, 'S' || i, 'https://x/' || i FROM n`,
		`WITH RECURSIVE n(i) AS (SELECT 0 UNION ALL SELECT i + 1 FROM n WHERE i < 199) INSERT INTO glassenger_chats (id, type, name, folder, activity, read_to, news) SELECT 1000 + i, CASE WHEN i % 3 = 0 THEN 2 ELSE 15 END, '', 'inbox', ?1 - i * 60000, ?1, 0 FROM n`,
		`INSERT INTO glassenger_members (chat, person) SELECT c.id, p.id FROM glassenger_chats c JOIN glassenger_people p ON p.id - c.id BETWEEN 0 AND 40 WHERE c.type = 2`,
		`WITH RECURSIVE n(i) AS (SELECT 0 UNION ALL SELECT i + 1 FROM n WHERE i < 59999) INSERT INTO glassenger_messages (chat, id, sender, ts, kind, text)
			SELECT CASE WHEN i % 2 = 0 THEN 1000 ELSE 1001 + i % 199 END, 'mid.' || i, CASE WHEN i % 3 = 0 THEN 100 ELSE 1000 + i % 40 END, ?1 - i * 300000, 'Text', 'some words that somebody said ' || i FROM n`,
		`INSERT INTO glassenger_reactions SELECT chat, id, 1000 + ts % 7, '❤️', ts FROM glassenger_messages WHERE rowid % 5 = 0`,
		`INSERT INTO glassenger_reads SELECT chat, person, ?1 FROM glassenger_members`,
	} {
		if _, err := e.store.db.Exec(query, now); err != nil {
			b.Fatal(err, query)
		}
	}
	for _, one := range []struct {
		name string
		do   func(i int) error
	}{
		{"the list", func(int) error { _, err := e.Chats(); return err }},
		{"the list and closeness", func(int) error { e.store.close = closeness{}; _, err := e.Chats(); return err }},
		{"the end of a long chat", func(int) error { _, err := e.Messages("1000", 60); return err }},
		{"a thousand of a long chat", func(int) error { _, err := e.Messages("1000", 1000); return err }},
		{"the end of a short chat", func(int) error { _, err := e.Messages("1007", 60); return err }},
		{"who has read", func(int) error { _, err := e.Readers("1000"); return err }},
		{"opening", func(int) error { e.Seen("1000"); return nil }},
		{"reactions since", func(int) error { _, err := e.Reacted(now - 1000); return err }},
		{"searching", func(int) error { _, err := e.Search("nowhere to be found", "", 50); return err }},
		{"a message that comes", func(i int) error {
			e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{{ThreadKey: 1000, MessageId: fmt.Sprint("mid.new", i, time.Now().UnixNano()), SenderId: 1000, TimestampMs: now + int64(i), Text: "hi"}}})
			return nil
		}},
	} {
		b.Run(one.name, func(b *testing.B) {
			for i := 0; b.Loop(); i++ {
				if err := one.do(i); err != nil {
					b.Fatal(err)
				}
			}
		})
	}
}

// An index with a condition is only used where the same condition stands in the query. Without it each look at the list read every message.
func TestWhatIsAskedOftenHasAnIndex(t *testing.T) {
	e := open(t)
	for _, query := range []string{
		strings.ReplaceAll(speakers, "?1", "1") + ` SELECT person FROM speakers`,
		`SELECT EXISTS (SELECT 1 FROM glassenger_messages WHERE expires > 0 AND expires <= 5)`,
		`SELECT max(ts) FROM glassenger_messages WHERE chat = 1 AND state <> 0`,
		`SELECT max(ts) FROM glassenger_messages WHERE chat = 1 AND ts > 0 AND sender = 5 AND state = 0`,
		`UPDATE glassenger_messages SET state = 2 WHERE state <> 0 AND state = 1`,
		`DELETE FROM glassenger_messages WHERE chat = 1 AND otid = '5' AND otid <> '' AND id <> '7'`,
	} {
		rows, err := e.store.db.Query("EXPLAIN QUERY PLAN " + query)
		if err != nil {
			t.Fatal(err)
		}
		for rows.Next() {
			var a, b, c int
			var how string
			_ = rows.Scan(&a, &b, &c, &how)
			if strings.Contains(how, "glassenger_messages") && !regexp.MustCompile(`INDEX glassenger_messages_(by_sender|to_go|waiting|by_otid)`).MatchString(how) {
				t.Error(query, how)
			}
		}
		_ = rows.Close()
	}
}
