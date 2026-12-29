package engine

import (
	"context"
	"errors"
	"fmt"
	"os"
	"strconv"
	"strings"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"go.mau.fi/whatsmeow/proto/waMsgApplication"
	waTypes "go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/methods"
	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// The bits of an ID that tell Facebook what kind of device sent an encrypted message. Zero is the web.
const deviceKindBits = 0x1f << 17

// Send puts a text into a chat. It appears there at once, and its state tells how the sending went.
func (e *Engine) Send(chat, text string) error {
	return e.SendWith(chat, text, "", "")
}

// SendWith sends a text message with an optional reply target and JSON mentions array.
func (e *Engine) SendWith(chat, text, replyToID, mentionsJSON string) error {
	text = strings.TrimSpace(text)
	if text == "" {
		return nil
	}
	replyToID, _, _ = strings.Cut(replyToID, "#")
	id := number(chat)
	kind := e.kindOf(id)
	m := e.outgoing(id, kind, time.Now().UnixMilli())
	m.Kind, m.Text, m.ReplyID, m.mentionsJSON = kindText, text, replyToID, mentionsJSON
	e.writing.Lock()
	err := e.store.putMessage(m, kind)
	e.writing.Unlock()
	if err != nil {
		return fmt.Errorf("could not store the message: %w", err)
	}
	e.listener.Changed("messages", chat)
	e.listener.Changed("chats", "")
	go e.guard("sending", func() { e.deliver(m, kind) })
	return nil
}

// Again sends a message that failed. It keeps its ID, so it can't arrive twice.
func (e *Engine) Again(chat, id string) error {
	m := message{Chat: number(chat), ID: id, Sender: e.store.self, State: stateSending}
	err := e.store.db.QueryRow(`SELECT kind, text, otid, width, height, reply_id FROM orbit_messages WHERE chat = ? AND id = ? AND state = ?`, m.Chat, id, stateFailed).Scan(&m.Kind, &m.Text, &m.OTID, &m.Width, &m.Height, &m.ReplyID)
	if err != nil {
		return errors.New("nothing to send again")
	}
	if err = e.store.settle(m.Chat, id, "", 0, stateSending); err != nil {
		return err
	}
	e.listener.Changed("messages", chat)
	kind, _ := e.store.chatType(m.Chat)
	go e.guard("sending", func() { e.deliver(m, kind) })
	return nil
}

// meet asks what kind of chat there is with somebody who was not in the list, because an encrypted one must not get open messages.
func (e *Engine) meet(id int64) {
	client, _ := e.clients()
	if client == nil {
		return
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 15*time.Second)
	defer cancel()
	news, err := client.ExecuteTasks(ctx, &socket.CreateThreadTask{ThreadFBID: id, SyncGroup: 1})
	if err != nil {
		e.log.Err(err).Msg("Could not ask about a chat")
		return
	}
	e.take(news)
}

func (e *Engine) deliver(m message, kind table.ThreadType) {
	patience := 45 * time.Second
	if m.Kind == kindPhoto {
		patience = 3 * time.Minute
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), patience)
	defer cancel()
	newID, at, err := "", int64(0), error(nil)
	if kind.IsWhatsApp() {
		at, err = e.deliverSecret(ctx, m, kind)
	} else {
		newID, err = e.deliverOpen(ctx, m, kind)
		if err == nil {
			at, _ = methods.ParseMessageID(newID)
			if m.Kind == kindPhoto { // it is looked for under its new name now
				chat := strconv.FormatInt(m.Chat, 10)
				_ = os.Link(e.pictureFile(chat, m.ID), e.pictureFile(chat, newID))
			}
		}
	}
	state := stateSent
	if err != nil {
		e.log.Err(err).Msg("A message was not sent")
		state = stateFailed
	}
	e.writing.Lock()
	err = e.store.settle(m.Chat, m.ID, newID, at, state)
	e.writing.Unlock()
	if err != nil {
		e.log.Err(err).Msg("Could not store how the sending went")
	}
	e.listener.Changed("messages", strconv.FormatInt(m.Chat, 10))
}

func (e *Engine) waitClient(ctx context.Context, limit time.Duration) *messagix.Client {
	deadline := time.Now().Add(limit)
	for {
		e.lock.Lock()
		client, state := e.client, e.now.State
		e.lock.Unlock()
		if client != nil {
			return client
		}
		if (state != StateConnecting && state != StateOnline) || time.Now().After(deadline) {
			return nil
		}
		select {
		case <-ctx.Done():
			return nil
		case <-time.After(150 * time.Millisecond):
		}
	}
}

func (e *Engine) waitSecret(ctx context.Context, limit time.Duration) *whatsmeow.Client {
	deadline := time.Now().Add(limit)
	for {
		e.lock.Lock()
		secret, state, trouble := e.secret, e.now.State, e.now.Trouble
		e.lock.Unlock()
		if secret != nil {
			return secret
		}
		if (state != StateConnecting && state != StateOnline) || trouble != "" || time.Now().After(deadline) {
			return nil
		}
		select {
		case <-ctx.Done():
			return nil
		case <-time.After(150 * time.Millisecond):
		}
	}
}

func (e *Engine) deliverOpen(ctx context.Context, m message, kind table.ThreadType) (string, error) {
	client := e.waitClient(ctx, 12*time.Second)
	if client == nil {
		return "", errors.New("not connected")
	}
	if err := client.WaitUntilCanSendMessages(ctx, 15*time.Second); err != nil {
		return "", err
	}
	syncGroup := int64(1)
	if inCommunity(kind) {
		syncGroup = 104
	}
	task := &socket.SendMessageTask{
		ThreadId:         m.Chat,
		Otid:             number(m.OTID),
		Source:           table.MESSENGER_INBOX_IN_THREAD,
		InitiatingSource: table.FACEBOOK_INBOX,
		SendType:         table.TEXT,
		SyncGroup:        syncGroup,
		Text:             m.Text,
	}
	if m.ReplyID != "" {
		var replySender int64
		_ = e.store.db.QueryRow(`SELECT sender FROM orbit_messages WHERE chat = ? AND id = ?`, m.Chat, m.ReplyID).Scan(&replySender)
		task.ReplyMetaData = &socket.ReplyMetaData{
			ReplyMessageId:  m.ReplyID,
			ReplySourceType: 1,
			ReplyType:       0,
			ReplySender:     replySender,
		}
	}
	if m.mentionsJSON != "" {
		openMentions, _, _ := buildMentions(m.Text, m.mentionsJSON, m.Chat)
		if len(openMentions) > 0 {
			task.MentionData = openMentions.ToData()
		}
	}
	if m.Kind == kindPhoto {
		picture, err := e.uploadOpen(ctx, client, m)
		if err != nil {
			return "", err
		}
		task.SendType, task.AttachmentFBIds = table.MEDIA, []int64{picture}
	}
	answer, err := client.ExecuteTasks(ctx, task,
		&socket.ThreadMarkReadTask{ThreadId: m.Chat, LastReadWatermarkTs: time.Now().UnixMilli(), SyncGroup: syncGroup},
	)
	if err != nil {
		return "", err
	}
	return sentID(answer, m.OTID)
}

// sentID finds the ID that Facebook gave to the message with this otid.
func sentID(answer *table.LSTable, otid string) (string, error) {
	for _, done := range answer.LSReplaceOptimsiticMessage {
		if done.OfflineThreadingId == otid {
			return done.MessageId, nil
		}
	}
	for _, inserted := range answer.LSInsertMessage {
		if inserted.OfflineThreadingId == otid && inserted.MessageId != "" {
			return inserted.MessageId, nil
		}
	}
	for _, failed := range answer.LSMarkOptimisticMessageFailed {
		return "", fmt.Errorf("Facebook refused the message: %s", failed.Message)
	}
	for _, failed := range answer.LSHandleFailedTask {
		return "", fmt.Errorf("Facebook refused the message: %s", failed.Message)
	}
	return "", errors.New("Facebook did not confirm the message")
}

func (e *Engine) deliverSecret(ctx context.Context, m message, kind table.ThreadType) (int64, error) {
	secret := e.waitSecret(ctx, 12*time.Second)
	if secret == nil || !secret.WaitForConnection(15*time.Second) {
		return 0, errors.New("encrypted chats are not connected")
	}
	wireText := m.Text
	var mentionedJIDs []string
	if m.mentionsJSON != "" {
		_, waText, jids := buildMentions(m.Text, m.mentionsJSON, m.Chat)
		wireText, mentionedJIDs = waText, jids
	}
	said := &waConsumerApplication.ConsumerApplication_Content{
		Content: &waConsumerApplication.ConsumerApplication_Content_MessageText{
			MessageText: &waCommon.MessageText{Text: proto.String(wireText), MentionedJID: mentionedJIDs},
		},
	}
	if m.Kind == kindPhoto {
		var err error
		if said, err = e.uploadSecret(ctx, secret, m); err != nil {
			return 0, err
		}
	}
	content := &waConsumerApplication.ConsumerApplication{
		Payload: &waConsumerApplication.ConsumerApplication_Payload{
			Payload: &waConsumerApplication.ConsumerApplication_Payload_Content{
				Content: said,
			},
		},
	}
	meta := &waMsgApplication.MessageApplication_Metadata{}
	if m.ReplyID != "" {
		var replySender int64
		_ = e.store.db.QueryRow(`SELECT sender FROM orbit_messages WHERE chat = ? AND id = ?`, m.Chat, m.ReplyID).Scan(&replySender)
		participant := ""
		if replySender > 0 {
			participant = waTypes.JID{User: strconv.FormatInt(replySender, 10), Server: waTypes.MessengerServer}.String()
		}
		meta.QuotedMessage = &waMsgApplication.MessageApplication_Metadata_QuotedMessage{
			StanzaID:    proto.String(m.ReplyID),
			Participant: proto.String(participant),
		}
	}
	answer, err := secret.SendFBMessage(ctx, address(m.Chat, kind), content, meta,
		whatsmeow.SendRequestExtra{ID: m.ID})
	if err != nil {
		return 0, err
	}
	return answer.Timestamp.UnixMilli(), nil
}

// Seen marks a chat as read, here and for the others in it.
func (e *Engine) Seen(chat string) {
	id := number(chat)
	go e.guard("faces", func() { e.fetchFaces(id) })
	go e.guard("cards", func() { e.lookAgain(id) })
	e.nowReading(id)
	kind, fbKey := e.store.chatType(id)
	unread := make(map[waTypes.JID][]waTypes.MessageID)
	var latest int64
	rows, err := e.store.db.Query(`
		SELECT m.id, m.sender, m.ts FROM orbit_messages m JOIN orbit_chats c ON c.id = m.chat
		WHERE m.chat = ? AND m.ts > c.read_to AND m.sender <> ? ORDER BY m.ts`, id, e.store.self)
	if err != nil {
		return
	}
	for rows.Next() {
		var message string
		var sender int64
		if rows.Scan(&message, &sender, &latest) == nil {
			var from waTypes.JID // stays empty between two people
			if kind == table.ENCRYPTED_OVER_WA_GROUP {
				from = waTypes.JID{User: strconv.FormatInt(sender, 10), Server: waTypes.MessengerServer}
			}
			unread[from] = append(unread[from], message)
		}
	}
	_ = rows.Close()
	if latest == 0 {
		_ = e.store.db.QueryRow(`SELECT activity FROM orbit_chats WHERE id = ? AND activity > read_to`, id).Scan(&latest)
	}
	if latest == 0 {
		return
	}
	e.writing.Lock()
	err = e.store.markRead(id, latest)
	e.writing.Unlock()
	if err != nil {
		return
	}
	e.listener.Changed("chats", "")
	go e.guard("reading", func() { e.tellSeen(id, fbKey, latest, kind, unread) })
}

func (e *Engine) tellSeen(chat, fbKey, latest int64, kind table.ThreadType, unread map[waTypes.JID][]waTypes.MessageID) {
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	client, secret := e.clients()
	key, group := chat, int64(1)
	if kind.IsWhatsApp() {
		key, group = fbKey, 95
		if secret != nil {
			for sender, ids := range unread {
				if err := secret.MarkRead(ctx, ids, time.Now(), address(chat, kind), sender); err != nil {
					e.log.Err(err).Msg("Could not mark encrypted messages as read")
				}
			}
		}
	}
	if client == nil || key == 0 || client.WaitUntilCanSendMessages(ctx, 15*time.Second) != nil {
		return
	}
	// Encrypted messages carry whole seconds, Facebook's own list counts in thousandths.
	if kind.IsWhatsApp() && latest%1000 == 0 {
		latest += 999
	}
	if _, err := client.ExecuteTasks(ctx, &socket.ThreadMarkReadTask{ThreadId: key, LastReadWatermarkTs: latest, SyncGroup: group}); err != nil {
		e.log.Err(err).Msg("Could not mark a chat as read")
	}
}

// Older asks for what came before the oldest stored message. It arrives like any other news.
func (e *Engine) Older(chat string) error {
	id := number(chat)
	defer func() { go e.guard("faces", func() { e.fetchFaces(id) }) }()
	kind, _ := e.store.chatType(id)
	client, _ := e.clients()
	if client == nil {
		return errors.New("Not connected")
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	thread := id
	if kind.IsWhatsApp() {
		more, err := e.olderSecret(ctx, client, id, kind, 40)
		if err != nil || more {
			return err
		}
		// Before the chat was encrypted, the same people had a normal one.
		if _ = e.store.db.QueryRow(`SELECT open_id FROM orbit_chats WHERE id = ?`, id).Scan(&thread); thread == 0 {
			return errors.New(Beginning)
		}
	}
	var oldest string
	var ts int64
	_ = e.store.db.QueryRow(`SELECT id, ts FROM orbit_messages WHERE chat = ? AND id LIKE 'mid.%' ORDER BY ts, id LIMIT 1`, id).Scan(&oldest, &ts)
	var task socket.Task = &socket.FetchMessagesTask{
		ThreadKey: thread, ReferenceTimestampMs: ts, ReferenceMessageId: oldest, SyncGroup: 1, Cursor: client.GetCursor(1),
	}
	if oldest == "" {
		task = &socket.CreateThreadTask{ThreadFBID: thread, SyncGroup: 1}
	}
	news, err := client.ExecuteTasks(ctx, task)
	if err != nil {
		return errors.New(plain(err))
	}
	var before, after int
	count := `SELECT count(*) FROM orbit_messages WHERE chat = ?`
	_ = e.store.db.QueryRow(count, id).Scan(&before)
	e.take(news)
	for _, page := range news.LSInsertNewMessageRange {
		if page.ThreadKey == thread && !page.HasMoreBefore {
			if _ = e.store.db.QueryRow(count, id).Scan(&after); after == before {
				return errors.New(Beginning)
			}
		}
	}
	return nil
}

// More asks for the next page of the chat list.
func (e *Engine) More() error {
	client, _ := e.clients()
	if client == nil {
		return errors.New("Not connected")
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	for _, group := range []int64{1, 95} {
		_, news, err := client.FetchMoreThreads(ctx, group)
		if err != nil {
			return errors.New(plain(err))
		} else if news != nil {
			e.take(news)
		}
	}
	return nil
}
