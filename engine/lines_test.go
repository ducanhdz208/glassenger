package engine

import (
	"context"
	"errors"
	"fmt"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/types/events"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/cookies"
	"go.mau.fi/mautrix-meta/pkg/messagix/dgw"
	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
	"go.mau.fi/mautrix-meta/pkg/messagix/types"
)

// Up to 1.4.6 the connection asked for the encrypted line twice at the same moment and got two of them.
func TestOneEncryptedLineAtATime(t *testing.T) {
	e := open(t)
	client := &messagix.Client{}
	e.client = client
	var made atomic.Int32
	e.makeLine = func() *whatsmeow.Client {
		made.Add(1)
		time.Sleep(20 * time.Millisecond) // it takes a moment, and that was the trouble
		return &whatsmeow.Client{}
	}
	var all sync.WaitGroup
	for range 12 {
		all.Go(func() { e.connectSecret(context.Background(), client) })
	}
	all.Wait()
	if made.Load() != 1 {
		t.Fatalf("%d lines were made", made.Load())
	}
	e.secret = nil
	e.connectSecret(context.Background(), &messagix.Client{})
	if made.Load() != 1 {
		t.Error("a connection that was replaced made a line")
	}
	e.barred = true
	e.connectSecret(context.Background(), client)
	if made.Load() != 1 {
		t.Error("Facebook had closed it for good")
	}
}

func TestAReplacedLineComesBack(t *testing.T) {
	was := secretPauses
	secretPauses = []time.Duration{10 * time.Millisecond, time.Hour}
	defer func() { secretPauses = was }()
	e := open(t)
	client, first, second := &messagix.Client{}, whatsmeow.NewClient(e.devices.NewDevice(), nil), whatsmeow.NewClient(e.devices.NewDevice(), nil)
	e.client, e.secret = client, first
	e.now = status{State: StateOnline, Encrypted: true}
	e.makeLine = func() *whatsmeow.Client { return second }

	e.handleSecret(t.Context(), client, second, &events.StreamReplaced{}) // not the one that is used
	if !e.now.Encrypted {
		t.Error("an old line had something to say")
	}
	e.handleSecret(t.Context(), client, first, &events.StreamReplaced{})
	for range 100 {
		if _, now := e.clients(); now == second {
			return
		}
		time.Sleep(10 * time.Millisecond)
	}
	t.Error("the line stayed closed")
}

func TestPausesGrowUntilTheLineHolds(t *testing.T) {
	e, now := open(t), time.Now()
	e.secretSince = now
	last := time.Duration(0)
	for range secretPauses {
		wait := e.nextPause(now.Add(time.Second))
		if wait <= last {
			t.Error("not longer than before", wait, last)
		}
		last = wait
	}
	if e.nextPause(now.Add(time.Second)) != last {
		t.Error("the longest one stays")
	}
	if e.nextPause(now.Add(steady+time.Second)) != secretPauses[0] {
		t.Error("it had held for long")
	}
}

func TestWhatSaysThatNothingCameBack(t *testing.T) {
	for _, err := range []error{fmt.Errorf("%w for init payload", dgw.ErrAckTimeout), whatsmeow.ErrMessageTimedOut, context.DeadlineExceeded, dgw.ErrSocketNotOpen} {
		if !silent(err) {
			t.Error(err)
		}
	}
	for _, err := range []error{nil, errors.New("Facebook refused the message: no"), whatsmeow.ErrServerReturnedError} {
		if silent(err) {
			t.Error("this is an answer:", err)
		}
	}
}

func jarOf(xs string) *cookies.Cookies {
	jar := &cookies.Cookies{Platform: types.Facebook}
	jar.UpdateValues(map[cookies.MetaCookieName]string{cookies.FBCookieCUser: "100", cookies.FBCookieXS: xs, cookies.MetaCookieDatr: "d"})
	return jar
}

func TestTheKeptLineBelongsToOneLogin(t *testing.T) {
	e, jar := open(t), jarOf("one")
	if e.keptLine(jar) != nil {
		t.Error("nothing was kept")
	}
	_ = e.store.setNote(lineNote, loginMark(jar)+` {"Timestamp":"2020-01-01T00:00:00Z", "a": "b c"}`)
	if got := string(e.keptLine(jar)); got != `{"Timestamp":"2020-01-01T00:00:00Z", "a": "b c"}` {
		t.Error(got)
	}
	if e.keptLine(jarOf("two")) != nil {
		t.Error("this is another login")
	}
	// What is too old is thrown away, and the page is loaded as before.
	if done, err := e.resume(t.Context(), jar); done || err != nil {
		t.Error(done, err)
	}
	if e.store.note(lineNote) != "" {
		t.Error("it was kept")
	}
}

func TestAnEncryptedChatIsNotAlwaysBehind(t *testing.T) {
	for _, one := range []struct {
		kind             table.ThreadType
		activity, newest int64
		want             bool
	}{
		{table.ENCRYPTED_OVER_WA_ONE_TO_ONE, 1_700_000_123_456, 1_700_000_123_000, false},
		{table.ENCRYPTED_OVER_WA_ONE_TO_ONE, 1_700_000_190_000, 1_700_000_123_000, true},
		{table.ONE_TO_ONE, 1_700_000_123_456, 1_700_000_123_456, false},
		{table.ONE_TO_ONE, 1_700_000_123_457, 1_700_000_123_456, true},
	} {
		if lacks(one.kind, one.activity, one.newest) != one.want {
			t.Errorf("%+v", one)
		}
	}
}

func TestCatchingUpIsNoHabit(t *testing.T) {
	e, now := open(t), time.Now()
	ask := func(activity int64, behind bool, after time.Duration) bool {
		return e.mayCatchUp(mai, activity, behind, now.Add(after))
	}
	if !ask(10, true, 0) {
		t.Error("something is missing")
	}
	if ask(20, true, time.Second) {
		t.Error("that was only just done")
	}
	if ask(10, true, time.Minute) {
		t.Error("it did not help the last time")
	}
	if !ask(20, true, time.Minute) {
		t.Error("something has happened since")
	}
	if ask(20, false, 2*time.Minute) || !ask(20, false, time.Minute+catchUpEvery) {
		t.Error("now and then it is worth a look")
	}
}

// The open chat is looked after each time its list entry changes. A thing that Facebook counts and Glassenger does not store kept this going.
func TestTheOpenChatIsNotAskedForInALoop(t *testing.T) {
	e := open(t)
	e.take(people())
	var asked atomic.Int32
	e.pretend = func(tasks []socket.Task) (*table.LSTable, error) {
		asked.Add(1)
		return inList(mai, 9000), nil
	}
	e.reads = mai
	e.take(inList(mai, 9000))
	for range 5 {
		e.catchUp(mai)
	}
	if asked.Load() != 1 {
		t.Errorf("asked %d times", asked.Load())
	}
}

func inList(chat, activity int64) *table.LSTable {
	return &table.LSTable{LSDeleteThenInsertThread: []*table.LSDeleteThenInsertThread{{ThreadKey: chat, ThreadType: table.ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: activity}}}
}

func TestAnnouncedNewsAreFetched(t *testing.T) {
	e := open(t)
	e.take(people())
	got := make(chan string, 10)
	e.pretend = func(tasks []socket.Task) (*table.LSTable, error) {
		switch task := tasks[0].(type) {
		case *socket.FetchThreadsTask:
			got <- "list"
			return inList(mai, 9000), nil
		case *socket.CreateThreadTask:
			got <- fmt.Sprint("chat ", task.ThreadFBID)
			return &table.LSTable{LSInsertMessage: []*table.LSInsertMessage{{ThreadKey: mai, MessageId: "mid.$n", SenderId: mai, TimestampMs: 9000, Text: "new"}}}, nil
		}
		return nil, errors.New("not asked for")
	}
	e.fetchAnnounced(t.Context(), "")
	e.fetchAnnounced(t.Context(), "") // both are one question
	for _, want := range []string{"list", "chat 200"} {
		select {
		case one := <-got:
			if one != want {
				t.Error(one, want)
			}
		case <-time.After(3 * time.Second):
			t.Fatal("nobody asked for the", want)
		}
	}
	time.Sleep(100 * time.Millisecond)
	if list := messages(t, e, mai); len(list) != 1 || list[0].Text != "new" {
		t.Errorf("%+v", list)
	}
	if len(got) > 0 {
		t.Error("asked again for", <-got)
	}
}

func TestAPageOfThePastIsStoredInOneGo(t *testing.T) {
	e := open(t)
	e.take(people())
	var list []message
	for i := range 30 {
		list = append(list, message{Chat: mai, ID: fmt.Sprint(i), Sender: mai, TS: int64(1000 + i), Kind: kindText, Text: "old", Past: true})
	}
	if n, err := e.store.putAll(list, table.ENCRYPTED_OVER_WA_ONE_TO_ONE); n != 30 || err != nil {
		t.Fatal(n, err)
	}
	if got := messages(t, e, mai); len(got) != 30 {
		t.Error(len(got))
	}
	if chats(t, e)[0].Unread {
		t.Error("the past is no news")
	}
}

func TestWhatComesOnceIsWrittenForGood(t *testing.T) {
	e := open(t)
	var fast, sure int
	_ = e.store.db.QueryRow(`PRAGMA synchronous`).Scan(&fast)
	_ = e.store.sure.QueryRow(`PRAGMA synchronous`).Scan(&sure)
	if fast != 1 || sure != 2 {
		t.Error(fast, sure)
	}
}

func TestPace(t *testing.T) {
	var p pace
	if p.String() == "" {
		t.Error("silent")
	}
	for i := range 100 {
		p.sent(time.Duration(i) * time.Millisecond)
	}
	p.came(time.Now().Add(-time.Hour))
	p.came(time.Now())
	if len(p.out) != paceOf || len(p.in) != 1 || p.late != 1 || p.received != 2 {
		t.Errorf("%+v", &p)
	}
}
