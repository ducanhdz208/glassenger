package engine

import (
	"encoding/base64"
	"encoding/binary"
	"strings"
	"testing"

	waBinary "go.mau.fi/whatsmeow/binary"
	"go.mau.fi/whatsmeow/types/events"
)

// about writes down servers as Facebook does.
func about(parts ...string) string {
	return base64.StdEncoding.EncodeToString([]byte(strings.Join(parts, "") + "\x00"))
}

func TestTheRoomOfACallIsRead(t *testing.T) {
	number := string(binary.AppendUvarint(nil, 1234567890123456*2))
	older := about("\x18\x03abc", "\x18\x15ROOM:1234567890123456", "\x18\x10abcdefghijklmnop")
	newer := about("\x18\x03abc", "\x28\x10abcdefghijklmnop", "\x16"+number)
	if len(newer) != 44 {
		t.Error("the owner's journal has 44, and this", len(newer))
	}
	for name, data := range map[string]string{"by name": older, "by number": newer, "without the padding": strings.TrimRight(older, "="), "number written out": about("\x18\x03abc", "\x06\x08"+number)} {
		if got := room(data); got != "1234567890123456" {
			t.Errorf("%s: %q", name, got)
		}
		if got := wayIn(data); got != "\n1234567890123456 "+data {
			t.Errorf("%s: %q", name, got)
		}
	}
	for name, data := range map[string]string{
		"nothing": "", "no base64": "R0FO+x/A!", "a word": "R0FO+x/A", "cut off": base64.StdEncoding.EncodeToString([]byte("\x18\x03abc\x28\x10abc")),
		"without its end": base64.StdEncoding.EncodeToString([]byte("\x18\x03abc\x36" + number)), "more after its end": about("\x18\x03abc\x36"+number, "\x00\x01"),
		"another name": about("\x18\x03abc", "\x18\x08ROOM:1/2"), "below nothing": about("\x46\x07"), "no room": about("\x18\x03abc"), "a list": about("\x19\x03abc"),
	} {
		if got := room(data); got != "" || wayIn(data) != "" {
			t.Errorf("%s: %q", name, got)
		}
	}
}

func TestTheJournalTellsNothingThatOpensACall(t *testing.T) {
	inner := `{"room_id":"1234567890123","Linh":"secret-word","token":"c2VjcmV0LXdvcmQ="}`
	number := string(binary.AppendUvarint(nil, 1234567890123*2))
	for _, data := range []string{about("\x28\x06secret\x18\x12ROOM:1234567890123", "\x26"+number), about("\x38\x06secret\x16" + number), inner, base64.StdEncoding.EncodeToString([]byte(inner)), "ROOM:secret-word", "secret\x00word", "1234567890123", ""} {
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
