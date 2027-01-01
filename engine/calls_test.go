package engine

import (
	"fmt"
	"slices"
	"strconv"
	"strings"
	"testing"
	"time"

	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func TestACallRingsOnceAndIsWrittenDown(t *testing.T) {
	e := open(t)
	jid := func(id string) waTypes.JID { return waTypes.JID{User: id, Server: waTypes.MessengerServer} }
	call := func(kind, caller string, at time.Time, id, parent string, lasted time.Duration) {
		e.takeCall(&events.FBCallEvent{ID: id, ParentID: parent, Chat: jid("200"), Actor: jid(caller), Timestamp: at, CallType: "voice", EventType: kind, Duration: lasted})
	}
	now := time.Now()
	call("started", "200", now.Add(-time.Hour), "0", "", 0) // long over
	call("started", "100", now, "1", "", 0)                 // from here, or from the other phone
	rang := func(what string) bool {
		return slices.ContainsFunc(e.listener.(*quiet).heard, func(word string) bool { return strings.HasPrefix(word, what) })
	}
	if rang("ring voice") || !rang(fmt.Sprintf("ring mine200 %d 1", now.UnixMilli())) {
		t.Error("rang for nothing", e.listener.(*quiet).heard)
	}
	call("started", "200", now, "2", "", 0)
	call("missed", "200", now.Add(time.Second), "3", "2", 0)
	// Both name the same call, and each its own time.
	if !rang(fmt.Sprintf("ring voice200 %d 2", now.UnixMilli())) || !rang(fmt.Sprintf("ring missed200 %d 2", now.UnixMilli()+1000)) || rang("ring over") {
		t.Error(e.listener.(*quiet).heard)
	}
	call("ended", "100", now.Add(2*time.Second), "4", "1", 151*time.Second)
	if !rang(fmt.Sprintf("ring over200 %d 1", now.UnixMilli()+2000)) {
		t.Error(e.listener.(*quiet).heard)
	}
	list := messages(t, e, mai)
	if len(list) != 2 || list[0].Text != "Missed voice call" || list[1].Text != "Voice call\n2:31" || !list[1].Mine || list[0].Kind != kindCall {
		t.Errorf("%+v", list)
	}
}

func TestACallThatIsDeliveredAgainDoesNotRingAgain(t *testing.T) {
	e := open(t)
	jid := func(id string) waTypes.JID { return waTypes.JID{User: id, Server: waTypes.MessengerServer} }
	begin := time.Now().Add(-10 * time.Second)
	call := func(kind, id, parent string, after int) {
		if !e.takeCall(&events.FBCallEvent{ID: id, ParentID: parent, Chat: jid("200"), Actor: jid("200"), Timestamp: begin.Add(time.Duration(after) * time.Second), CallType: "voice", EventType: kind}) {
			t.Error("it would come again and again")
		}
	}
	rings := func() (n int) {
		for _, word := range e.listener.(*quiet).heard {
			if strings.HasPrefix(word, "ring voice") {
				n++
			}
		}
		return
	}
	call("started", "1", "", 0)
	call("started", "1", "", 0) // it was turned down meanwhile
	if rings() != 1 {
		t.Error("rang", rings(), "times")
	}
	call("missed", "3", "2", 2)
	call("started", "2", "", 1) // it comes after its own end
	call("Mai has joined", "9", "", 3)
	if rings() != 1 {
		t.Error("rang", rings(), "times")
	}
	call("started", "4", "", 4)
	if rings() != 2 {
		t.Error("the next call has to ring", rings())
	}
	call("ended", "5", "4", 5)
	call("started", "4", "", 6)
	if rings() != 3 {
		t.Error("a new call rings, even if its name was used before", rings())
	}
}

func TestAWrongClockIsKnownAsThat(t *testing.T) {
	for _, off := range []time.Duration{0, 90 * time.Second, -4 * time.Minute, 26 * time.Hour, -50 * time.Hour} {
		for _, phone := range []time.Time{time.UnixMilli(1_798_655_000_000), time.UnixMilli(1_798_655_000_000).Add(80 * time.Hour)} {
			session := strconv.FormatInt(phone.Add(off).Add(3*24*time.Hour).UnixMilli()%(7*24*time.Hour).Milliseconds(), 10)
			if got := ahead(session, phone); got != off {
				t.Error(off, "is taken for", got)
			}
		}
	}
	if ahead("", time.Now()) != 0 {
		t.Error("nothing is known")
	}
}

func TestTheLogHoldsNoNames(t *testing.T) {
	for kind, want := range map[string]string{"accepted_elsewhere": "accepted_elsewhere", "Mai has joined": "of no known form", "100012345": "of no known form", "": "of no known form"} {
		if got := kindOfCall(kind); got != want {
			t.Errorf("%q became %q", kind, got)
		}
	}
}

func TestARingTellsItsRoom(t *testing.T) {
	e := open(t)
	now := time.Now()
	servers := about("\x18\x03abc", "\x18\x08ROOM:123")
	for id, caller := range map[string]string{"1": "100", "2": "200"} {
		e.takeCall(&events.FBCallEvent{ID: id, Chat: waTypes.JID{User: "200", Server: waTypes.MessengerServer}, Actor: waTypes.JID{User: caller, Server: waTypes.MessengerServer}, Timestamp: now, CallType: "video", EventType: "started", ServerInfoData: servers})
	}
	heard := e.listener.(*quiet).heard
	if !slices.Contains(heard, fmt.Sprintf("ring video200 %d 2\n123 %s", now.UnixMilli(), servers)) || !slices.Contains(heard, fmt.Sprintf("ring mine200 %d 1", now.UnixMilli())) {
		t.Error(heard)
	}
}

func TestACallThatNeverGotOutIsWrittenDownHere(t *testing.T) {
	e := open(t)
	jid := func(id string) waTypes.JID { return waTypes.JID{User: id, Server: waTypes.MessengerServer} }
	now := time.Now()
	list := func() (all []Called) {
		all, err := e.store.calls(50)
		if err != nil {
			t.Fatal(err)
		}
		return
	}
	if e.CallFailed("200", false, now.UnixMilli()) == nil || len(list()) != 0 {
		t.Error("nothing is known of that chat, and none is made up")
	}
	// The next try gets through, and Messenger sends its card for that one.
	e.takeCall(&events.FBCallEvent{ID: "2", ParentID: "1", Chat: jid("200"), Actor: jid("100"), Timestamp: now.Add(30 * time.Second), CallType: "voice", EventType: "ended", Duration: 5 * time.Second})
	if err := e.CallFailed("200", true, now.UnixMilli()); err != nil {
		t.Fatal(err)
	}
	all := list()
	if len(all) != 2 || !all[1].Failed || !all[1].Mine || !all[1].Video || all[1].Missed || all[1].TS != now.UnixMilli() || all[0].Failed {
		t.Errorf("%+v", all)
	}
	if err := e.store.putMessage(message{Chat: mai, ID: "card", Sender: me, TS: now.UnixMilli() + 2, Kind: kindCall, Text: "Video call"}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE); err != nil {
		t.Fatal(err)
	}
	if all = list(); len(all) != 2 || !all[1].Failed {
		t.Errorf("the card belongs to the call that got through: %+v", all)
	}
	if said := messages(t, e, mai); len(said) != 3 || !slices.ContainsFunc(said, func(m Message) bool { return m.Text == "Video call\nCould not connect" && m.Mine }) {
		t.Errorf("%+v", said)
	}
}
