package engine

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"strconv"
	"strings"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	waTypes "go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/methods"
	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// Everybody has at most one reaction to a message. An empty one takes it back.

type Reaction struct {
	Emoji string `json:"emoji"`
	Count int    `json:"count"`
	Mine  bool   `json:"mine"`
	Who   string `json:"who"` // the names of the others
}

// normalizeEmoji ensures bare text-default hearts from Messenger render in color and group together.
func normalizeEmoji(emoji string) string {
	switch emoji {
	case "\u2764", "\u2665":
		return "\u2764\uFE0F"
	default:
		return emoji
	}
}

func react(tx *sql.Tx, chat int64, id string, person int64, emoji string, at int64) error {
	emoji = normalizeEmoji(emoji)
	if emoji == "" && at == 0 {
		_, err := tx.Exec(`DELETE FROM orbit_reactions WHERE chat = ? AND id = ? AND person = ?`, chat, id, person)
		return err
	}
	// One that was taken back stays as an empty one, or the backup, which may still have it, would bring it back.
	_, err := tx.Exec(`
		INSERT INTO orbit_reactions VALUES (?, ?, ?, ?, ?)
		ON CONFLICT (chat, id, person) DO UPDATE SET emoji = excluded.emoji, ts = excluded.ts`, chat, id, person, emoji, at)
	return err
}

func (a *applier) reactions(news *table.LSTable) {
	for _, r := range news.LSDeleteReaction {
		if chat := a.chat(r.ThreadKey); a.err == nil {
			a.err = react(a.tx, chat, r.MessageId, r.ActorId, "", 0)
		}
	}
	paged := make(map[string]bool)
	for _, m := range news.LSUpsertMessage {
		paged[m.MessageId] = true
	}
	for _, m := range news.LSInsertMessage {
		paged[m.MessageId] = true
	}
	for _, r := range news.LSUpsertReaction {
		if chat := a.chat(r.ThreadKey); a.err == nil {
			a.err = react(a.tx, chat, r.MessageId, r.ActorId, r.Reaction, a.reactedAt(chat, r, paged[r.MessageId]))
		}
	}
}

// reactedAt is when somebody reacted. Facebook may give the time of the message instead. Then a reaction that comes by itself, and not
// together with the message, is one from just now, and what was known of it before stays.
func (a *applier) reactedAt(chat int64, r *table.LSUpsertReaction, paged bool) int64 {
	var said, known int64
	var emoji string
	if a.tx.QueryRow(`SELECT ts FROM orbit_messages WHERE chat = ? AND id = ?`, chat, r.MessageId).Scan(&said) != nil || said != r.TimestampMs {
		return r.TimestampMs
	}
	_ = a.tx.QueryRow(`SELECT emoji, ts FROM orbit_reactions WHERE chat = ? AND id = ? AND person = ?`, chat, r.MessageId, r.ActorId).Scan(&emoji, &known)
	switch {
	case emoji != "" && emoji == normalizeEmoji(r.Reaction):
		return known
	case paged:
		return r.TimestampMs
	}
	return time.Now().UnixMilli()
}

// reactions to the messages of a chat since then, those that were there first before the others.
func (s *archive) reactions(chat, since int64) (map[string][]Reaction, error) {
	rows, err := s.db.Query(`
		SELECT r.id, r.person, r.emoji, coalesce(nullif(n.nick, ''), nullif(p.first, ''), p.name, '')
		FROM orbit_messages m CROSS JOIN orbit_reactions r ON r.chat = m.chat AND r.id = m.id
			LEFT JOIN orbit_people p ON p.id = r.person LEFT JOIN orbit_members n ON n.chat = r.chat AND n.person = r.person
		WHERE m.chat = ? AND m.ts >= ? AND r.emoji <> '' ORDER BY r.ts, r.person`, chat, since)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	all := make(map[string][]Reaction)
	for rows.Next() {
		var id, emoji, name string
		var person int64
		if err = rows.Scan(&id, &person, &emoji, &name); err != nil {
			return nil, err
		}
		emoji = normalizeEmoji(emoji)
		list, at := all[id], -1
		for i := range list {
			if list[i].Emoji == emoji {
				at = i
			}
		}
		if at < 0 {
			list, at = append(list, Reaction{Emoji: emoji}), len(list)
		}
		list[at].Count++
		if person == s.self.Load() {
			list[at].Mine = true
		} else if name != "" {
			list[at].Who = strings.TrimPrefix(list[at].Who+", "+name, ", ")
		}
		all[id] = list
	}
	return all, rows.Err()
}

// React puts an emoji on a message, or takes it back when it is empty. It is seen at once, and gone again if Facebook refuses.
func (e *Engine) React(chat, id, emoji string) error {
	id, _, _ = strings.Cut(id, "#") // one of several pictures: the reaction is for the message
	m := message{Chat: number(chat), ID: id}
	var state int
	if err := e.store.db.QueryRow(`SELECT sender, state FROM orbit_messages WHERE chat = ? AND id = ?`, m.Chat, id).Scan(&m.Sender, &state); err != nil || state != stateSent {
		return errors.New("This message can't have a reaction yet")
	}
	var before string
	_ = e.store.db.QueryRow(`SELECT emoji FROM orbit_reactions WHERE chat = ? AND id = ? AND person = ?`, m.Chat, id, e.store.self.Load()).Scan(&before)
	show := func(emoji string) error {
		e.writing.Lock()
		defer e.writing.Unlock()
		defer e.listener.Changed("messages", chat)
		return e.store.write(func(tx *sql.Tx) error {
			return react(tx, m.Chat, id, e.store.self.Load(), emoji, time.Now().UnixMilli())
		})
	}
	if err := show(emoji); err != nil {
		return err
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	if err := e.deliverReaction(ctx, m, emoji); err != nil {
		e.log.Err(err).Msg("A reaction was not sent")
		_ = show(before)
		return errors.New("The reaction was not sent")
	}
	return nil
}

func (e *Engine) deliverReaction(ctx context.Context, m message, emoji string) error {
	emoji = strings.ReplaceAll(emoji, "\uFE0F", "") // Messenger's own heart has none, and another one would be counted apart
	kind, _ := e.store.chatType(m.Chat)
	client, secret := e.clients()
	if kind.IsWhatsApp() && !strings.HasPrefix(m.ID, "mid.") {
		if secret == nil || !secret.WaitForConnection(15*time.Second) {
			return errors.New("encrypted chats are not connected")
		}
		_, err := secret.SendFBMessage(ctx, address(m.Chat, kind), secretReaction(m, kind, e.store.self.Load(), emoji), nil,
			whatsmeow.SendRequestExtra{ID: strconv.FormatInt(methods.GenerateEpochID()&^deviceKindBits, 10)})
		return err
	}
	if client == nil {
		return errors.New("not connected")
	} else if err := client.WaitUntilCanSendMessages(ctx, 15*time.Second); err != nil {
		return err
	}
	key := m.Chat
	if kind.IsWhatsApp() { // from the time before the chat was encrypted
		_ = e.store.db.QueryRow(`SELECT open_id FROM orbit_chats WHERE id = ?`, m.Chat).Scan(&key)
	}
	answer, err := client.ExecuteTasks(ctx, &socket.SendReactionTask{
		ThreadKey: key, MessageID: m.ID, Reaction: emoji, ActorID: e.store.self.Load(), SyncGroup: 1, SendAttribution: table.MESSENGER_INBOX_IN_THREAD,
	})
	if err != nil {
		return err
	}
	for _, failed := range answer.LSHandleFailedTask {
		return fmt.Errorf("Facebook refused the reaction: %s", failed.Message)
	}
	return nil
}

func secretReaction(m message, kind table.ThreadType, self int64, emoji string) *waConsumerApplication.ConsumerApplication {
	key := &waCommon.MessageKey{RemoteJID: proto.String(address(m.Chat, kind).String()), ID: proto.String(m.ID)}
	if m.Sender == self {
		key.FromMe = proto.Bool(true)
	}
	if kind == table.ENCRYPTED_OVER_WA_GROUP {
		key.Participant = proto.String(waTypes.JID{User: strconv.FormatInt(m.Sender, 10), Server: waTypes.MessengerServer}.String())
	}
	return &waConsumerApplication.ConsumerApplication{
		Payload: &waConsumerApplication.ConsumerApplication_Payload{
			Payload: &waConsumerApplication.ConsumerApplication_Payload_Content{
				Content: &waConsumerApplication.ConsumerApplication_Content{
					Content: &waConsumerApplication.ConsumerApplication_Content_ReactionMessage{
						ReactionMessage: &waConsumerApplication.ConsumerApplication_ReactionMessage{
							Key: key, Text: proto.String(emoji), SenderTimestampMS: proto.Int64(time.Now().UnixMilli()),
						},
					},
				},
			},
		},
	}
}
