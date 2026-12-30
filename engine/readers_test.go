package engine

import (
	"encoding/json"
	"testing"
	"time"

	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func readers(t *testing.T, e *Engine, chat string) map[string]Reader {
	t.Helper()
	text, err := e.Readers(chat)
	var list []Reader
	if err != nil || json.Unmarshal([]byte(text), &list) != nil {
		t.Fatal(text, err)
	}
	found := make(map[string]Reader)
	for _, r := range list {
		found[r.ID] = r
	}
	return found
}

func TestWhoHasReadHowFar(t *testing.T) {
	e := open(t)
	e.take(people())
	const group = 900
	say := func(id string, sender, at int64) {
		_ = e.store.putMessage(message{Chat: group, ID: id, Sender: sender, TS: at, Kind: kindText, Text: id}, table.GROUP_THREAD)
	}
	say("1", me, 1000)
	say("2", tuan, 2000)
	say("3", me, 3000)
	e.take(&table.LSTable{
		LSAddParticipantIdToGroupThread: []*table.LSAddParticipantIdToGroupThread{{ThreadKey: group, ContactId: mai, ReadWatermarkTimestampMs: 1000, Nickname: "Captain"}, {ThreadKey: group, ContactId: me, ReadWatermarkTimestampMs: 3000}},
	})
	got := readers(t, e, "900")
	if len(got) != 2 || got["200"].UpTo != 1000 || got["200"].Name != "Captain" || got["300"].UpTo != 2000 {
		t.Errorf("%+v", got)
	}
	e.take(&table.LSTable{LSUpdateReadReceipt: []*table.LSUpdateReadReceipt{{ThreadKey: group, ContactId: mai, ReadWatermarkTimestampMs: 3000, ReadActionTimestampMs: 9000}}})
	e.take(&table.LSTable{LSUpdateReadReceipt: []*table.LSUpdateReadReceipt{{ThreadKey: group, ContactId: mai, ReadWatermarkTimestampMs: 2000}}})
	if got = readers(t, e, "900"); got["200"].UpTo != 3000 {
		t.Error("nobody unreads", got)
	}
}

func TestEncryptedReceipts(t *testing.T) {
	e := open(t)
	jid := waTypes.JID{User: "200", Server: waTypes.MessengerServer}
	_ = e.store.putMessage(message{Chat: mai, ID: "5", Sender: me, TS: 5000, Kind: kindText, Text: "hi"}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE)
	receipt := func(kind waTypes.ReceiptType, sender string, ids ...string) {
		e.secretPresence(&events.Receipt{
			MessageSource: waTypes.MessageSource{Chat: jid, Sender: waTypes.JID{User: sender, Server: waTypes.MessengerServer}}, MessageIDs: ids, Timestamp: time.UnixMilli(9000), Type: kind,
		})
	}
	receipt(waTypes.ReceiptTypeDelivered, "200", "5")
	receipt(waTypes.ReceiptTypeRead, "200", "unknown")
	receipt(waTypes.ReceiptTypeRead, "100", "5")
	if got := readers(t, e, "200"); got["200"].UpTo != 0 || got["200"].Got != 5000 {
		t.Error("it has arrived, and nobody has read it yet", got)
	}
	receipt(waTypes.ReceiptTypeRead, "200", "unknown", "5")
	if got := readers(t, e, "200"); got["200"].UpTo != 5000 {
		t.Error(got)
	}
}
