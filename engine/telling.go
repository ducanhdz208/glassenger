package engine

import (
	"database/sql"
	"strconv"
	"strings"
	"time"

	waTypes "go.mau.fi/whatsmeow/types"

	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// What notifications need to know beyond the messages: who has reacted to one's own, and where one was mentioned by name.

// Reacted is what somebody else thinks of an own message.
type Reacted struct {
	Chat    string `json:"chat"`
	ID      string `json:"id"` // of the message
	From    string `json:"from"`
	Name    string `json:"name"`
	Picture string `json:"picture"`
	Emoji   string `json:"emoji"`
	Text    string `json:"text"` // the message, or what kind it is
	TS      int64  `json:"ts"`
}

const mostReacted = 30

// Reacted tells as JSON who has put something on an own message since then, the latest last.
func (e *Engine) Reacted(since int64) (string, error) {
	rows, err := e.store.db.Query(`
		SELECT * FROM (
			SELECT r.chat, r.id, r.person, coalesce(nullif(n.nick, ''), nullif(p.first, ''), p.name, ''), coalesce(p.picture, ''), r.emoji, coalesce(nullif(m.text, ''), m.kind), r.ts
			FROM glassenger_reactions r JOIN glassenger_messages m ON m.chat = r.chat AND m.id = r.id
				LEFT JOIN glassenger_people p ON p.id = r.person LEFT JOIN glassenger_members n ON n.chat = r.chat AND n.person = r.person
			WHERE r.ts > ?1 AND r.emoji <> '' AND m.sender = ?2 AND r.person <> ?2 AND m.kind <> ?3 ORDER BY r.ts DESC, r.person LIMIT ?4
		) ORDER BY ts, person`, since, e.store.self.Load(), kindUnsent, mostReacted)
	if err != nil {
		return "", err
	}
	defer rows.Close()
	list := []Reacted{}
	for rows.Next() {
		var r Reacted
		var chat, person int64
		if err = rows.Scan(&chat, &r.ID, &person, &r.Name, &r.Picture, &r.Emoji, &r.Text, &r.TS); err != nil {
			return "", err
		}
		r.Chat, r.From = strconv.FormatInt(chat, 10), strconv.FormatInt(person, 10)
		list = append(list, r)
	}
	return toJSON(list), rows.Err()
}

// MuteFor silences a chat for some minutes, in Messenger as well. 0 lets it sound again, and less than that is for ever.
func (e *Engine) MuteFor(chat string, minutes int) error {
	until := int64(minutes)
	if minutes > 0 {
		until = time.Now().Add(time.Duration(minutes) * time.Minute).UnixMilli()
	} else if minutes < 0 {
		until = -1
	}
	return e.MuteUntil(chat, until)
}

// ---- Mentions ----

// A mention of everybody is none of the person themself.
func mentions(self int64, ids, types string) bool {
	kinds := strings.Split(types, ",")
	for i, id := range strings.Split(ids, ",") {
		if self != 0 && number(id) == self && i < len(kinds) && kinds[i] == string(socket.MentionTypePerson) {
			return true
		}
	}
	return false
}

func mentionsIn(self int64, jids []string) bool {
	for _, raw := range jids {
		if jid, err := waTypes.ParseJID(raw); err == nil && self != 0 && number(jid.User) == self {
			return true
		}
	}
	return false
}

const keepNamed = `INSERT OR IGNORE INTO glassenger_named (chat, id) VALUES (?, ?)`

func (a *applier) named(chat int64, m *table.WrappedMessage) {
	if mentions(a.self, m.MentionIds, m.MentionTypes) {
		a.run(keepNamed, chat, m.MessageId)
	}
}

// quietMentions takes over where the person does not even want to hear that they were mentioned. Messenger has a switch of its own for that.
func (a *applier) quietMentions(news *table.LSTable) {
	for _, t := range news.LSUpdateOrInsertThread {
		a.run(`UPDATE glassenger_chats SET muted_mentions = ? WHERE id = ?`, t.MuteMentionExpireTimeMs, a.chat(t.ThreadKey))
	}
}

// named are the messages of a chat that mention the person by name. None, where they do not want to hear of it.
func (s *archive) named(chat int64) (map[string]bool, error) {
	var muted, here int64
	if err := s.db.QueryRow(`SELECT muted_mentions, names_muted FROM glassenger_chats WHERE id = ?`, chat).Scan(&muted, &here); err != nil && err != sql.ErrNoRows {
		return nil, err
	} else if namesMuted(muted, here, time.Now().UnixMilli()) {
		return nil, nil
	}
	rows, err := s.db.Query(`SELECT id FROM glassenger_named WHERE chat = ?`, chat)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	all := make(map[string]bool)
	for rows.Next() {
		var id string
		if err = rows.Scan(&id); err != nil {
			return nil, err
		}
		all[id] = true
	}
	return all, rows.Err()
}
