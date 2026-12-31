package engine

import (
	"context"
	"encoding/json"
	"errors"
	"strconv"
	"strings"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waArmadilloApplication"
	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waMsgApplication"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/methods"
	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// AnswerNote says something to a note of somebody, or reacts to it with one emoji. It goes into the chat with them, together
// with the note. It is sent once: what went wrong is told, and nothing is left in the chat that could be sent again without the note.
func (e *Engine) AnswerNote(person, words string, reaction bool) error {
	id := number(person)
	words = strings.TrimSpace(words)
	var quoted, story string
	var ends int64
	if err := e.store.db.QueryRow(`SELECT note, story, ends FROM glassenger_tray WHERE person = ?`, id).Scan(&quoted, &story, &ends); err != nil || story == "" || words == "" {
		return errors.New("This note can't be answered")
	}
	client, _ := e.clients()
	if client == nil {
		return errors.New("Not connected")
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	kind, _ := e.store.chatType(id)
	if kind == table.UNKNOWN_THREAD_TYPE {
		e.meet(id)
		kind, _ = e.store.chatType(id)
	}
	var err error
	if kind.IsWhatsApp() && !reaction {
		err = e.answerSecret(ctx, id, kind, words, quoted, ends)
	} else {
		err = e.answerOpen(ctx, client, story, words, reaction)
	}
	if err != nil {
		e.log.Err(err).Msg("An answer to a note was not sent")
		return errors.New("That was not sent")
	}
	return nil
}

// answerOpen lets Facebook write the message, as its page does. It comes back over the live connection.
func (e *Engine) answerOpen(ctx context.Context, client *messagix.Client, story, words string, reaction bool) error {
	var done struct {
		Reply json.RawMessage `json:"direct_message_reply"`
	}
	if err := ask(ctx, client, docAnswer, e.noteInput(storyAnswer(story, words, reaction)), &done); err != nil {
		return err
	} else if len(done.Reply) == 0 || string(done.Reply) == "null" {
		return errors.New("not confirmed")
	}
	return nil
}

func storyAnswer(story, words string, reaction bool) map[string]any {
	input := map[string]any{"message": words, "story_id": story, "story_reply_type": "TEXT"}
	if reaction {
		input["story_reply_type"] = "LIGHT_WEIGHT"
		input["lightweight_reaction_actions"] = map[string]any{"offsets": []int{0}, "reaction": words}
	}
	return input
}

func (e *Engine) answerSecret(ctx context.Context, chat int64, kind table.ThreadType, words, quoted string, ends int64) error {
	_, secret := e.clients()
	if secret == nil || !secret.WaitForConnection(15*time.Second) {
		return errors.New("encrypted chats are not connected")
	}
	id := strconv.FormatInt(methods.GenerateEpochID()&^deviceKindBits, 10)
	sent, err := secret.SendFBMessage(ctx, address(chat, kind), secretAnswer(words, quoted, ends), e.lasts(chat), whatsmeow.SendRequestExtra{ID: id})
	if err != nil {
		return err
	}
	e.writing.Lock()
	err = e.store.putMessage(e.answered(chat, id, words, quoted, sent.Timestamp.UnixMilli()), kind)
	e.writing.Unlock()
	if err != nil {
		e.log.Err(err).Msg("Could not store an answer to a note") // it was sent all the same
	}
	e.listener.Changed("messages", strconv.FormatInt(chat, 10))
	e.listener.Changed("chats", "")
	return nil
}

// lasts is what goes along with something said in an encrypted chat: after how long it disappears there.
func (e *Engine) lasts(chat int64) *waMsgApplication.MessageApplication_Metadata {
	about := &waMsgApplication.MessageApplication_Metadata{}
	if set := e.timerOf(chat); set != nil {
		about.Ephemeral = set
	}
	return about
}

func (e *Engine) answered(chat int64, id, words, quoted string, at int64) message {
	return message{Chat: chat, ID: id, Sender: e.store.self.Load(), TS: at, Kind: kindText, Text: words, aside: aside{about: aboutNote, quote: quoted}, marks: marks{Expires: endOf(e.lasts(chat).GetChatEphemeralSetting(), at)}}
}

func secretAnswer(words, quoted string, ends int64) *waArmadilloApplication.Armadillo {
	return &waArmadilloApplication.Armadillo{Payload: &waArmadilloApplication.Armadillo_Payload{Payload: &waArmadilloApplication.Armadillo_Payload_Content{
		Content: &waArmadilloApplication.Armadillo_Content{Content: &waArmadilloApplication.Armadillo_Content_NoteReplyMessage_{
			NoteReplyMessage: &waArmadilloApplication.Armadillo_Content_NoteReplyMessage{
				NoteText: &waCommon.MessageText{Text: proto.String(quoted)}, NoteTimestampMS: proto.Int64(ends),
				NoteReplyContent: &waArmadilloApplication.Armadillo_Content_NoteReplyMessage_TextContent{TextContent: &waCommon.MessageText{Text: proto.String(words)}},
			},
		}},
	}}}
}

// Refresh asks again for the first page of the chats and for the people above them. News come by themselves, so this is for
// somebody who wants to be sure.
func (e *Engine) Refresh() error {
	client, _ := e.clients()
	if client == nil {
		return errors.New("Not connected")
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 25*time.Second)
	defer cancel()
	e.lookNow()
	go e.guard("people", func() {
		ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 60*time.Second)
		defer cancel()
		e.fetchPeople(ctx, client, 20*time.Second)
	})
	if err := client.WaitUntilCanSendMessages(ctx, 10*time.Second); err != nil {
		return errors.New("Not connected")
	}
	var tasks []socket.Task
	for _, group := range []int64{1, 95} {
		// As the library does for the page after the last one it knows, only from the very beginning.
		tasks = append(tasks, &socket.FetchThreadsTask{ParentThreadKey: -1, ReferenceActivityTimestamp: 9999999999999, Cursor: client.GetCursor(group), SyncGroup: int(group)})
	}
	news, err := client.ExecuteTasks(ctx, tasks...)
	if err != nil {
		e.log.Err(err).Msg("Could not refresh the chats")
		return errors.New(plain(err))
	}
	e.take(news)
	e.lock.Lock()
	reading, live := e.reads, e.live
	e.lock.Unlock()
	if live != nil {
		e.ensureSecret(live, client)
	}
	if reading != 0 {
		go e.guard("catch up", func() { e.catchUp(reading) })
	}
	return nil
}
