package engine

import (
	"bufio"
	"context"
	"errors"
	"fmt"
	"net"
	"strings"
	"sync"
	"testing"
	"time"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func active(t *testing.T, e *Engine, chat int64) bool {
	t.Helper()
	for _, c := range chats(t, e) {
		if c.ID == fmt.Sprint(chat) {
			return c.Seen > time.Now().UnixMilli()
		}
	}
	t.Fatal("no such chat")
	return false
}

func TestWhoIsThere(t *testing.T) {
	e := open(t)
	e.take(people())
	const group = 900
	_ = e.store.putMessage(message{Chat: mai, ID: "1", Sender: me, TS: 50, Kind: kindText, Text: "hello?"}, table.ONE_TO_ONE)
	_ = e.store.putMessage(message{Chat: group, ID: "2", Sender: me, TS: 60, Kind: kindText, Text: "all?"}, table.GROUP_THREAD)
	e.take(&table.LSTable{LSAddParticipantIdToGroupThread: []*table.LSAddParticipantIdToGroupThread{{ThreadKey: group, ContactId: me}, {ThreadKey: group, ContactId: tuan}}})
	say := func(news string) {
		if _, _, _, err := e.takePresence([]byte(news)); err != nil {
			t.Fatal(err)
		}
	}
	say(`{"list_type":"full","list":[{"u":200,"p":2,"c":10},{"u":"100","p":2},{"u":300,"p":0,"l":1700000000}]}`)
	if !active(t, e, mai) || active(t, e, group) {
		t.Error("only Mai is there")
	}
	say(`{"list_type":"inc","list":[{"u":300,"p":2}]}`)
	if !active(t, e, mai) || !active(t, e, group) {
		t.Error("now Tuan is there as well, and the group with him")
	}
	say(`{"list_type":"inc","list":[{"u":200,"p":0,"l":1700000000}]}`)
	if active(t, e, mai) {
		t.Error("Mai has left")
	}
	for _, c := range chats(t, e) {
		if c.ID == "200" && c.Seen != 1_700_000_000_000 {
			t.Error("it is known when she left", c.Seen)
		}
	}
	e.presentAt = e.presentAt.Add(-4 * time.Minute)
	if !active(t, e, group) {
		t.Error("between two looks people stay where they are")
	}
	e.presentAt = e.presentAt.Add(-2 * time.Minute)
	was := e.presentAt.UnixMilli()
	if active(t, e, group) {
		t.Error("when nobody could be asked for long, nobody is known to be there")
	}
	var seen int64
	if _ = e.store.db.QueryRow(`SELECT seen FROM glassenger_people WHERE id = ?`, tuan).Scan(&seen); seen != was {
		t.Error("he was there at the last look, and that is all that is known", seen-was)
	}
	if _, _, _, err := e.takePresence([]byte("?")); err == nil {
		t.Error("nonsense was accepted")
	}
}

// facebook answers a greeting with a code, and tells about Mai if that is zero.
func facebook(t *testing.T, line net.Conn, code byte) {
	in := bufio.NewReader(line)
	kind, body, err := readPacket(in)
	if name, rest, ok := cutText(body); err != nil || kind != 0x10 || !ok || name != "MQIsdp" || rest[0] != 3 {
		t.Error("strange greeting", err, body)
	}
	_, _ = line.Write([]byte{0x20, 2, 0, code})
	if code != 0 {
		return
	}
	if kind, body, _ = readPacket(in); kind != 0x82 || !strings.Contains(string(body), presenceTopic) {
		t.Error("did not subscribe")
	}
	_, _, _ = readPacket(in)
	news := `{"list_type":"full","list":[{"u":200,"p":2}],"padding":"` + strings.Repeat("-", 300) + `"}`
	_, _ = line.Write([]byte{0x90, 3, 0, 1, 0})
	_, _ = line.Write(packet(0x30, text("/something_else"), []byte("{}")))
	_, _ = line.Write(packet(0x32, text(presenceTopic), []byte{7, 8}, []byte(news)))
	if kind, body, _ = readPacket(in); kind != 0x40 || string(body) != "\x07\x08" {
		t.Error("the news was not acknowledged", kind, body)
	}
	if kind, _, _ = readPacket(in); kind != 0xE0 {
		t.Error("did not hang up", kind)
	}
	_ = line.Close()
}

func TestListening(t *testing.T) {
	for code, welcome := range map[byte]bool{0: true, 5: false} {
		e := open(t)
		here, there := net.Pipe()
		go facebook(t, there, code)
		err := e.converse(here, hello(me, 1, "device"))
		if (err == nil) != welcome || errors.Is(err, errNotWelcome) == welcome {
			t.Error(code, err)
		}
		if welcome != e.present[mai] {
			t.Error("Mai", e.present)
		}
	}
}

func TestTheLoginOnlyGoesToFacebook(t *testing.T) {
	for where, fine := range map[string]bool{
		"": true, "wss://edge-chat.facebook.com/chat?region=prn": true, "ws://edge-chat.facebook.com/chat": false,
		"wss://facebook.com.example.org/chat": false, "wss://evilfacebook.com/chat": false,
	} {
		address, err := presenceAddress(where, 5, "d")
		if (err == nil) != fine {
			t.Error(where, address, err)
		}
		if strings.Contains(where, "region") && !(strings.Contains(address, "region=prn") && strings.Contains(address, "sid=5")) {
			t.Error(address)
		}
	}
}

func TestNobodyLooksActiveWhileTheAppIsClosed(t *testing.T) {
	e := open(t)
	e.client, e.live = &messagix.Client{}, context.Background()
	stopped := false
	e.unwatch = func() { stopped = true }
	e.Look(true) // as it was
	if stopped || e.isAway() {
		t.Error("nothing has changed")
	}
	e.client = nil // so that nothing is sent in this test
	e.Look(false)
	if !e.isAway() {
		t.Error("still there")
	}
	e.client, e.away = &messagix.Client{}, true
	func() { defer func() { _ = recover() }(); e.showUp() }()
	if !stopped || e.unwatch != nil {
		t.Error("still listening")
	}
}

func TestTheLastWordIsThatNobodyLooks(t *testing.T) {
	e := open(t)
	var told []table.AppState
	first, goOn := make(chan struct{}), make(chan struct{})
	tell := func(wait bool) func(socket.Task) (*table.LSTable, error) {
		return func(task socket.Task) (*table.LSTable, error) {
			if wait { // on a slow line
				close(first)
				<-goOn
			}
			told = append(told, task.(*socket.ReportAppStateTask).AppState)
			return nil, nil
		}
	}
	var both sync.WaitGroup
	both.Go(func() { _, _, _ = e.appState(tell(true)) })
	<-first
	e.lock.Lock()
	e.away = true
	e.lock.Unlock()
	both.Go(func() { _, _, _ = e.appState(tell(false)) })
	time.Sleep(20 * time.Millisecond) // long enough to overtake, if it could
	close(goOn)
	both.Wait()
	if len(told) != 2 || told[1] != table.BACKGROUND {
		t.Error("others still see the person as active:", told)
	}
}

func TestAChatIsReadForTheWholeSecond(t *testing.T) {
	for at, want := range map[int64]int64{5000: 5999, 5001: 5999, 5998: 5999, 0: 0} { // the second one of two in one second is 5001
		if got := wholeSecond(table.ENCRYPTED_OVER_WA_ONE_TO_ONE, at); got != want {
			t.Error(at, got, want)
		}
	}
	if got := wholeSecond(table.ONE_TO_ONE, 5001); got != 5001 {
		t.Error("a normal chat counts in thousandths", got)
	}
}
