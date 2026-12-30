package engine

import (
	"encoding/base64"
	"strings"
	"testing"

	waBinary "go.mau.fi/whatsmeow/binary"
	"go.mau.fi/whatsmeow/types/events"
)

func TestTheJournalTellsNothingThatOpensACall(t *testing.T) {
	inner := `{"room_id":"1234567890123","Linh":"secret-word","token":"c2VjcmV0LXdvcmQ="}`
	for _, data := range []string{inner, base64.StdEncoding.EncodeToString([]byte(inner)), "ROOM:secret-word", "secret\x00word", "1234567890123", ""} {
		said := makings(&events.FBCallEvent{EventType: "started", ServerInfoData: data, Data: &waBinary.Node{Attrs: waBinary.Attrs{"jid": "1234567890123", "call_type": "voice"}}})
		for _, word := range []string{"secret", "1234567890123", "Linh", "c2VjcmV0", "ROOM"} {
			if strings.Contains(said, word) {
				t.Errorf("%q tells %q", said, word)
			}
		}
		if !strings.Contains(said, "call_type jid") {
			t.Error(said)
		}
	}
	if said := shape(base64.StdEncoding.EncodeToString([]byte(inner)), 3); !strings.Contains(said, "base64 of") || !strings.Contains(said, "room_id (13 long, a number)") {
		t.Error("too little to go on with:", said)
	}
	if said := shape("\x0a\x03abc\x10\x05", 3); !strings.Contains(said, "protobuf with 1:2/4 2:0/1") {
		t.Error(said)
	}
}
