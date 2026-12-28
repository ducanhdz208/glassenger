package engine

import (
	"context"
	"errors"
	"fmt"
	"time"

	"github.com/google/uuid"

	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
)

type Member struct {
	ID      string `json:"id"`
	Name    string `json:"name"`
	Nick    string `json:"nick"`
	Picture string `json:"picture"`
	Me      bool   `json:"me"`
}

// Info tells as JSON who is in a chat and which pictures were sent there, the latest first.
func (e *Engine) Info(chat string) (string, error) {
	id := number(chat)
	go e.guard("faces", func() { e.fetchFaces(id) })
	info := struct {
		Name    string    `json:"name"` // of the person, when the chat goes by a nickname
		Members []Member  `json:"members"`
		Photos  []Message `json:"photos"`
	}{Members: []Member{}}
	_ = e.store.db.QueryRow(`SELECT name FROM orbit_people WHERE id = ?`, id).Scan(&info.Name)
	rows, err := e.store.db.Query(`
		SELECT m.person, coalesce(p.name, ''), m.nick, coalesce(p.picture, '') FROM orbit_members m LEFT JOIN orbit_people p ON p.id = m.person
		WHERE m.chat = ? ORDER BY m.person = ? DESC, coalesce(nullif(m.nick, ''), p.name) COLLATE NOCASE`, id, e.store.self)
	if err != nil {
		return "", err
	}
	defer rows.Close()
	for rows.Next() {
		var m Member
		var person int64
		if err = rows.Scan(&person, &m.Name, &m.Nick, &m.Picture); err != nil {
			return "", err
		}
		m.ID, m.Me = fmt.Sprint(person), person == e.store.self
		info.Members = append(info.Members, m)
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
	id := number(chat)
	client, _ := e.clients()
	if client == nil {
		return errors.New("Not connected")
	}
	kind, fbKey := e.store.chatType(id)
	key, group, until := id, int64(1), int64(0)
	if kind.IsWhatsApp() {
		if key, group = fbKey, 95; key == 0 {
			return errors.New("Messenger has not told enough about this chat yet")
		}
	}
	if on {
		until = -1
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	answer, err := client.ExecuteTasks(ctx,
		&socket.MuteThreadTask{ThreadKey: key, MuteExpireTimeMS: until, SyncGroup: group},
		&socket.MuteCallsFromThreadTask{ThreadKey: key, MuteCallsExpireTimeMS: until, RequestID: uuid.NewString(), SyncGroup: group})
	if err != nil {
		return errors.New(plain(err))
	} else if len(answer.LSIssueNewError) > 0 {
		return errors.New("Messenger refused")
	}
	if _, err = e.store.db.Exec(`UPDATE orbit_chats SET muted = ? WHERE id = ?`, until, id); err != nil {
		return err
	}
	e.listener.Changed("chats", "")
	return nil
}
