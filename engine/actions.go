package engine

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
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
	if sender == e.store.self {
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
	var at int64
	err := e.store.db.QueryRow(`SELECT sender, text, kind, state, ts FROM orbit_messages WHERE chat = ? AND id = ?`, chatID, id).Scan(&sender, &before, &kindStr, &state, &at)
	if err != nil || sender != e.store.self || state != stateSent || kindStr != kindText {
		return errors.New("This message can't be edited")
	}
	if before == text {
		return nil
	}
	if time.Since(time.UnixMilli(at)) > editWindow {
		return errors.New("Messages can only be edited for 15 minutes")
	}
	applyLocal := func(val string) error {
		e.writing.Lock()
		defer e.writing.Unlock()
		defer func() {
			e.listener.Changed("messages", chat)
			e.listener.Changed("chats", "")
		}()
		_, err := e.store.db.Exec(`UPDATE orbit_messages SET text = ? WHERE chat = ? AND id = ?`, val, chatID, id)
		return err
	}
	if err := applyLocal(text); err != nil {
		return err
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	kind, _ := e.store.chatType(chatID)
	if kind.IsWhatsApp() && !strings.HasPrefix(id, "mid.") {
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
								TimestampMS: proto.Int64(time.Now().UnixMilli()),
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
	if err != nil || sender != e.store.self || state != stateSent || prevKind == kindUnsent {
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
	e.writing.Lock()
	err = e.store.write(func(tx *sql.Tx) error {
		if _, err := tx.Exec(`DELETE FROM orbit_media WHERE chat = ? AND id = ?`, chatID, id); err != nil {
			return err
		}
		if _, err := tx.Exec(`DELETE FROM orbit_messages WHERE chat = ? AND id LIKE ? || '#%'`, chatID, id); err != nil {
			return err
		}
		_, err := tx.Exec(`UPDATE orbit_messages SET kind = ?, text = '', url = '' WHERE chat = ? AND id = ?`, kindUnsent, chatID, id)
		return err
	})
	e.writing.Unlock()
	e.listener.Changed("messages", chat)
	e.listener.Changed("chats", "")
	return err
}

// DeleteForMe removes a message for the local user (and asks Facebook to remove it for me in open chats).
func (e *Engine) DeleteForMe(chat, id string) error {
	baseID, _, _ := strings.Cut(id, "#")
	chatID := number(chat)
	kind, _ := e.store.chatType(chatID)
	if !kind.IsWhatsApp() || strings.HasPrefix(baseID, "mid.") {
		client, _ := e.clients()
		if client != nil {
			key := chatID
			if kind.IsWhatsApp() {
				_ = e.store.db.QueryRow(`SELECT open_id FROM orbit_chats WHERE id = ?`, chatID).Scan(&key)
			}
			go e.guard("delete-me", func() {
				ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 15*time.Second)
				defer cancel()
				if client.WaitUntilCanSendMessages(ctx, 5*time.Second) == nil {
					_, _ = client.ExecuteTasks(ctx, &socket.DeleteMessageMeOnlyTask{ThreadKey: key, MessageId: baseID})
				}
			})
		}
	}
	e.writing.Lock()
	err := e.store.write(func(tx *sql.Tx) error {
		if _, err := tx.Exec(`DELETE FROM orbit_reactions WHERE chat = ? AND (id = ? OR id = ?)`, chatID, id, baseID); err != nil {
			return err
		}
		if _, err := tx.Exec(`DELETE FROM orbit_media WHERE chat = ? AND id = ?`, chatID, id); err != nil {
			return err
		}
		_, err := tx.Exec(`DELETE FROM orbit_messages WHERE chat = ? AND id = ?`, chatID, id)
		return err
	})
	e.writing.Unlock()
	e.listener.Changed("messages", chat)
	e.listener.Changed("chats", "")
	return err
}

// Forward sends a copy of a message (text, link, or photo) to another chat.
func (e *Engine) Forward(fromChat, id, toChat string) error {
	fromID := number(fromChat)
	var kindStr, text, urlStr, link string
	if err := e.store.db.QueryRow(`SELECT kind, text, url, link FROM orbit_messages WHERE chat = ? AND id = ?`, fromID, id).Scan(&kindStr, &text, &urlStr, &link); err != nil {
		return errors.New("Message not found")
	}
	if kindStr == kindPhoto && urlStr != "" {
		var file string
		var err error
		if strings.HasPrefix(urlStr, secretURL) || strings.HasPrefix(urlStr, detourPath) {
			file, err = e.Media(fromChat, id)
		} else if strings.HasPrefix(urlStr, "file://") {
			file = strings.TrimPrefix(urlStr, "file://")
		} else if strings.HasPrefix(urlStr, "https://") {
			file, err = e.downloadTempPhoto(urlStr)
			if err == nil {
				defer os.Remove(file)
			}
		}
		if err != nil || file == "" {
			return errors.New("Could not prepare photo to forward")
		}
		if err := e.SendPictures(toChat, file, ""); err != nil {
			return err
		}
		if strings.TrimSpace(text) != "" {
			return e.Send(toChat, text)
		}
		return nil
	}
	body := strings.TrimSpace(text)
	if link != "" && !strings.Contains(body, link) {
		if body == "" {
			body = link
		} else {
			body = body + "\n" + link
		}
	}
	if body == "" {
		return fmt.Errorf("Cannot forward %s", strings.ToLower(kindStr))
	}
	return e.Send(toChat, body)
}

func (e *Engine) downloadTempPhoto(rawURL string) (string, error) {
	client, _ := e.clients()
	if client == nil {
		return "", errors.New("not connected")
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, rawURL, nil)
	if err != nil {
		return "", err
	}
	resp, err := client.GetHTTP().HTTP.Do(req)
	if err != nil {
		return "", err
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return "", fmt.Errorf("status %d", resp.StatusCode)
	}
	data, err := io.ReadAll(io.LimitReader(resp.Body, 25<<20))
	if err != nil {
		return "", err
	}
	tmp, err := os.CreateTemp("", "orbit-fwd-*.jpg")
	if err != nil {
		return "", err
	}
	name := tmp.Name()
	if _, err := tmp.Write(data); err != nil {
		_ = tmp.Close()
		_ = os.Remove(name)
		return "", err
	}
	return name, tmp.Close()
}
