package engine

import (
	"errors"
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
		a.run(`DELETE FROM glassenger_pins WHERE chat = ?`, a.chat(p.ThreadKey))
	}
	for _, p := range news.LSSetPinnedMessage {
		if p.MessageId == "" {
			continue
		}
		if chat := a.chat(p.ThreadKey); p.PinnedTimestampMs > 0 {
			a.run(`INSERT INTO glassenger_pins VALUES (?, ?, ?) ON CONFLICT (chat, id) DO UPDATE SET at = excluded.at`, chat, p.MessageId, p.PinnedTimestampMs)
		} else {
			a.run(`DELETE FROM glassenger_pins WHERE chat = ? AND id = ?`, chat, p.MessageId)
		}
	}
}

// Pinned are the pinned messages of a chat as JSON, the one that was pinned last first. For one that is not on this phone there is only a
// line that says so.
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
	missing, err := e.store.db.Query(`SELECT id, at FROM glassenger_pins p WHERE chat = ?1 AND NOT EXISTS (SELECT 1 FROM glassenger_messages WHERE chat = ?1 AND id = p.id)
		AND NOT EXISTS (SELECT 1 FROM glassenger_changes WHERE chat = ?1 AND id = p.id AND gone > 0) LIMIT 50`, id)
	if err != nil {
		return "", err
	}
	defer missing.Close()
	for missing.Next() {
		var one string
		var when int64
		if err = missing.Scan(&one, &when); err != nil {
			return "", err
		}
		list = append(list, Message{ID: one, Kind: kindText, Text: "This message is not on this phone"})
	}
	slices.SortStableFunc(list, func(a, b Message) int { return int(max(-1, min(1, at[b.ID]-at[a.ID]))) })
	return toJSON(list), missing.Err()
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
		return e.here(id, `DELETE FROM glassenger_pins WHERE chat = ? AND id = ?`, id, message)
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
