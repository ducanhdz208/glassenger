package engine

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"slices"
	"strconv"
	"strings"
	"time"

	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// Messages that somebody has pinned for everybody in a chat. In a normal chat Facebook tells which ones there are. What others pin in an
// encrypted chat comes in a way that the library does not know yet, so there only the own ones are seen.

func (a *applier) pins(news *table.LSTable) {
	for _, p := range news.LSClearPinnedMessages {
		chat := a.chat(p.ThreadKey)
		a.run(`DELETE FROM glassenger_pins WHERE chat = ?`, chat)
		a.run(`DELETE FROM glassenger_pin_data WHERE chat = ?`, chat)
	}
	for _, p := range news.LSSetPinnedMessage {
		if p.MessageId == "" {
			continue
		}
		if chat := a.chat(p.ThreadKey); p.PinnedTimestampMs > 0 {
			a.run(`INSERT INTO glassenger_pins VALUES (?, ?, ?) ON CONFLICT (chat, id) DO UPDATE SET at = excluded.at`, chat, p.MessageId, p.PinnedTimestampMs)
		} else {
			a.run(`DELETE FROM glassenger_pins WHERE chat = ? AND id = ?`, chat, p.MessageId)
			a.run(`DELETE FROM glassenger_pin_data WHERE chat = ? AND id = ?`, chat, p.MessageId)
		}
	}
}

// Pinned are the pinned messages of a chat as JSON, the one that was pinned last first. For one that is not in the chat history yet,
// a fetched copy in glassenger_pin_data is used if available, otherwise a background fetch is triggered and a placeholder is shown meanwhile.
func (e *Engine) Pinned(chat string) (string, error) {
	id := number(chat)
	list, err := e.store.said(id, 100, `AND m.kind <> '`+kindUnsent+`' AND m.id IN (SELECT id FROM glassenger_pins WHERE chat = m.chat)`)
	if err != nil {
		return "", err
	}
	at := make(map[string]int64)
	rows, err := e.store.db.Query(`SELECT id, at FROM glassenger_pins WHERE chat = ?`, id)
	if err != nil {
		return "", err
	}
	defer rows.Close()
	for rows.Next() {
		var one string
		var when int64
		if err = rows.Scan(&one, &when); err != nil {
			return "", err
		}
		at[one] = when
	}
	if err = rows.Err(); err != nil {
		return "", err
	}
	missing, err := e.store.db.Query(`SELECT p.id, p.at, coalesce(d.data, '') FROM glassenger_pins p
		LEFT JOIN glassenger_pin_data d ON d.chat = p.chat AND d.id = p.id
		WHERE p.chat = ?1 AND NOT EXISTS (SELECT 1 FROM glassenger_messages WHERE chat = ?1 AND id = p.id)
		AND NOT EXISTS (SELECT 1 FROM glassenger_changes WHERE chat = ?1 AND id = p.id AND gone > 0) LIMIT 50`, id)
	if err != nil {
		return "", err
	}
	defer missing.Close()
	needFetch := false
	for missing.Next() {
		var one, data string
		var when int64
		if err = missing.Scan(&one, &when, &data); err != nil {
			return "", err
		}
		if data != "" {
			var m Message
			if json.Unmarshal([]byte(data), &m) == nil && m.ID != "" {
				if m.From != "" {
					sender, face := e.senderInfo(id, number(m.From))
					if m.Sender == "" {
						m.Sender = sender
					}
					if m.Face == "" {
						m.Face = face
					}
					m.Mine = number(m.From) == e.store.self.Load()
				}
				list = append(list, m)
				continue
			}
		}
		needFetch = true
		list = append(list, Message{ID: one, Kind: kindText, Text: "This message is not on this phone"})
	}
	slices.SortStableFunc(list, func(a, b Message) int { return int(max(-1, min(1, at[b.ID]-at[a.ID]))) })
	if needFetch {
		if client, _ := e.clients(); client != nil {
			go e.guard("pinned", func() { e.fetchMissingPins(id) })
		}
	}
	return toJSON(list), missing.Err()
}

func (e *Engine) senderInfo(chat, person int64) (name, face string) {
	if person == 0 {
		return "", ""
	}
	_ = e.store.db.QueryRow(`SELECT coalesce(nullif(n.nick, ''), nullif(p.first, ''), p.name, ''), coalesce(p.picture, '')
		FROM glassenger_people p LEFT JOIN glassenger_members n ON n.chat = ?1 AND n.person = p.id WHERE p.id = ?2`,
		chat, person).Scan(&name, &face)
	return name, face
}

func (e *Engine) fetchMissingPins(chat int64) {
	client, _ := e.clients()
	if client == nil && e.pretend == nil {
		return
	}
	rows, err := e.store.db.Query(`SELECT p.id, p.at FROM glassenger_pins p
		WHERE p.chat = ?1
		AND NOT EXISTS (SELECT 1 FROM glassenger_messages WHERE chat = ?1 AND id = p.id)
		AND NOT EXISTS (SELECT 1 FROM glassenger_pin_data WHERE chat = ?1 AND id = p.id)
		AND NOT EXISTS (SELECT 1 FROM glassenger_changes WHERE chat = ?1 AND id = p.id AND gone > 0)
		ORDER BY p.at DESC LIMIT 20`, chat)
	if err != nil {
		return
	}
	type wantedPin struct {
		id string
		at int64
	}
	var todo []wantedPin
	for rows.Next() {
		var w wantedPin
		if rows.Scan(&w.id, &w.at) == nil {
			todo = append(todo, w)
		}
	}
	_ = rows.Close()
	if len(todo) == 0 {
		return
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	for _, w := range todo {
		if ctx.Err() != nil {
			return
		}
		key := fmt.Sprintf("%d/%s", chat, w.id)
		if last, asked := e.pinAsked.Load(key); asked && time.Since(last.(time.Time)) < 2*time.Minute {
			continue
		}
		e.pinAsked.Store(key, time.Now())
		if found := e.fetchOnePin(ctx, chat, w.id, w.at); found != nil {
			e.writing.Lock()
			_, _ = e.store.db.Exec(`INSERT OR REPLACE INTO glassenger_pin_data VALUES (?, ?, ?)`, chat, w.id, toJSON(*found))
			e.writing.Unlock()
			e.listener.Changed("messages", strconv.FormatInt(chat, 10))
		}
	}
}

func (e *Engine) fetchOnePin(ctx context.Context, chat int64, pinID string, pinAt int64) *Message {
	client, _ := e.clients()
	kind, _ := e.store.chatType(chat)
	if kind.IsWhatsApp() && !strings.HasPrefix(pinID, "mid.") {
		if client == nil {
			return nil
		}
		device := e.historyDevice()
		if device == nil || device.ID == "" {
			return nil
		}
		from := pinAt + 60_000
		if pinAt == 0 {
			from = time.Now().Add(time.Minute).UnixMilli()
		}
		group := kind == table.ENCRYPTED_OVER_WA_GROUP
		for range 4 {
			if ctx.Err() != nil {
				return nil
			}
			page, err := client.GetSecureHistoryClient().FetchMessages(ctx, device, strconv.FormatInt(chat, 10), true, from, 50)
			if err != nil || page == nil {
				return nil
			}
			decrypted := page.Decrypt(ctx, device, strconv.FormatInt(chat, 10), e.store.self.Load(), group)
			for _, old := range decrypted {
				m, ok := fromArchive(old, chat)
				if !ok || m.ID != pinID {
					continue
				}
				e.complete(&m)
				if m.Kind == kindUnsent {
					return nil
				}
				if m.Media != nil {
					if m.Media.pictured() {
						m.URL = secretURL + m.ID
					}
					if m.Media.Kind == mediaGIF {
						m.Kind = kindGIF
					}
					m.Width, m.Height, m.details = m.Media.Width, m.Media.Height, m.Media.details
					if raw, err := json.Marshal(m.Media); err == nil {
						e.writing.Lock()
						_, _ = e.store.db.Exec(`INSERT OR IGNORE INTO glassenger_media VALUES (?, ?, ?)`, chat, m.ID, string(raw))
						e.writing.Unlock()
					}
				}
				return e.pinnedFromStored(chat, m)
			}
			if page.Range == nil || page.Range.HasMoreBefore == nil || !*page.Range.HasMoreBefore || page.Range.Before >= from {
				return nil
			}
			from = page.Range.Before
			pause(ctx, 200*time.Millisecond)
		}
		return nil
	}

	if pinAt == 0 {
		return nil
	}
	thread, group := chat, int64(1)
	if kind.IsWhatsApp() {
		if _ = e.store.db.QueryRow(`SELECT open_id FROM glassenger_chats WHERE id = ?`, chat).Scan(&thread); thread == 0 {
			return nil
		}
	} else if inCommunity(kind) {
		group = 104
	}
	cursor := ""
	if client != nil {
		cursor = client.GetCursor(group)
	}
	refTS, refID := pinAt+1, pinID
	for attempt := range 5 {
		if ctx.Err() != nil {
			return nil
		}
		news, err := e.execute(ctx, &socket.FetchMessagesTask{
			ThreadKey: thread, Direction: 0, ReferenceTimestampMs: refTS, ReferenceMessageId: refID, SyncGroup: group, Cursor: cursor,
		})
		if err != nil || news == nil {
			return nil
		}
		older, fresh := news.WrapMessages()
		count := 0
		var minTS int64
		var minID string
		hasMore := false
		for _, page := range older {
			if page.Range != nil {
				if page.Range.HasMoreBefore {
					hasMore = true
				}
				if page.Range.MinTimestampMs > 0 && (minTS == 0 || page.Range.MinTimestampMs < minTS) {
					minTS, minID = page.Range.MinTimestampMs, page.Range.MinMessageId
				}
			}
			for _, m := range page.Messages {
				count++
				if m.TimestampMs > 0 && (minTS == 0 || m.TimestampMs < minTS) {
					minTS, minID = m.TimestampMs, m.MessageId
				}
				if m.MessageId == pinID {
					if m.IsUnsent {
						return nil
					}
					return e.pinnedFromWrapped(chat, m)
				}
			}
		}
		for _, m := range fresh {
			count++
			if m.TimestampMs > 0 && (minTS == 0 || m.TimestampMs < minTS) {
				minTS, minID = m.TimestampMs, m.MessageId
			}
			if m.MessageId == pinID {
				if m.IsUnsent {
					return nil
				}
				return e.pinnedFromWrapped(chat, m)
			}
		}
		if attempt == 0 && count == 0 && refID != "" {
			refID = ""
			continue
		}
		if count == 0 || !hasMore || minTS == 0 || minTS >= refTS {
			return nil
		}
		refTS, refID = minTS, minID
		pause(ctx, 200*time.Millisecond)
	}
	return nil
}

func (e *Engine) pinnedFromWrapped(chat int64, m *table.WrappedMessage) *Message {
	m.BlobAttachments = once(m.BlobAttachments)
	kind, text, url := describe(m)
	stored := message{
		Chat: chat, ID: m.MessageId, Sender: m.SenderId, TS: m.TimestampMs,
		Kind: kind, Text: text, URL: url, aside: answeredOpen(m), marks: marksOf(m),
	}
	if len(m.XMAAttachments) > 0 && (kind == kindLink || kind == kindCall) {
		s := describeCard(m.XMAAttachments[0])
		stored.Link, stored.Width, stored.Height = s.link, s.width, s.height
	}
	if len(m.BlobAttachments) > 0 && !m.IsUnsent && !m.IsAdminMessage {
		stored.details = detailsOfBlob(m.BlobAttachments[0])
	}
	if asked(m) {
		stored.Kind, stored.Text, stored.URL, stored.Link, stored.Poll = kindPoll, m.PollQuestion, "", "", strconv.FormatInt(m.PollID, 10)
		stored.Width, stored.Height = 0, 0
	} else if kind == kindSticker && m.StickerId > 0 {
		stored.Name = strconv.FormatInt(m.StickerId, 10)
	}
	if stored.URL != "" && len(m.BlobAttachments) > 0 {
		stored.Width, stored.Height = m.BlobAttachments[0].PreviewWidth, m.BlobAttachments[0].PreviewHeight
	} else if stored.URL != "" && len(m.Stickers) > 0 {
		stored.Width, stored.Height = m.Stickers[0].PreviewWidth, m.Stickers[0].PreviewHeight
	}
	return e.pinnedFromStored(chat, stored)
}

func (e *Engine) pinnedFromStored(chat int64, stored message) *Message {
	sender, face := e.senderInfo(chat, stored.Sender)
	return &Message{
		ID:      stored.ID,
		From:    fmt.Sprint(stored.Sender),
		Sender:  sender,
		Face:    face,
		Mine:    stored.Sender == e.store.self.Load(),
		TS:      stored.TS,
		Kind:    stored.Kind,
		Text:    stored.Text,
		URL:     stored.URL,
		Width:   stored.Width,
		Height:  stored.Height,
		Quote:   stored.quote,
		About:   stored.about,
		Thumb:   stored.thumb,
		Link:    stored.Link,
		details: stored.details,
		marks:   stored.marks,
	}
}

// pinTask and secretPinTask are not in the library. Labels, queues and fields are those that Messenger's own page uses.
type pinTask struct {
	ThreadKey int64  `json:"thread_key"`
	MessageID string `json:"message_id"`
	At        int64  `json:"timestamp_ms"`
	on        bool
}

func (t *pinTask) GetLabel() string { return either(t.on, "430", "431") }
func (t *pinTask) Create() (any, string) {
	return t, either(t.on, "pin_msg_v2_", "unpin_msg_v2_") + strconv.FormatInt(t.ThreadKey, 10)
}

type secretPinTask struct {
	ThreadKey int64 `json:"armadillo_thread_key"`
	Message   int64 `json:"offline_threading_id"`
	At        int64 `json:"timestamp_ms"`
	SyncGroup int64 `json:"sync_group"`
	on        bool
}

func (t *secretPinTask) GetLabel() string { return either(t.on, "1010", "1011") }
func (t *secretPinTask) Create() (any, string) {
	return t, either(t.on, "e2ee_pin_msg_", "e2ee_unpin_msg_") + strconv.FormatInt(t.At, 10)
}

func either(on bool, yes, no string) string {
	if on {
		return yes
	}
	return no
}

// PinMessage pins a message for everybody in the chat, or takes the pin away. It is seen at once, and gone again if Messenger refuses.
func (e *Engine) PinMessage(chat, message string, on bool) error {
	message, _, _ = strings.Cut(message, "#")
	id, now := number(chat), time.Now().UnixMilli()
	var state int
	if e.store.db.QueryRow(`SELECT state FROM glassenger_messages WHERE chat = ? AND id = ?`, id, message).Scan(&state) != nil || state != stateSent {
		return errors.New("This message can't be pinned yet")
	}
	var before int64
	_ = e.store.db.QueryRow(`SELECT at FROM glassenger_pins WHERE chat = ? AND id = ?`, id, message).Scan(&before)
	show := func(at int64) error {
		if at > 0 {
			return e.here(id, `INSERT INTO glassenger_pins VALUES (?, ?, ?) ON CONFLICT (chat, id) DO UPDATE SET at = excluded.at`, id, message, at)
		}
		if err := e.here(id, `DELETE FROM glassenger_pins WHERE chat = ? AND id = ?`, id, message); err != nil {
			return err
		}
		e.pinAsked.Delete(fmt.Sprintf("%d/%s", id, message))
		_, err := e.store.db.Exec(`DELETE FROM glassenger_pin_data WHERE chat = ? AND id = ?`, id, message)
		return err
	}
	key, group, err := e.place(id)
	if err != nil {
		return err
	}
	kind, _ := e.store.chatType(id)
	var task socket.Task = &pinTask{ThreadKey: key, MessageID: message, At: now, on: on}
	if kind.IsWhatsApp() {
		if strings.HasPrefix(message, "mid.") {
			return errors.New("Messages from before the chat was encrypted can't be pinned")
		}
		task = &secretPinTask{ThreadKey: key, Message: number(message), At: now, SyncGroup: group, on: on}
	}
	after := int64(0)
	if on {
		after = now
	}
	if err = show(after); err != nil {
		return err
	}
	if _, err = e.once("a pinned message", task); err != nil {
		_ = show(before)
	}
	return err
}
