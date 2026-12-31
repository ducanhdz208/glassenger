package engine

import (
	"slices"
	"testing"
	"time"

	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func TestSomebodyIsThereOnlyForAReason(t *testing.T) {
	e := open(t)
	e.take(people())
	now := time.Now().UnixMilli()
	seen := func() int64 {
		for _, c := range chats(t, e) {
			if c.ID == "200" {
				return c.Seen
			}
		}
		return -1
	}
	_ = e.store.putMessage(message{Chat: mai, ID: "1", Sender: me, TS: now - 50, Kind: kindText, Text: "hello?"}, table.ONE_TO_ONE)
	if seen() != 0 {
		t.Error("my own message says nothing about Mai")
	}
	_ = e.store.putMessage(message{Chat: mai, ID: "2", Sender: mai, TS: 5000, Kind: kindText, Text: "hi"}, table.ONE_TO_ONE)
	if seen() != 5000 {
		t.Error("she was there when she wrote", seen())
	}
	e.take(&table.LSTable{LSUpdateReadReceipt: []*table.LSUpdateReadReceipt{{ThreadKey: mai, ContactId: mai, ReadActionTimestampMs: 9000}}})
	if seen() != 9000 {
		t.Error("she was there when she read", seen())
	}
	e.take(&table.LSTable{LSDeleteThenInsertContactPresence: []*table.LSDeleteThenInsertContactPresence{{ContactId: mai, LastActiveTimestampMs: 1_700_000_000}}})
	if seen() != 1_700_000_000_000 {
		t.Error("seconds were taken for thousandths", seen())
	}
	e.take(&table.LSTable{LSDeleteThenInsertContactPresence: []*table.LSDeleteThenInsertContactPresence{{ContactId: mai, Status: 1, ExpirationTimestampMs: now + 1<<40}}})
	if at := seen(); at < now || at > now+longestStay+5000 {
		t.Error("nobody stays for ever", at-now)
	}
}

func TestTypingReachesTheRightChat(t *testing.T) {
	e := open(t)
	e.take(&table.LSTable{LSVerifyHybridThreadExists: []*table.LSVerifyHybridThreadExists{{ThreadKey: 555, ThreadJID: mai}}})
	e.typing(&table.LSTable{LSUpdateTypingIndicator: []*table.LSUpdateTypingIndicator{{ThreadKey: 555, SenderId: mai, IsTyping: true}, {ThreadKey: 555, SenderId: me, IsTyping: true}}})
	jid := func(id string) waTypes.JID { return waTypes.JID{User: id, Server: waTypes.MessengerServer} }
	e.secretPresence(&events.ChatPresence{MessageSource: waTypes.MessageSource{Chat: jid("200"), Sender: jid("200")}, State: waTypes.ChatPresencePaused})
	heard := e.listener.(*quiet).heard
	if !slices.Contains(heard, "typing200 200") || !slices.Contains(heard, "quiet200 200") || slices.Contains(heard, "typing555 200") {
		t.Error(heard)
	}
}
