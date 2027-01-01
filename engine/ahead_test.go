package engine

import (
	"bytes"
	"context"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"slices"
	"strings"
	"sync"
	"testing"
	"time"

	"go.mau.fi/whatsmeow/proto/waConsumerApplication"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// lifter takes uploads, each after a while, and remembers how they came.
type lifter struct {
	lock       sync.Mutex
	began      []string
	now, most  int
	takes      time.Duration
	refuses    string
	finishable chan struct{}
}

func (l *lifter) lift(ctx context.Context, m message) (int64, *waConsumerApplication.ConsumerApplication_Content, error) {
	l.lock.Lock()
	l.began = append(l.began, m.ID)
	l.now++
	l.most = max(l.most, l.now)
	l.lock.Unlock()
	defer func() {
		l.lock.Lock()
		l.now--
		l.lock.Unlock()
	}()
	select {
	case <-time.After(l.takes):
	case <-ctx.Done():
		return 0, nil, ctx.Err()
	}
	if m.ID == l.refuses {
		return 0, nil, errors.New("no")
	}
	return m.Size, nil, nil
}

func photos(count int) (all []message) {
	for i := range count {
		all = append(all, message{Chat: tuan, ID: fmt.Sprint("local:", i), Kind: kindPhoto, details: details{Size: int64(i + 1)}})
	}
	return
}

func TestPicturesAreUploadedBesideEachOther(t *testing.T) {
	e := open(t)
	l := &lifter{takes: 40 * time.Millisecond, refuses: "local:3"}
	e.lift = l.lift
	all := photos(9)
	begun := time.Now()
	e.uploadAhead(all, table.ONE_TO_ONE)
	for i, m := range all {
		err := m.load.wait()
		if (err != nil) != (i == 3) || err == nil && m.load.number != int64(i+1) {
			t.Error(i, m.load.number, err)
		}
		m.load.end()
	}
	if took := time.Since(begun); took > 320*time.Millisecond { // one after the other it would be 360
		t.Error("took", took)
	}
	if l.most != atOnceOpen {
		t.Error(l.most, "at once")
	}
	if len(l.began) != 9 || !slices.Contains(l.began[:2], "local:0") || !slices.Contains(l.began[7:], "local:8") {
		t.Error("the first go first", l.began)
	}
	if said := e.pace.String(); !strings.Contains(said, "uploading 4") && !strings.Contains(said, "uploading 5") {
		t.Error(said)
	}
}

// Facebook takes a moment to look at what it got. Meanwhile the line is free for the next ones.
func TestWhoOnlyWaitsForAnAnswerMakesRoom(t *testing.T) {
	e := open(t)
	got, answer := make(chan int64, 5), make(chan struct{})
	server := httptest.NewUnstartedServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		n, _ := io.Copy(io.Discard, r.Body)
		got <- n
		<-answer
	}))
	server.EnableHTTP2 = true
	server.StartTLS()
	defer server.Close()
	real := carrier
	defer func() { carrier = real }()
	carrier = &http.Client{Transport: watching{sturdy(server.Client().Transport.(*http.Transport).Clone())}}
	e.lift = func(ctx context.Context, m message) (int64, *waConsumerApplication.ConsumerApplication_Content, error) {
		request, _ := http.NewRequestWithContext(ctx, http.MethodPost, server.URL, bytes.NewReader(make([]byte, 100_000)))
		back, err := carrier.Do(request)
		if err == nil {
			err = back.Body.Close()
		}
		return 1, nil, err
	}
	all := photos(5)
	e.uploadAhead(all, table.ENCRYPTED_OVER_WA_ONE_TO_ONE)
	for i := range all {
		select {
		case n := <-got:
			if n != 100_000 {
				t.Error(n, "bytes came")
			}
		case <-time.After(5 * time.Second):
			t.Fatal("only", i, "were sent while the others waited")
		}
	}
	close(answer)
	for _, m := range all {
		if err := m.load.wait(); err != nil {
			t.Error(err)
		}
		m.load.end()
	}
}

func TestWhatIsStoppedGivesItsPlaceToTheNext(t *testing.T) {
	e := open(t)
	l := &lifter{takes: time.Hour}
	e.lift = l.lift
	all := photos(5)
	e.uploadAhead(all, table.ONE_TO_ONE)
	chat := fmt.Sprint(tuan)
	e.Cancel(chat, "local:4") // it had no place yet
	if err := all[4].load.wait(); !errors.Is(err, context.Canceled) {
		t.Error(err)
	}
	e.Cancel(chat, "local:0")
	for range 200 {
		l.lock.Lock()
		next := slices.Contains(l.began, "local:2")
		l.lock.Unlock()
		if next {
			break
		}
		time.Sleep(5 * time.Millisecond)
	}
	if !slices.Contains(l.began, "local:2") || slices.Contains(l.began, "local:4") {
		t.Error(l.began)
	}
	for _, m := range all {
		m.load.end()
	}
}

// On a slow line the last of many waits for long, and that is not its fault.
func TestWaitingInTheQueueTakesNothingOfTheTime(t *testing.T) {
	e := open(t)
	e.lift = (&lifter{takes: 60 * time.Millisecond}).lift
	e.patience = 150 * time.Millisecond
	all := photos(5)
	e.uploadAhead(all, table.ENCRYPTED_OVER_WA_ONE_TO_ONE)
	for i, m := range all {
		if err := m.load.wait(); err != nil {
			t.Error(i, err)
		}
		m.load.end()
	}
}

func TestOnlyWhatHasAFileIsUploaded(t *testing.T) {
	for _, one := range []struct {
		m    message
		kind table.ThreadType
		want bool
	}{
		{message{Kind: kindText}, table.ONE_TO_ONE, false},
		{message{Kind: kindPhoto}, table.ONE_TO_ONE, true},
		{message{Kind: kindPhoto, source: "mid.1"}, table.ONE_TO_ONE, false},                  // Facebook has it
		{message{Kind: kindPhoto, source: "mid.1"}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE, true}, // and does not know what is in it
		{message{Kind: kindSticker, details: details{Name: "369239263222822"}}, table.ONE_TO_ONE, false},
		{message{Kind: kindSticker, details: details{Name: "369239263222822"}}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE, true},
	} {
		if carries(one.m, one.kind) != one.want {
			t.Errorf("%+v", one)
		}
	}
}

func TestPicturesAndWordsHaveQueuesOfTheirOwn(t *testing.T) {
	e := open(t)
	_, done := e.inTurn(-tuan, carryTakes) // a picture that takes long
	wait, texted := e.inTurn(tuan, sendWithin)
	ready := make(chan struct{})
	go func() { wait(); close(ready) }()
	select {
	case <-ready:
	case <-time.After(time.Second):
		t.Error("a text waited for a picture")
	}
	texted()
	second, over := e.inTurn(-tuan, carryTakes)
	after := make(chan struct{})
	go func() { second(); close(after) }()
	select {
	case <-after:
		t.Error("the second pictures went before the first")
	case <-time.After(50 * time.Millisecond):
	}
	done()
	<-after
	over()
}

func TestEveryMessageHasATimeOfItsOwn(t *testing.T) {
	e := open(t)
	last := e.sayAt(4) + 3
	for range 50 {
		at := e.sayAt(1)
		if at <= last {
			t.Fatal(at, last)
		}
		last = at
	}
}

func TestAGiftIsMoved(t *testing.T) {
	e := open(t)
	from := filepath.Join(t.TempDir(), "film")
	if err := os.WriteFile(from, []byte("film"), 0o600); err != nil {
		t.Fatal(err)
	}
	to := e.wholeFile("300", "x")
	if size, err := e.keepGift(from, to); err != nil || size != 4 || !lies(to) || lies(from) {
		t.Error(size, err)
	}
	if _, err := e.keepGift(from, to); err == nil {
		t.Error("there is nothing there any more")
	}
}

func TestPicturesAreOnlyFetchedAheadWhereThatCostsNothing(t *testing.T) {
	e := open(t)
	asked := func(m message) bool {
		e.fetchAhead(m)
		time.Sleep(20 * time.Millisecond)
		_, found := e.opening.Load(e.pictureFile(fmt.Sprint(m.Chat), m.ID))
		return found
	}
	picture := func(id string) message {
		return message{Chat: tuan, ID: id, Sender: tuan, Media: &media{Kind: mediaImage, details: details{Size: 1000}}}
	}
	if asked(picture("1")) {
		t.Error("it may cost something")
	}
	e.SetRoomy(true)
	if !asked(picture("2")) {
		t.Error("nothing was fetched")
	}
	mine, old, large, film := picture("3"), picture("4"), picture("5"), picture("6")
	mine.Sender, old.Past, large.Media.Size, film.Media.Kind = me, true, mostAhead+1, mediaVideo
	for _, m := range []message{mine, old, large, film} {
		if asked(m) {
			t.Error(m.ID, "was fetched")
		}
	}
}
