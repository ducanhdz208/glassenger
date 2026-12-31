package engine

import (
	"context"
	"time"

	waTypes "go.mau.fi/whatsmeow/types"

	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// Types lets the others in a chat see that one is typing, or that one has stopped. They forget it by themselves after some seconds, so
// the app says it again while it goes on. It is never worth waiting for: what does not get through at once is left out.
func (e *Engine) Types(chat string, on bool) { e.atIt(chat, on, waTypes.ChatPresenceMediaText) }

// Recording is Types for somebody who speaks a voice message. Only encrypted chats know the difference; in the others it looks like typing.
func (e *Engine) Recording(chat string, on bool) { e.atIt(chat, on, waTypes.ChatPresenceMediaAudio) }

func (e *Engine) atIt(chat string, on bool, media waTypes.ChatPresenceMedia) {
	e.guard("typing", func() {
		id := number(chat)
		kind, _ := e.store.chatType(id)
		if !e.showsTyping(id, kind) {
			return
		}
		ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 5*time.Second)
		defer cancel()
		client, secret := e.clients()
		var err error
		if kind.IsWhatsApp() {
			if secret == nil || !secret.IsConnected() {
				return
			}
			state := waTypes.ChatPresencePaused
			if on {
				state = waTypes.ChatPresenceComposing
			}
			err = secret.SendChatPresence(ctx, address(id, kind), state, media)
		} else if client != nil {
			err = client.ExecuteStatelessTask(ctx, typingTask(id, kind, on))
		}
		if err != nil {
			e.log.Warn().Err(err).Msg("Typing was not told")
		}
	})
}

// showsTyping is false for who does not want to be seen as active, and wherever it would tell a stranger that somebody is there.
func (e *Engine) showsTyping(chat int64, kind table.ThreadType) bool {
	e.lock.Lock()
	unseen := e.hidden || e.away || e.now.State != StateOnline
	e.lock.Unlock()
	return !unseen && chat != e.store.self.Load() && kind != table.UNKNOWN_THREAD_TYPE && !inCommunity(kind) && !e.store.isRequest(chat)
}

// typingTask is what Messenger's own page sends, see HandleMatrixTyping in mautrix-meta.
func typingTask(chat int64, kind table.ThreadType, on bool) *socket.UpdatePresenceTask {
	task := &socket.UpdatePresenceTask{ThreadKey: chat, SyncGroup: 1, ThreadType: int64(kind)}
	if !kind.IsOneToOne() {
		task.IsGroupThread = 1
	}
	if on {
		task.IsTyping = 1
	}
	return task
}
