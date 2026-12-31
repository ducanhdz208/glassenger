package engine

import (
	"context"
	"strconv"
	"time"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// Chats of a community. Facebook does not send what is said there by itself: it only answers when somebody opens such a chat.

const communityEvery = 45 * time.Second

// thumbs are the stickers behind the button with the thumb, in its three sizes.
var thumbs = map[int64]bool{369239263222822: true, 369239343222814: true, 369239383222810: true}

// communityChat is a kind that the library has no name for. It was seen in the folder of communities, where it is either the community itself,
// with chats of its own below it, or a chat like the others.
const communityChat table.ThreadType = 27

// communityTypes are those that inCommunity knows, for the database. COMMUNITY_SUB_THREAD (26) is a chat that was begun beside another one.
const communityTypes = `(18, 21, 23, 26, 27, 152)`

func inCommunity(kind table.ThreadType) bool {
	switch kind {
	case table.COMMUNITY_GROUP, table.COMMUNITY_PRIVATE_HIDDEN_JOINED_THREAD, table.COMMUNITY_BROADCAST_JOINED_THREAD, table.COMMUNITY_SUB_THREAD, communityChat,
		table.DISCOVERABLE_PUBLIC_BROADCAST_CHAT:
		return true
	}
	return false
}

// ask for what was said in a community chat, but not more often than every communityEvery.
func (e *Engine) openCommunity(ctx context.Context, client *messagix.Client, chat int64) {
	if last, ok := e.visited.Load(chat); ok && time.Since(last.(time.Time)) < communityEvery {
		return
	}
	e.visited.Store(chat, time.Now())
	task := &socket.ReportThreadViewOpenTask{ThreadKey: chat, IsStale: true}
	var at int64
	_ = e.store.db.QueryRow(`SELECT sync_seq, sync_at FROM glassenger_chats WHERE id = ?`, chat).Scan(&task.ClientSeqID, &at)
	if at > 0 {
		task.ClientLastSyncTimestampMs = &at
	}
	news, err := client.ExecuteTasks(ctx, task)
	if err != nil {
		e.log.Err(err).Msg("Could not look into a community chat")
		return
	}
	e.take(news)
}

// communityChats are the latest chats of communities. A community itself has nothing said in it, and is not among them.
func (s *archive) communityChats(most int) (chats []int64) {
	rows, err := s.db.Query(`SELECT id FROM glassenger_chats c WHERE type IN `+communityTypes+` AND activity > 0
		AND NOT (type = ?1 AND EXISTS (SELECT 1 FROM glassenger_chats child WHERE child.parent = c.id)) ORDER BY activity DESC LIMIT ?2`, int64(communityChat), most)
	if err != nil {
		return nil
	}
	defer rows.Close()
	for rows.Next() {
		var id int64
		if rows.Scan(&id) == nil {
			chats = append(chats, id)
		}
	}
	return chats
}

// lookIn keeps the community chat fresh that somebody is reading.
func (e *Engine) lookIn(ctx context.Context, client *messagix.Client) {
	chats := e.store.communityChats(12)
	for _, chat := range chats { // once each, so that the list says what is new
		select {
		case <-ctx.Done():
			return
		case <-time.After(700 * time.Millisecond):
			e.openCommunity(ctx, client, chat)
		}
	}
	for {
		select {
		case <-ctx.Done():
			return
		case <-time.After(communityEvery + time.Second):
		}
		e.lock.Lock()
		chat, since := e.reads, e.readsSince
		e.lock.Unlock()
		if chat != 0 && time.Since(since) < 10*time.Minute {
			if kind, _ := e.store.chatType(chat); inCommunity(kind) {
				e.openCommunity(ctx, client, chat)
			}
		}
	}
}

// nowReading remembers the chat that was looked at last.
func (e *Engine) nowReading(chat int64) {
	e.lock.Lock()
	e.reads, e.readsSince = chat, time.Now()
	e.lock.Unlock()
	kind, _ := e.store.chatType(chat)
	client, _ := e.clients()
	if client == nil || !inCommunity(kind) {
		return
	}
	go e.guard("community", func() {
		ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
		defer cancel()
		e.openCommunity(ctx, client, chat)
		e.listener.Changed("messages", strconv.FormatInt(chat, 10))
	})
}
