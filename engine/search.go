package engine

import (
	"strconv"
	"strings"
	"unicode"
	"unicode/utf8"

	"golang.org/x/text/unicode/norm"
)

// Searching what was said, as far as it is on this phone. Accents don't count: "duc" finds "Đức".

// Hit is a message in which the words were found.
type Hit struct {
	Chat   string `json:"chat"`
	ID     string `json:"id"`
	TS     int64  `json:"ts"`
	Sender string `json:"sender"`
	Mine   bool   `json:"mine"`
	Text   string `json:"text"`
}

// Search tells as JSON in which messages all the words stand, the latest first: in one chat, or in all that are shown when chat is empty.
func (e *Engine) Search(words, chat string, limit int) (string, error) {
	list, err := e.store.search(words, number(chat), limit)
	return toJSON(list), err
}

func (s *archive) search(words string, chat int64, limit int) ([]Hit, error) {
	list := []Hit{}
	wanted := strings.Fields(plainWords(words))
	if len(wanted) == 0 {
		return list, nil
	}
	rows, err := s.db.Query(`
		SELECT m.chat, m.id, m.ts, m.sender, m.text FROM orbit_messages m JOIN orbit_chats c ON c.id = m.chat
		WHERE m.text <> '' AND m.kind NOT IN (?1, ?2) AND (?3 <> 0 AND m.chat = ?3 OR ?3 = 0 AND c.activity > 0 AND (`+listed+` OR `+putAway+`))
		ORDER BY m.ts DESC, m.id DESC`, kindUnsent, kindInfo, chat)
	if err != nil {
		return nil, err
	}
	var senders []int64
	for rows.Next() && len(list) < limit {
		var in, sender int64
		var h Hit
		if err = rows.Scan(&in, &h.ID, &h.TS, &sender, &h.Text); err != nil {
			break
		}
		if !has(plainWords(h.Text), wanted) {
			continue
		}
		h.Chat, h.Mine = strconv.FormatInt(in, 10), sender == s.self.Load()
		list, senders = append(list, h), append(senders, sender)
	}
	if err == nil {
		err = rows.Err()
	}
	_ = rows.Close()
	for i := range list {
		_ = s.db.QueryRow(`SELECT coalesce(nullif(n.nick, ''), nullif(p.first, ''), p.name, '') FROM orbit_people p LEFT JOIN orbit_members n ON n.chat = ? AND n.person = p.id WHERE p.id = ?`,
			number(list[i].Chat), senders[i]).Scan(&list[i].Sender)
	}
	return list, err
}

func has(text string, wanted []string) bool {
	for _, word := range wanted {
		if !strings.Contains(text, word) {
			return false
		}
	}
	return true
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
	_ = e.store.db.QueryRow(`SELECT count(*) FROM orbit_messages m JOIN orbit_messages o ON o.chat = m.chat AND o.id = ?2
		WHERE m.chat = ?1 AND (m.ts > o.ts OR m.ts = o.ts AND m.id >= o.id)`, number(chat), id).Scan(&depth)
	return depth
}
