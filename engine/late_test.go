package engine

import (
	"fmt"
	"strings"
	"sync"
	"testing"
	"time"

	"go.mau.fi/mautrix-meta/pkg/messagix/dgw"
	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

const club = int64(777)

// crowd is Facebook when it has a group in which people write quickly, and answers as it does for those to whom it only announces that something is new.
type crowd struct {
	lock   sync.Mutex
	said   int  // so many messages, one each second
	bodies bool // whether the list comes with the latest message of each chat
	ranged bool // and with the range of it
	fails  int  // so many times the line breaks
	asked  []string
}

func (f *crowd) message(i int) (string, int64) {
	return fmt.Sprintf("mid.$%03d", i), int64(i) * 1000
}

func (f *crowd) page(from, to int) *table.LSTable {
	news := &table.LSTable{}
	low, at := f.message(from)
	high, until := f.message(to)
	news.LSInsertNewMessageRange = []*table.LSInsertNewMessageRange{{ThreadKey: club, MinMessageId: low, MinTimestampMs: at, MaxMessageId: high, MaxTimestampMs: until, HasMoreBefore: from > 1}}
	for i := from; i <= to; i++ {
		id, ts := f.message(i)
		news.LSUpsertMessage = append(news.LSUpsertMessage, &table.LSUpsertMessage{ThreadKey: club, MessageId: id, SenderId: mai, TimestampMs: ts, Text: fmt.Sprint(i)})
	}
	return news
}

func (f *crowd) answers(tasks []socket.Task) (*table.LSTable, error) {
	f.lock.Lock()
	defer f.lock.Unlock()
	switch task := tasks[0].(type) {
	case *socket.FetchThreadsTask:
		f.asked = append(f.asked, "list")
		if f.fails > 0 {
			f.fails--
			return nil, fmt.Errorf("the line: %w", dgw.ErrSocketNotOpen)
		}
		news := &table.LSTable{}
		if f.bodies && f.ranged {
			news = f.page(f.said, f.said)
		} else if f.bodies {
			id, ts := f.message(f.said)
			news.LSInsertMessage = []*table.LSInsertMessage{{ThreadKey: club, MessageId: id, SenderId: mai, TimestampMs: ts, Text: fmt.Sprint(f.said)}}
		}
		news.LSDeleteThenInsertThread = []*table.LSDeleteThenInsertThread{{ThreadKey: club, ThreadType: table.GROUP_THREAD, FolderName: "inbox", LastActivityTimestampMs: int64(f.said) * 1000}}
		return news, nil
	case *socket.CreateThreadTask:
		f.asked = append(f.asked, "chat")
		return f.page(max(1, f.said-19), f.said), nil
	case *socket.FetchMessagesTask:
		f.asked = append(f.asked, "older")
		before := int(task.ReferenceTimestampMs / 1000)
		return f.page(max(1, before-20), before-1), nil
	}
	return nil, errOffline
}

func (f *crowd) says(n int) {
	f.lock.Lock()
	f.said += n
	f.lock.Unlock()
}

func (f *crowd) all() string {
	f.lock.Lock()
	defer f.lock.Unlock()
	var words []string
	for i := 1; i <= f.said; i++ {
		words = append(words, fmt.Sprint(i))
	}
	return strings.Join(words, " ")
}

func spoken(t *testing.T, e *Engine) string {
	var words []string
	for _, m := range messages(t, e, club) {
		words = append(words, m.Text)
	}
	return strings.Join(words, " ")
}

// Up to 1.6.4 some of what was said quickly in a group only came when the person had answered, and then stood above their words.
func TestWhatIsSaidQuicklyInAGroupComesByItself(t *testing.T) {
	for name, f := range map[string]*crowd{
		"with the latest message":         {bodies: true, ranged: true},
		"with the message, without range": {bodies: true},
		"with nothing but the time":       {},
		"over a line that breaks":         {bodies: true, ranged: true, fails: 1},
	} {
		t.Run(name, func(t *testing.T) {
			t.Parallel()
			e := open(t)
			f.said = 5
			e.pretend = f.answers
			e.take(f.page(1, 5))
			e.take(&table.LSTable{LSDeleteThenInsertThread: []*table.LSDeleteThenInsertThread{{ThreadKey: club, ThreadType: table.GROUP_THREAD, FolderName: "inbox", LastActivityTimestampMs: 5000}}})
			e.reads = club // it is open
			f.says(3)      // three at once, of which the list tells one
			e.fetchAnnounced(t.Context(), "")
			time.Sleep(700 * time.Millisecond)
			f.says(2) // and two more a moment later, when it was just asked
			e.fetchAnnounced(t.Context(), "")
			deadline := time.Now().Add(16 * time.Second)
			for spoken(t, e) != f.all() && time.Now().Before(deadline) {
				time.Sleep(50 * time.Millisecond)
			}
			if got := spoken(t, e); got != f.all() {
				t.Errorf("there are %q of %q, asked for %v", got, f.all(), f.asked)
			}
			time.Sleep(2500 * time.Millisecond)
			f.lock.Lock()
			defer f.lock.Unlock()
			if len(f.asked) > 8 {
				t.Error("asked too often", f.asked)
			}
		})
	}
}
