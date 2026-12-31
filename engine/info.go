package engine

import (
	"fmt"
	"slices"
)

type Member struct {
	ID      string `json:"id"`
	Name    string `json:"name"`
	Nick    string `json:"nick"`
	Picture string `json:"picture"`
	Me      bool   `json:"me"`
	Admin   bool   `json:"admin"`
}

// Info tells as JSON who is in a chat and which pictures were sent there, the latest first.
func (e *Engine) Info(chat string) (string, error) {
	id := number(chat)
	go e.guard("faces", func() { e.lookIntoGroup(id); e.fetchFaces(id) })
	info := struct {
		Name    string    `json:"name"` // of the person, when the chat goes by a nickname
		Members []Member  `json:"members"`
		Photos  []Message `json:"photos"`
		Invite  string    `json:"invite,omitempty"` // the link by which others can join
	}{Members: []Member{}}
	_ = e.store.db.QueryRow(`SELECT invite FROM orbit_chats WHERE id = ?`, id).Scan(&info.Invite)
	_ = e.store.db.QueryRow(`SELECT name FROM orbit_people WHERE id = ?`, id).Scan(&info.Name)
	rows, err := e.store.db.Query(`
		SELECT m.person, coalesce(p.name, ''), m.nick, coalesce(p.picture, ''), m.admin > 0 FROM orbit_members m LEFT JOIN orbit_people p ON p.id = m.person
		WHERE m.chat = ? ORDER BY m.person = ? DESC, coalesce(nullif(m.nick, ''), p.name) COLLATE NOCASE`, id, e.store.self.Load())
	if err != nil {
		return "", err
	}
	defer rows.Close()
	for rows.Next() {
		var m Member
		var person int64
		if err = rows.Scan(&person, &m.Name, &m.Nick, &m.Picture, &m.Admin); err != nil {
			return "", err
		}
		m.ID, m.Me = fmt.Sprint(person), person == e.store.self.Load()
		info.Members = append(info.Members, m)
	}
	// In a chat of two both are there, so that either can be given a nickname.
	if kind, _ := e.store.chatType(id); kind.IsOneToOne() {
		for _, person := range []int64{e.store.self.Load(), id} {
			if person == 0 || slices.ContainsFunc(info.Members, func(m Member) bool { return m.ID == fmt.Sprint(person) }) {
				continue
			}
			m := Member{ID: fmt.Sprint(person), Me: person == e.store.self.Load()}
			_ = e.store.db.QueryRow(`SELECT name, picture FROM orbit_people WHERE id = ?`, person).Scan(&m.Name, &m.Picture)
			info.Members = append(info.Members, m)
		}
	}
	if info.Photos, err = e.store.said(id, 90, "AND m.kind = '"+kindPhoto+"' AND m.url <> ''"); err != nil {
		return "", err
	}
	for i, j := 0, len(info.Photos)-1; i < j; i, j = i+1, j-1 {
		info.Photos[i], info.Photos[j] = info.Photos[j], info.Photos[i]
	}
	return toJSON(info), rows.Err()
}

// Mute turns the notifications and calls of a chat off or on again, in Messenger as well.
func (e *Engine) Mute(chat string, on bool) error {
	if on {
		return e.MuteUntil(chat, -1)
	}
	return e.MuteUntil(chat, 0)
}
