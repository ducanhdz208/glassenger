package engine

import (
	"context"
	"errors"
	"fmt"
	"regexp"
	"strconv"
	"strings"
	"time"

	"go.mau.fi/whatsmeow"
	armadillo "go.mau.fi/whatsmeow/proto"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"go.mau.fi/whatsmeow/proto/waMsgApplication"
	waTypes "go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"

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
	return e.say(chat, text, replyToID, mentionsJSON, marks{})
}

// SendEmoji sends an emoji that was held for a while, from 1 to 3 in size. In an encrypted chat there is no way to say how large it is,
// so there only Glassenger shows it like that.
func (e *Engine) SendEmoji(chat, emoji string, size int, replyToID string) error {
	return e.say(chat, emoji, replyToID, "", marks{Big: min(max(size, 0), 3)})
}

func (e *Engine) say(chat, text, replyToID, mentionsJSON string, beside marks) error {
	text = strings.TrimSpace(text)
	if text == "" {
		return nil
	}
	replyToID, _, _ = strings.Cut(replyToID, "#")
	id := number(chat)
	kind := e.kindOf(id)
	m := e.outgoing(id, kind, e.sayAt(1))
	m.Kind, m.Text, m.ReplyID, m.mentionsJSON = kindText, text, replyToID, mentionsJSON
	m.Changed, m.Forwarded, m.Big = false, beside.Forwarded, beside.Big
	refused := tooLong(text)
	if refused != nil {
		m.State = stateFailed // it stays in the chat, or what was written would be gone
	}
	e.writing.Lock()
	err := e.store.putMessage(m, kind)
	e.writing.Unlock()
	if err != nil {
		return fmt.Errorf("could not store the message: %w", err)
	}
	e.listener.Changed("messages", chat)
	e.listener.Changed("chats", "")
	if refused != nil {
		return refused
	}
	wait, done := e.inTurn(id, sendWithin)
	go e.guard("sending", func() {
		defer done()
		wait()
		e.deliver(m, kind)
	})
	return nil
}

// inTurn keeps what is written quickly in the order in which it was written. Each text goes out by itself, and after a break all of them
// would start at the same moment. Nobody waits for longer than most: the one before may be stuck. Pictures have a queue of their own, by the
// number of the chat with a minus: no text has to wait for them.
func (e *Engine) inTurn(chat int64, most time.Duration) (wait, done func()) {
	mine := make(chan struct{})
	e.lock.Lock()
	defer e.lock.Unlock()
	if e.turns == nil {
		e.turns = make(map[int64]chan struct{})
	}
	before := e.turns[chat]
	e.turns[chat] = mine
	return func() {
			if before == nil {
				return
			}
			select {
			case <-before:
			case <-time.After(most):
			}
		}, func() {
			close(mine)
			e.lock.Lock()
			defer e.lock.Unlock()
			if e.turns[chat] == mine {
				delete(e.turns, chat)
			}
		}
}

// Again sends a message that failed. It keeps its ID, so it can't arrive twice.
func (e *Engine) Again(chat, id string) error {
	m := message{Chat: number(chat), ID: id, Sender: e.store.self.Load(), State: stateSending}
	err := e.store.db.QueryRow(`SELECT kind, text, url, link, otid, width, height, reply_id, ts, forwarded > 0, big, source, mentions FROM glassenger_messages WHERE chat = ? AND id = ? AND state = ?`, m.Chat, id, stateFailed).
		Scan(&m.Kind, &m.Text, &m.URL, &m.Link, &m.OTID, &m.Width, &m.Height, &m.ReplyID, &m.TS, &m.Forwarded, &m.Big, &m.source, &m.mentionsJSON)
	if err == nil {
		m.details, err = e.store.detailsOf(m.Chat, id)
	}
	if err != nil {
		return errors.New("nothing to send again")
	}
	if err = tooLong(m.Text); err != nil {
		return err
	}
	if err = e.store.settle(m.Chat, id, "", 0, stateSending); err != nil {
		return err
	}
	e.listener.Changed("messages", chat)
	e.listener.Changed("chats", "")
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

const answerIn = 10 * time.Second // an encrypted message that nobody confirms for so long went into a dead line

var sendWithin = time.Minute // a text, with the time that a phone needs to find its network again

func (e *Engine) deliver(m message, kind table.ThreadType) {
	begun := time.Now()
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), sendWithin)
	if carries(m, kind) {
		if m.load == nil { // sent once more
			one := []message{m}
			e.uploadAhead(one, kind)
			m = one[0]
		}
		defer m.load.end()
	}
	newID, at, err := "", int64(0), error(nil)
	if m.load != nil {
		cancel()
		err = m.load.wait()
		ctx, cancel = context.WithTimeout(m.load.ctx, sendWithin)
	}
	defer cancel()
	e.letIn(m.Chat)
	if err == nil && kind.IsWhatsApp() {
		at, err = e.deliverSecret(ctx, m, kind)
	} else if err == nil {
		newID, err = e.deliverOpen(ctx, m, kind)
		if err == nil {
			at, _ = methods.ParseMessageID(newID)
			e.settled(m, newID)
		}
	}
	state := stateSent
	if err != nil {
		e.log.Err(err).Msg("A message was not sent")
		state = stateFailed
	} else if m.Kind == kindText {
		e.pace.sent(time.Since(begun))
	}
	e.writing.Lock()
	err = e.store.settle(m.Chat, m.ID, newID, at, state)
	e.writing.Unlock()
	if err != nil {
		e.log.Err(err).Msg("Could not store how the sending went")
	}
	e.listener.Changed("messages", strconv.FormatInt(m.Chat, 10))
	e.listener.Changed("chats", "") // it shows how far the latest message has come
}

func (e *Engine) deliverOpen(ctx context.Context, m message, kind table.ThreadType) (string, error) {
	client := e.clientUp(ctx)
	if client == nil {
		return "", errors.New("not connected")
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
	if m.Kind == kindText {
		task.HotEmojiSize = int32(m.Big)
	}
	if m.ReplyID != "" {
		var replySender int64
		_ = e.store.db.QueryRow(`SELECT sender FROM glassenger_messages WHERE chat = ? AND id = ?`, m.Chat, m.ReplyID).Scan(&replySender)
		task.ReplyMetaData = &socket.ReplyMetaData{
			ReplyMessageId:  m.ReplyID,
			ReplySourceType: 1,
			ReplyType:       0,
			ReplySender:     replySender,
		}
	}
	if hasLink(task.Text) {
		task.TextHasLinks = 1
	}
	if m.mentionsJSON != "" {
		openMentions, _, _ := buildMentions(m.Text, m.mentionsJSON, m.Chat)
		if len(openMentions) > 0 {
			task.MentionData = openMentions.ToData()
		}
	}
	if m.source != "" { // Facebook has it, and only needs to be told which one it is
		task.SendType, task.ForwardedMsgId, task.Text = table.FORWARD, m.source, ""
	} else if number := stickerNumber(m); number > 0 {
		task.SendType, task.StickerId, task.Text = table.STICKER, number, ""
	} else if m.Kind != kindText {
		task.SendType, task.AttachmentFBIds = table.MEDIA, []int64{m.load.number}
		if m.Kind == kindFile && m.Text == m.Name { // the name is no words
			task.Text = ""
		}
	}
	tasks := []socket.Task{task}
	if !e.discreet.Load() {
		tasks = append(tasks, &socket.ThreadMarkReadTask{ThreadId: m.Chat, LastReadWatermarkTs: time.Now().UnixMilli(), SyncGroup: syncGroup})
	}
	answer, err := client.ExecuteTasks(ctx, tasks...)
	if silent(err) && ctx.Err() == nil {
		// The line is dead. Facebook knows the message by its number, so it can't arrive twice.
		client.ForceReconnect()
		pause(ctx, 300*time.Millisecond)
		if client = e.clientUp(ctx); client == nil {
			return "", err
		}
		answer, err = client.ExecuteTasks(ctx, tasks...)
	}
	if err != nil {
		return "", err
	}
	return sentID(answer, m.OTID)
}

var linked = regexp.MustCompile(`(?i)\bhttps?://\S|\bwww\.\S`)

// hasLink tells Facebook to look for links in a message, as its own apps do.
func hasLink(text string) bool { return linked.MatchString(text) }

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
	secret := e.secretUp(ctx)
	if secret == nil {
		return 0, errNoSecretLine
	}
	said := &waConsumerApplication.ConsumerApplication_Content{
		Content: &waConsumerApplication.ConsumerApplication_Content_MessageText{MessageText: secretText(m.Text, m.mentionsJSON)},
	}
	if m.load != nil {
		said = m.load.content
	}
	var content armadillo.RealMessageApplicationSub = &waConsumerApplication.ConsumerApplication{
		Payload: &waConsumerApplication.ConsumerApplication_Payload{
			Payload: &waConsumerApplication.ConsumerApplication_Payload_Content{
				Content: said,
			},
		},
	}
	if latitude, longitude, ok := coordinates(m.Link); ok && m.Kind == kindPlace {
		content = placeCard(m.Text, latitude, longitude)
	}
	meta := e.lasts(m.Chat)
	if m.Forwarded {
		meta.IsForwarded, meta.ForwardingScore = proto.Bool(true), proto.Uint32(1)
	}
	if m.ReplyID != "" {
		var replySender int64
		_ = e.store.db.QueryRow(`SELECT sender FROM glassenger_messages WHERE chat = ? AND id = ?`, m.Chat, m.ReplyID).Scan(&replySender)
		participant := ""
		if replySender > 0 {
			participant = waTypes.JID{User: strconv.FormatInt(replySender, 10), Server: waTypes.MessengerServer}.String()
		}
		meta.QuotedMessage = &waMsgApplication.MessageApplication_Metadata_QuotedMessage{
			StanzaID:    proto.String(m.ReplyID),
			RemoteJID:   proto.String(address(m.Chat, kind).String()),
			Participant: proto.String(participant),
		}
	}
	answer, err := secret.SendFBMessage(ctx, address(m.Chat, kind), content, meta, whatsmeow.SendRequestExtra{ID: m.ID, Timeout: answerIn})
	if silent(err) && ctx.Err() == nil { // the same here
		e.redial(secret)
		if secret = e.secretUp(ctx); secret == nil {
			return 0, err
		}
		answer, err = secret.SendFBMessage(ctx, address(m.Chat, kind), content, meta, whatsmeow.SendRequestExtra{ID: m.ID, Timeout: 2 * answerIn})
	}
	if err != nil {
		return 0, err
	}
	return answer.Timestamp.UnixMilli(), nil
}

func (e *Engine) tellSeen(chat, fbKey, latest int64, kind table.ThreadType, unread map[waTypes.JID][]waTypes.MessageID) {
	if e.store.isRequest(chat) {
		return // whoever asks to be let in does not learn that somebody has looked
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	client, secret := e.clients()
	key, group := chat, int64(1)
	discreet, how := e.discreet.Load(), []waTypes.ReceiptType(nil)
	if discreet {
		how = append(how, waTypes.ReceiptTypeReadSelf) // goes to the other devices of the person, and to nobody else
	}
	if kind.IsWhatsApp() {
		key, group = fbKey, 95
		if secret != nil {
			for sender, ids := range unread {
				if err := secret.MarkRead(ctx, ids, time.Now(), address(chat, kind), sender, how...); err != nil {
					e.log.Err(err).Msg("Could not mark encrypted messages as read")
				}
			}
		}
	}
	// Facebook's own list of an encrypted chat is only there for the person. In the others it tells everybody.
	if client == nil || key == 0 || discreet && !kind.IsWhatsApp() || client.WaitUntilCanSendMessages(ctx, 15*time.Second) != nil {
		return
	}
	latest = wholeSecond(kind, latest)
	if _, err := client.ExecuteTasks(ctx, &socket.ThreadMarkReadTask{ThreadId: key, LastReadWatermarkTs: latest, SyncGroup: group}); err != nil {
		e.log.Err(err).Msg("Could not mark a chat as read")
		return
	}
	e.toldFacebook(chat, latest)
}

// wholeSecond is up to where Facebook is told that a chat was read. Encrypted messages carry whole seconds, and those of one second are only
// set apart here, see moment. Facebook's own list counts in thousandths, and would keep the chat unread for the rest of the second.
func wholeSecond(kind table.ThreadType, at int64) int64 {
	if kind.IsWhatsApp() && at > 0 {
		return at - at%1000 + 999
	}
	return at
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
	count := `SELECT count(*) FROM glassenger_messages WHERE chat = ?`
	if kind.IsWhatsApp() {
		// Before the chat was encrypted, the same people had a normal one.
		_ = e.store.db.QueryRow(`SELECT open_id FROM glassenger_chats WHERE id = ?`, id).Scan(&thread)
		more, err := untilNew(func() (bool, error) { return e.olderSecret(ctx, client, id, kind, 40) }, func() (all int) {
			_ = e.store.db.QueryRow(count, id).Scan(&all)
			return
		})
		if err != nil && (thread == 0 || !errors.Is(err, errRefusedOne)) || more {
			return err
		}
		if thread == 0 {
			return errors.New(Beginning)
		}
	}
	var oldest string
	var ts int64
	_ = e.store.db.QueryRow(`SELECT id, ts FROM glassenger_messages WHERE chat = ? AND id LIKE 'mid.%' ORDER BY ts, id LIMIT 1`, id).Scan(&oldest, &ts)
	oldest, _, _ = strings.Cut(oldest, "#")
	group := int64(1)
	if inCommunity(kind) {
		group = 104
	}
	var task socket.Task = &socket.FetchMessagesTask{
		ThreadKey: thread, ReferenceTimestampMs: ts, ReferenceMessageId: oldest, SyncGroup: group, Cursor: client.GetCursor(group),
	}
	if oldest == "" {
		task = &socket.CreateThreadTask{ThreadFBID: thread, SyncGroup: int(group)}
	}
	news, err := client.ExecuteTasks(ctx, task)
	if err != nil {
		return errors.New(plain(err))
	}
	var before, after int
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

// untilNew asks for the next page until one has brought something. The backup is read from now on backwards, so that its first pages may only
// hold what has arrived here already, and whoever scrolls up would believe that this was all.
func untilNew(page func() (bool, error), stored func() int) (more bool, err error) {
	had := stored()
	for range 5 {
		if more, err = page(); err != nil || !more || stored() > had {
			break
		}
	}
	return more, err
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
