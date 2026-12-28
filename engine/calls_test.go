package engine

import (
	"slices"
	"testing"
	"time"

	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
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
	if heard := e.listener.(*quiet).heard; slices.Contains(heard, "ring voice200") {
		t.Error("rang for nothing", heard)
	}
	call("started", "200", now, "2", "", 0)
	call("missed", "200", now, "3", "2", 0)
	if heard := e.listener.(*quiet).heard; !slices.Contains(heard, "ring voice200") || !slices.Contains(heard, "ring over200") {
		t.Error(heard)
	}
	call("ended", "100", now.Add(time.Second), "4", "1", 151*time.Second)
	list := messages(t, e, mai)
	if len(list) != 2 || list[0].Text != "Missed voice call" || list[1].Text != "Voice call\n2:31" || !list[1].Mine || list[0].Kind != kindCall {
		t.Errorf("%+v", list)
	}
}
