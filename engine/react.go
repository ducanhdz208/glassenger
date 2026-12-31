package engine

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	waTypes "go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/util/variationselector"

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

// normalizeEmoji writes an emoji in the one full form, with which it shows in colour and counts as the same however it came. Messenger's
// own heart, for one, comes without the invisible sign that asks for colour.
func normalizeEmoji(emoji string) string {
	if emoji == "\u2665" || emoji == "\u2665\uFE0F" { // the other heart, which Glassenger has always counted with the red one
		emoji = "\u2764"
	}
	return variationselector.FullyQualify(emoji)
}

// onWire is an emoji as it is sent. Messenger's own heart and the other signs of one character go without that invisible sign, as
// mautrix-meta sends them: with it they would be counted apart. Emoji that are put together out of several would fall apart without it.
func onWire(emoji string) string {
	full := normalizeEmoji(emoji)
	if base, ok := strings.CutSuffix(full, variationselector.VS16); ok && utf8.RuneCountInString(base) == 1 {
		return base
	}
	return full
}

func react(tx *sql.Tx, chat int64, id string, person int64, emoji string, at int64) error {
	emoji = normalizeEmoji(emoji)
	if emoji == "" && at == 0 {
		_, err := tx.Exec(`DELETE FROM glassenger_reactions WHERE chat = ? AND id = ? AND person = ?`, chat, id, person)
		return err
	}
	// One that was taken back stays as an empty one, or the backup, which may still have it, would bring it back.
	_, err := tx.Exec(`
		INSERT INTO glassenger_reactions VALUES (?, ?, ?, ?, ?)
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
	if a.tx.QueryRow(`SELECT ts FROM glassenger_messages WHERE chat = ? AND id = ?`, chat, r.MessageId).Scan(&said) != nil || said != r.TimestampMs {
		return r.TimestampMs
	}
	_ = a.tx.QueryRow(`SELECT emoji, ts FROM glassenger_reactions WHERE chat = ? AND id = ? AND person = ?`, chat, r.MessageId, r.ActorId).Scan(&emoji, &known)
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
		FROM glassenger_messages m CROSS JOIN glassenger_reactions r ON r.chat = m.chat AND r.id = m.id
			LEFT JOIN glassenger_people p ON p.id = r.person LEFT JOIN glassenger_members n ON n.chat = r.chat AND n.person = r.person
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
	if err = rows.Err(); err != nil {
		return nil, err
	}
	return s.atTheEnd(chat, all)
}

// atTheEnd moves the reactions of a message with several parts to its last part. They are about the whole message, and Messenger shows
// them below all of it.
func (s *archive) atTheEnd(chat int64, all map[string][]Reaction) (map[string][]Reaction, error) {
	moved := make(map[string][]Reaction, len(all))
	for id, list := range all {
		// The part that stands last may be the message itself: a card stands above the words that belong to it.
		last := id
		if err := s.db.QueryRow(`SELECT id FROM glassenger_messages WHERE chat = ?1 AND (id = ?2 OR id > ?2 || '#' AND id < ?2 || '$') ORDER BY ts DESC, id DESC LIMIT 1`, chat, id).
			Scan(&last); err != nil && err != sql.ErrNoRows {
			return nil, err
		}
		moved[last] = list
	}
	return moved, nil
}

// Reactor is one person with the emoji that they have put on a message.
type Reactor struct {
	ID      string `json:"id"`
	Name    string `json:"name"`
	Picture string `json:"picture"`
	Emoji   string `json:"emoji"`
	Me      bool   `json:"me"`
}

// Reactors tells as JSON who has put which emoji on a message, those who did so first before the others.
func (e *Engine) Reactors(chat, id string) (string, error) {
	id, _, _ = strings.Cut(id, "#")
	rows, err := e.store.db.Query(`
		SELECT r.person, coalesce(nullif(n.nick, ''), nullif(p.name, ''), p.first, ''), coalesce(p.picture, ''), r.emoji
		FROM glassenger_reactions r LEFT JOIN glassenger_people p ON p.id = r.person LEFT JOIN glassenger_members n ON n.chat = r.chat AND n.person = r.person
		WHERE r.chat = ? AND r.id = ? AND r.emoji <> '' ORDER BY r.ts, r.person`, number(chat), id)
	if err != nil {
		return "", err
	}
	defer rows.Close()
	list := []Reactor{}
	for rows.Next() {
		var one Reactor
		var person int64
		if err = rows.Scan(&person, &one.Name, &one.Picture, &one.Emoji); err != nil {
			return "", err
		}
		one.ID, one.Emoji, one.Me = strconv.FormatInt(person, 10), normalizeEmoji(one.Emoji), person == e.store.self.Load()
		list = append(list, one)
	}
	return toJSON(list), rows.Err()
}

// React puts an emoji on a message, or takes it back when it is empty. It is seen at once, and gone again if Facebook refuses.
func (e *Engine) React(chat, id, emoji string) error {
	id, _, _ = strings.Cut(id, "#") // one of several pictures: the reaction is for the message
	m := message{Chat: number(chat), ID: id}
	var state int
	if err := e.store.db.QueryRow(`SELECT sender, state FROM glassenger_messages WHERE chat = ? AND id = ?`, m.Chat, id).Scan(&m.Sender, &state); err != nil || state != stateSent {
		return errors.New("This message can't have a reaction yet")
	}
	var before string
	_ = e.store.db.QueryRow(`SELECT emoji FROM glassenger_reactions WHERE chat = ? AND id = ? AND person = ?`, m.Chat, id, e.store.self.Load()).Scan(&before)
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
	emoji = onWire(emoji)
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
		_ = e.store.db.QueryRow(`SELECT open_id FROM glassenger_chats WHERE id = ?`, m.Chat).Scan(&key)
	}
	answer, err := client.ExecuteTasks(ctx, reactionTask(key, m.ID, kind, e.store.self.Load(), emoji))
	if err != nil {
		return err
	}
	for _, failed := range answer.LSHandleFailedTask {
		return fmt.Errorf("Facebook refused the reaction: %s", failed.Message)
	}
	return nil
}

// reactionTask asks Facebook to put an emoji on a message. The chats of a community are in another of its lists.
func reactionTask(key int64, id string, kind table.ThreadType, self int64, emoji string) *socket.SendReactionTask {
	task := &socket.SendReactionTask{ThreadKey: key, MessageID: id, Reaction: emoji, ActorID: self, SyncGroup: 1, SendAttribution: table.MESSENGER_INBOX_IN_THREAD}
	if inCommunity(kind) {
		task.SyncGroup = 104
	}
	return task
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
