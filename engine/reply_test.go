package engine

import (
	"fmt"
	"testing"

	"go.mau.fi/whatsmeow/proto/waArmadilloBackupCommon"
	"go.mau.fi/whatsmeow/proto/waArmadilloBackupMessage"
	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waMsgApplication"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/securehistory"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func TestReplyURLAndKindFromParentAndFallback(t *testing.T) {
	e := open(t)
	e.take(people())

	// Parent photo message exists in SQLite with a normal URL.
	if err := e.store.putMessage(message{Chat: mai, ID: "mid.p1", Sender: mai, TS: 1000, Kind: kindPhoto, URL: "https://cdn.example/p1.jpg"}, table.ONE_TO_ONE); err != nil {
		t.Fatal(err)
	}
	// Reply referencing parent in SQLite.
	if err := e.store.putMessage(message{Chat: mai, ID: "mid.r1", Sender: me, TS: 2000, Kind: kindText, Text: "nice", ReplyID: "mid.p1"}, table.ONE_TO_ONE); err != nil {
		t.Fatal(err)
	}
	// Parent with a detour URL.
	if err := e.store.putMessage(message{Chat: mai, ID: "mid.p2", Sender: mai, TS: 3000, Kind: kindPhoto, URL: detourPath + "?id=2"}, table.ONE_TO_ONE); err != nil {
		t.Fatal(err)
	}
	if err := e.store.putMessage(message{Chat: mai, ID: "mid.r2", Sender: me, TS: 4000, Kind: kindText, Text: "wow", ReplyID: "mid.p2"}, table.ONE_TO_ONE); err != nil {
		t.Fatal(err)
	}
	// Reply whose parent is NOT in SQLite, carrying its own fallback reply_url via LSTable.
	e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{
		{
			ThreadKey:             mai,
			MessageId:             "mid.r3",
			SenderId:              mai,
			TimestampMs:           5000,
			Text:                  "reply to missing parent",
			ReplySourceId:         "mid.missing",
			ReplySourceTypeV2:     table.ReplySourceTypeMessage,
			ReplyMediaUrlFallback: detourPath + "?id=3",
		},
		// What is answered is not here, or has other words by now.
		{ThreadKey: mai, MessageId: "mid.r4", SenderId: mai, TimestampMs: 6000, Text: "yes", ReplySourceId: "mid.far", ReplyMessageText: "are you there?"},
		{ThreadKey: mai, MessageId: "mid.r5", SenderId: mai, TimestampMs: 7000, Text: "what?", ReplySourceId: "mid.r4", ReplyMessageText: "yse"},
	}})

	list := messages(t, e, mai)
	byID := make(map[string]Message, len(list))
	for _, m := range list {
		byID[m.ID] = m
	}

	if got := byID["mid.r1"]; got.ReplyURL != "https://cdn.example/p1.jpg" || got.ReplyKind != kindPhoto {
		t.Errorf("parent reply: got url=%q kind=%q", got.ReplyURL, got.ReplyKind)
	}
	if got := byID["mid.r2"]; got.ReplyURL != secretURL+"mid.p2" || got.ReplyKind != kindPhoto {
		t.Errorf("detour parent reply: got url=%q kind=%q", got.ReplyURL, got.ReplyKind)
	}
	if got := byID["mid.r4"]; got.ReplyText != "are you there?" {
		t.Errorf("the words of what is not here: %q", got.ReplyText)
	}
	if got := byID["mid.r5"]; got.ReplyText != "yes" {
		t.Errorf("old words of what is here: %q", got.ReplyText)
	}
	if got := byID["mid.r3"]; got.ReplyURL != secretURL+"mid.r3"+replyMark {
		t.Errorf("fallback detour reply: got url=%q want %q", got.ReplyURL, secretURL+"mid.r3"+replyMark)
	}
}

func TestFromArchivePreservesQuotedReplyID(t *testing.T) {
	app := content(words("answering you"))
	inner, err := proto.Marshal(app)
	if err != nil {
		t.Fatal(err)
	}
	outer, err := proto.Marshal(&waMsgApplication.MessageApplication{
		Metadata: &waMsgApplication.MessageApplication_Metadata{
			QuotedMessage: &waMsgApplication.MessageApplication_Metadata_QuotedMessage{
				StanzaID: proto.String("quoted-42"),
			},
		},
		Payload: &waMsgApplication.MessageApplication_Payload{
			Content: &waMsgApplication.MessageApplication_Payload_SubProtocol{
				SubProtocol: &waMsgApplication.MessageApplication_SubProtocolPayload{
					SubProtocol: &waMsgApplication.MessageApplication_SubProtocolPayload_ConsumerMessage{
						ConsumerMessage: &waCommon.SubProtocol{Payload: inner, Version: proto.Int32(1)},
					},
				},
			},
		},
	})
	if err != nil {
		t.Fatal(err)
	}
	old := &securehistory.DecryptedMessage{
		Message: &securehistory.DecryptedProtobuf{
			TimestampMS: 9999,
			Message: &waArmadilloBackupMessage.BackupMessage{
				Metadata: &waArmadilloBackupCommon.Metadata{
					SenderID:    proto.String(fmt.Sprint(mai)),
					MessageID:   proto.String("msg-100"),
					TimestampMS: proto.Int64(9999),
				},
				Payload: &waArmadilloBackupMessage.BackupMessage_EncryptedTransportMessage{
					EncryptedTransportMessage: outer,
				},
			},
		},
	}
	m, ok := fromArchive(old, mai)
	if !ok || m.ReplyID != "quoted-42" || m.Text != "answering you" {
		t.Fatalf("got ok=%v m=%+v", ok, m)
	}
}

func TestPutGapMessagePreservesArchiveCursor(t *testing.T) {
	e := open(t)
	e.take(people())
	if err := e.store.putMessage(message{Chat: mai, ID: "1", Sender: mai, TS: 1000, Kind: kindText, Text: "old"}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE); err != nil {
		t.Fatal(err)
	}
	if err := e.readTo(mai, 500, false); err != nil {
		t.Fatal(err)
	}
	// Storing a newer gap message must not reset archive_to or archive_end.
	if err := e.store.putMessage(message{Chat: mai, ID: "2", Sender: mai, TS: 2000, Kind: kindText, Text: "gap", Past: true}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE); err != nil {
		t.Fatal(err)
	}
	var to, end int64
	if err := e.store.db.QueryRow(`SELECT archive_to, archive_end FROM glassenger_chats WHERE id = ?`, mai).Scan(&to, &end); err != nil {
		t.Fatal(err)
	}
	if to != 500 || end != 0 {
		t.Errorf("archive cursor mutated: to=%d end=%d", to, end)
	}
}

func TestAnAnswerKeepsNothingOfWhatWasTakenBack(t *testing.T) {
	e := open(t)
	e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{
		{ThreadKey: mai, MessageId: "mid.p", SenderId: mai, TimestampMs: 1000, Text: "a secret"},
		{ThreadKey: mai, MessageId: "mid.r", SenderId: me, TimestampMs: 2000, Text: "oh", ReplySourceId: "mid.p", ReplyMediaUrl: "https://p/thumb"},
	}})
	e.take(&table.LSTable{LSDeleteThenInsertMessage: []*table.LSDeleteThenInsertMessage{{ThreadKey: mai, MessageId: "mid.p", SenderId: mai, TimestampMs: 1000, IsUnsent: true}}})
	check := func() {
		if m := messages(t, e, mai)[1]; m.ReplyURL != "" || m.ReplyText != kindUnsent {
			t.Errorf("%+v", m)
		}
	}
	check()
	// Read once more, the answer still brings the picture along.
	e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{{ThreadKey: mai, MessageId: "mid.r", SenderId: me, TimestampMs: 2000, Text: "oh", ReplySourceId: "mid.p", ReplyMediaUrl: "https://p/thumb"}}})
	check()
}
