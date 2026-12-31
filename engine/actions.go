package engine

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"sort"
	"strconv"
	"strings"
	"time"
	"unicode/utf16"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"go.mau.fi/whatsmeow/proto/waMsgApplication"
	waTypes "go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/methods"
	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

type mentionInput struct {
	ID       string `json:"id"`
	Name     string `json:"name"`
	Everyone bool   `json:"everyone"`
}

func utf16Len(s string) int {
	return len(utf16.Encode([]rune(s)))
}

// buildMentions converts mention metadata into open-chat UTF-16 socket.Mentions and E2EE @id@msgr wire text.
func buildMentions(text, mentionsJSON string, threadID int64) (socket.Mentions, string, []string) {
	if mentionsJSON == "" {
		return nil, text, nil
	}
	var items []mentionInput
	if json.Unmarshal([]byte(mentionsJSON), &items) != nil || len(items) == 0 {
		return nil, text, nil
	}
	var open socket.Mentions
	waText := text
	var waJIDs []string
	seenJID := make(map[string]bool)
	searchFrom := 0
	for _, item := range items {
		needle := "@" + item.Name
		if item.Everyone {
			needle = "@everyone"
		}
		if needle == "@" {
			continue
		}
		pos := strings.Index(text[searchFrom:], needle)
		if pos < 0 {
			pos = strings.Index(text, needle)
		} else {
			pos += searchFrom
		}
		if pos < 0 {
			continue
		}
		searchFrom = pos + len(needle)
		offset := utf16Len(text[:pos])
		length := utf16Len(needle)
		if item.Everyone {
			open = append(open, socket.Mention{
				ID:     threadID,
				Offset: offset,
				Length: length,
				Type:   socket.MentionTypeThread,
			})
			continue
		}
		uid := number(item.ID)
		if uid <= 0 {
			continue
		}
		open = append(open, socket.Mention{
			ID:     uid,
			Offset: offset,
			Length: length,
			Type:   socket.MentionTypePerson,
		})
		jid := waTypes.JID{User: strconv.FormatInt(uid, 10), Server: waTypes.MessengerServer}.String()
		if !seenJID[jid] {
			seenJID[jid] = true
			waJIDs = append(waJIDs, jid)
		}
		waText = strings.Replace(waText, needle, "@"+jid, 1)
	}
	sort.Sort(open)
	return open, waText, waJIDs
}

func (e *Engine) resolveSecretMentions(chat int64, text string, jids []string) string {
	for _, raw := range jids {
		jid, err := waTypes.ParseJID(raw)
		if err != nil {
			continue
		}
		uid := number(jid.User)
		if uid == 0 {
			continue
		}
		var name string
		_ = e.store.db.QueryRow(`
			SELECT coalesce(nullif(m.nick, ''), nullif(p.first, ''), p.name, '')
			FROM orbit_people p LEFT JOIN orbit_members m ON m.chat = ? AND m.person = p.id
			WHERE p.id = ?`, chat, uid).Scan(&name)
		if name == "" {
			continue
		}
		text = strings.ReplaceAll(text, "@"+raw, "@"+name)
	}
	return text
}

func (e *Engine) messageKey(chat int64, id string, sender int64, kind table.ThreadType) *waCommon.MessageKey {
	key := &waCommon.MessageKey{
		RemoteJID: proto.String(address(chat, kind).String()),
		ID:        proto.String(id),
	}
	if sender == e.store.self.Load() {
		key.FromMe = proto.Bool(true)
	}
	if kind == table.ENCRYPTED_OVER_WA_GROUP {
		key.Participant = proto.String(waTypes.JID{User: strconv.FormatInt(sender, 10), Server: waTypes.MessengerServer}.String())
	}
	return key
}

// editWindow is how long Messenger lets a message be changed. In an encrypted chat nobody refuses a later change: the phones of the
// others just leave it out, and the new words would stand only here.
const editWindow = 15 * time.Minute

// Edit updates the text of an own sent message in Messenger and locally.
func (e *Engine) Edit(chat, id, text string) error {
	id, _, _ = strings.Cut(id, "#")
	text = strings.TrimSpace(text)
	if text == "" {
		return errors.New("Message can't be empty")
	}
	chatID := number(chat)
	var sender int64
	var before, kindStr string
	var state int
	var at, editedBefore int64
	var changed bool
	err := e.store.db.QueryRow(`SELECT sender, text, kind, state, ts, edited, changed > 0 FROM orbit_messages WHERE chat = ? AND id = ?`, chatID, id).Scan(&sender, &before, &kindStr, &state, &at, &editedBefore, &changed)
	if err != nil || sender != e.store.self.Load() || state != stateSent || kindStr != kindText {
		return errors.New("This message can't be edited")
	}
	if before == text {
		return nil
	}
	if time.Since(time.UnixMilli(at)) > editWindow {
		return errors.New("Messages can only be edited for 15 minutes")
	}
	kind, _ := e.store.chatType(chatID)
	secretly, now := kind.IsWhatsApp() && !strings.HasPrefix(id, "mid."), time.Now().UnixMilli()
	applyLocal := func(val string) error {
		edited := editedBefore
		if secretly && val == text { // or the backup, which still has the old words, would bring them back
			edited = now
		}
		e.writing.Lock()
		defer e.writing.Unlock()
		defer func() {
			e.listener.Changed("messages", chat)
			e.listener.Changed("chats", "")
		}()
		_, err := e.store.db.Exec(`UPDATE orbit_messages SET text = ?, edited = ?, changed = ? WHERE chat = ? AND id = ?`, val, edited, val == text || changed, chatID, id)
		return err
	}
	if err := applyLocal(text); err != nil {
		return err
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	if secretly {
		secret := e.waitSecret(ctx, 10*time.Second)
		if secret == nil || !secret.WaitForConnection(10*time.Second) {
			_ = applyLocal(before)
			return errors.New("Encrypted chats are not connected")
		}
		editMsg := &waConsumerApplication.ConsumerApplication{
			Payload: &waConsumerApplication.ConsumerApplication_Payload{
				Payload: &waConsumerApplication.ConsumerApplication_Payload_Content{
					Content: &waConsumerApplication.ConsumerApplication_Content{
						Content: &waConsumerApplication.ConsumerApplication_Content_EditMessage{
							EditMessage: &waConsumerApplication.ConsumerApplication_EditMessage{
								Key:         e.messageKey(chatID, id, sender, kind),
								Message:     &waCommon.MessageText{Text: proto.String(text)},
								TimestampMS: proto.Int64(now),
							},
						},
					},
				},
			},
		}
		if _, err := secret.SendFBMessage(ctx, address(chatID, kind), editMsg, nil, whatsmeow.SendRequestExtra{
			ID: strconv.FormatInt(methods.GenerateEpochID()&^deviceKindBits, 10),
		}); err != nil {
			e.log.Err(err).Msg("Could not edit encrypted message")
			_ = applyLocal(before)
			return errors.New("Could not edit message")
		}
		return nil
	}
	client := e.waitClient(ctx, 10*time.Second)
	if client == nil || client.WaitUntilCanSendMessages(ctx, 10*time.Second) != nil {
		_ = applyLocal(before)
		return errors.New("Not connected")
	}
	answer, err := client.ExecuteTasks(ctx, &socket.EditMessageTask{MessageID: id, Text: text})
	if err != nil {
		e.log.Err(err).Msg("Could not edit message")
		_ = applyLocal(before)
		return errors.New("Could not edit message")
	}
	for _, failed := range answer.LSHandleFailedTask {
		e.log.Warn().Str("reason", failed.Message).Msg("Facebook refused edit")
		_ = applyLocal(before)
		return errors.New("Facebook did not allow editing this message")
	}
	return nil
}

// Unsend removes an own message for everyone in the chat.
func (e *Engine) Unsend(chat, id string) error {
	id, _, _ = strings.Cut(id, "#")
	chatID := number(chat)
	var sender int64
	var prevKind, prevText, prevURL string
	var state int
	err := e.store.db.QueryRow(`SELECT sender, kind, text, url, state FROM orbit_messages WHERE chat = ? AND id = ?`, chatID, id).Scan(&sender, &prevKind, &prevText, &prevURL, &state)
	if err != nil || sender != e.store.self.Load() || state != stateSent || prevKind == kindUnsent {
		return errors.New("This message can't be unsent")
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	kind, _ := e.store.chatType(chatID)
	if kind.IsWhatsApp() && !strings.HasPrefix(id, "mid.") {
		secret := e.waitSecret(ctx, 10*time.Second)
		if secret == nil || !secret.WaitForConnection(10*time.Second) {
			return errors.New("Encrypted chats are not connected")
		}
		revoke := &waConsumerApplication.ConsumerApplication{
			Payload: &waConsumerApplication.ConsumerApplication_Payload{
				Payload: &waConsumerApplication.ConsumerApplication_Payload_ApplicationData{
					ApplicationData: &waConsumerApplication.ConsumerApplication_ApplicationData{
						ApplicationContent: &waConsumerApplication.ConsumerApplication_ApplicationData_Revoke{
							Revoke: &waConsumerApplication.ConsumerApplication_RevokeMessage{
								Key: e.messageKey(chatID, id, sender, kind),
							},
						},
					},
				},
			},
		}
		if _, err := secret.SendFBMessage(ctx, address(chatID, kind), revoke, &waMsgApplication.MessageApplication_Metadata{}, whatsmeow.SendRequestExtra{
			ID: strconv.FormatInt(methods.GenerateEpochID()&^deviceKindBits, 10),
		}); err != nil {
			e.log.Err(err).Msg("Could not unsend encrypted message")
			return errors.New("Could not unsend message")
		}
	} else {
		client := e.waitClient(ctx, 10*time.Second)
		if client == nil || client.WaitUntilCanSendMessages(ctx, 10*time.Second) != nil {
			return errors.New("Not connected")
		}
		answer, err := client.ExecuteTasks(ctx, &socket.DeleteMessageTask{MessageId: id})
		if err != nil {
			e.log.Err(err).Msg("Could not unsend message")
			return errors.New("Could not unsend message")
		}
		for _, failed := range answer.LSHandleFailedTask {
			e.log.Warn().Str("reason", failed.Message).Msg("Facebook refused unsend")
			return errors.New("Facebook did not allow unsending this message")
		}
	}
	var gone []place
	e.writing.Lock()
	err = e.store.write(func(tx *sql.Tx) error {
		gone = partsOf(tx, chatID, id)
		return erase(tx, chatID, id)
	})
	e.writing.Unlock()
	e.forgetFiles(gone)
	e.listener.Changed("messages", chat)
	e.listener.Changed("chats", "")
	return err
}

// DeleteForMe removes a message for the local user (and asks Facebook to remove it for me in open chats).
func (e *Engine) DeleteForMe(chat, id string) error {
	baseID, _, _ := strings.Cut(id, "#")
	chatID := number(chat)
	kind, _ := e.store.chatType(chatID)
	var at int64
	var state, left int
	e.writing.Lock()
	err := e.store.write(func(tx *sql.Tx) error {
		_ = tx.QueryRow(`SELECT ts, state FROM orbit_messages WHERE chat = ? AND id = ?`, chatID, id).Scan(&at, &state)
		if _, err := tx.Exec(`DELETE FROM orbit_media WHERE chat = ? AND (id = ? OR id = ?)`, chatID, id, id+thumbMark); err != nil {
			return err
		}
		// Nobody has the number 0: the backup still has the message, and must not bring it back.
		if _, err := tx.Exec(`INSERT INTO orbit_changes (chat, id, sender, gone, at) VALUES (?, ?, 0, 1, ?) ON CONFLICT DO NOTHING`, chatID, id, time.Now().UnixMilli()); err != nil {
			return err
		}
		if _, err := tx.Exec(`DELETE FROM orbit_messages WHERE chat = ? AND id = ?`, chatID, id); err != nil {
			return err
		}
		// Several pictures can be one message, with the same reactions.
		if err := tx.QueryRow(`SELECT count(*) FROM orbit_messages WHERE chat = ?1 AND (id = ?2 OR id > ?2 || '#' AND id < ?2 || '$')`, chatID, baseID).Scan(&left); err != nil {
			return err
		} else if left == 0 {
			if _, err = tx.Exec(`DELETE FROM orbit_reactions WHERE chat = ? AND id = ?`, chatID, baseID); err != nil {
				return err
			}
		}
		// The list would go on showing the words. In an encrypted chat it always takes them from the messages.
		if _, err := tx.Exec(`UPDATE orbit_chats SET snippet = '', activity = coalesce((SELECT max(ts) FROM orbit_messages WHERE chat = ?1), activity)
			WHERE id = ?1 AND activity <= ?2 AND type NOT IN (15, 16)`, chatID, at); err != nil {
			return err
		}
		return nothingNew(tx, e.store.self.Load(), chatID, at)
	})
	e.writing.Unlock()
	if err == nil {
		e.forgetFiles([]place{{chatID, id}})
	}
	// Facebook only knows the message as a whole, and nothing of one that was never sent.
	if err == nil && left == 0 && state == stateSent && (!kind.IsWhatsApp() || strings.HasPrefix(baseID, "mid.")) {
		if client, _ := e.clients(); client != nil || e.pretend != nil {
			key := chatID
			if kind.IsWhatsApp() {
				_ = e.store.db.QueryRow(`SELECT open_id FROM orbit_chats WHERE id = ?`, chatID).Scan(&key)
			}
			go e.guard("delete-me", func() {
				ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 15*time.Second)
				defer cancel()
				_, _ = e.execute(ctx, &socket.DeleteMessageMeOnlyTask{ThreadKey: key, MessageId: baseID})
			})
		}
	}
	e.listener.Changed("messages", chat)
	e.listener.Changed("chats", "")
	return err
}

// Forward sends a copy of a message to another chat, with what it carries.
func (e *Engine) Forward(fromChat, id, toChat string) error {
	var kindStr, text, link string
	if err := e.store.db.QueryRow(`SELECT kind, text, CASE WHEN about = '' THEN link ELSE '' END FROM orbit_messages WHERE chat = ? AND id = ?`, number(fromChat), id).Scan(&kindStr, &text, &link); err != nil {
		return errors.New("Message not found")
	}
	switch kindStr {
	case kindPhoto, kindGIF, kindVideo, kindVoice, kindFile:
		return e.forwardMedia(fromChat, id, toChat)
	case kindSticker:
		if e.knownToFacebook(fromChat, id, toChat) {
			return e.passOn(fromChat, id, toChat)
		}
		return e.forwardMedia(fromChat, id, toChat)
	}
	body := strings.TrimSpace(text)
	if link != "" && !strings.Contains(body, link) {
		if body == "" {
			body = link
		} else {
			body = body + "\n" + link
		}
	}
	if body == "" && (kindStr == kindLink || kindStr == kindPlace || kindStr == kindContact) && e.knownToFacebook(fromChat, id, toChat) {
		return e.passOn(fromChat, id, toChat) // it can't be put together again from what is stored here
	} else if body == "" {
		return fmt.Errorf("Cannot forward %s", strings.ToLower(kindStr))
	}
	return e.say(toChat, body, "", "", marks{Forwarded: e.kindOf(number(toChat)).IsWhatsApp()})
}
