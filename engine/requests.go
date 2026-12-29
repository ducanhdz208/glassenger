package engine

import (
	"context"
	"strconv"
	"time"

	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// Chats that lie beside the list: requests of people one does not know, spam, and what was archived. Facebook sends none of them by
// itself, so they are asked for: when somebody looks at them, and the requests a few times a day, so that the list can say how many.

const (
	asideRequests = "requests"
	asideSpam     = "spam"
	asideArchived = "archived"

	requestsEvery = day / 4
)

// Under which keys Messenger's own page keeps these lists. The archive is in its script (LSMoveThreadToArchivedFolder); the others are
// known from Hermes, another free client. Each chat also says itself which folder it is in, and that is what counts here.
const keyArchived = -10

var asideKeys = map[string][]int64{asideRequests: {-28, -12}, asideSpam: {-2}, asideArchived: {keyArchived}}

type asideList struct{ key, group int64 }

// FetchAside asks for a list, or with more for its next page. The chats arrive like any others, some of them a moment later.
func (e *Engine) FetchAside(which string, more bool) error {
	client, _ := e.clients()
	var tasks []socket.Task
	for _, group := range []int64{1, 95} {
		for _, key := range asideKeys[which] {
			task := &socket.FetchThreadsTask{ParentThreadKey: key, ReferenceActivityTimestamp: 9999999999999, SyncGroup: int(group)}
			if more {
				reached, ok := e.reached.Load(asideList{key, group})
				if !ok || !reached.(*table.LSUpsertSyncGroupThreadsRange).HasMoreBefore {
					continue
				}
				last := reached.(*table.LSUpsertSyncGroupThreadsRange)
				task.ReferenceThreadKey, task.ReferenceActivityTimestamp = last.MinThreadKey, last.MinLastActivityTimestampMS
			}
			if client != nil && group == 1 {
				task.Cursor = client.GetCursor(group)
			}
			tasks = append(tasks, task)
		}
	}
	if len(tasks) == 0 {
		return nil
	}
	answer, err := e.once("a list beside the chats", tasks...)
	if err == nil {
		e.keepRanges(answer)
	}
	return err
}

// keepRanges remembers how far the lists beside the chats were read. The library knows only one list, the chats themselves, and would
// go on with one of these when it is asked for more chats, so it must not see them.
func (e *Engine) keepRanges(news *table.LSTable) {
	var rest []*table.LSUpsertSyncGroupThreadsRange
	for _, r := range news.LSUpsertSyncGroupThreadsRange {
		if list := (asideList{r.ParentThreadKey, r.SyncGroup}); isAsideKey(r.ParentThreadKey) {
			e.reached.Store(list, r)
		} else {
			rest = append(rest, r)
		}
	}
	news.LSUpsertSyncGroupThreadsRange = rest
}

func isAsideKey(key int64) bool {
	for _, keys := range asideKeys {
		for _, one := range keys {
			if one == key {
				return true
			}
		}
	}
	return false
}

// countRequests looks for new requests now and then, some time after somebody has opened the app.
func (e *Engine) countRequests(ctx context.Context) {
	select {
	case <-ctx.Done():
		return
	case <-time.After(15 * time.Second):
	}
	if last := number(e.store.note("requests asked")); e.isAway() || time.Now().UnixMilli()-last < requestsEvery {
		return
	}
	if e.FetchAside(asideRequests, false) == nil {
		_ = e.store.setNote("requests asked", strconv.FormatInt(time.Now().UnixMilli(), 10))
	}
}

// isRequest is true for a chat with somebody whom one has not let in yet. They must not learn that one has looked.
func (s *archive) isRequest(chat int64) bool {
	var folder string
	_ = s.db.QueryRow(`SELECT folder FROM orbit_chats WHERE id = ?`, chat).Scan(&folder)
	return asideOf(folder) == asideRequests || asideOf(folder) == asideSpam
}

// Accept lets somebody in: the chat moves to the others.
func (e *Engine) Accept(chat string) error {
	id := number(chat)
	key, group, err := e.place(id)
	if err != nil {
		return err
	}
	if _, err = e.once("accepting a request", &socket.AcceptMessageRequestTask{ThreadKey: key, SyncGroup: group}); err != nil {
		return err
	}
	return e.here(id, `UPDATE orbit_chats SET folder = 'inbox' WHERE id = ?`, id)
}

// letIn accepts a request because it is being answered. If that fails the answer is tried all the same, and says itself how it went.
func (e *Engine) letIn(chat int64) {
	if e.store.isRequest(chat) {
		_ = e.Accept(strconv.FormatInt(chat, 10))
	}
}
