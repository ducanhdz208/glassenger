package engine

import (
	"encoding/json"
	"fmt"
	"testing"

	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"go.mau.fi/whatsmeow/proto/waMsgApplication"
	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func TestSentIDAcceptsInsertMessageFallback(t *testing.T) {
	tbl := &table.LSTable{
		LSInsertMessage: []*table.LSInsertMessage{
			{OfflineThreadingId: "99", MessageId: "mid.$insert"},
		},
	}
	id, err := sentID(tbl, "99")
	if err != nil || id != "mid.$insert" {
		t.Fatalf("expected mid.$insert, got %q (%v)", id, err)
	}
}

func TestParseMentionsUTF16AndEveryone(t *testing.T) {
	// "Hi 😊 @Mai @everyone" -> "Hi 😊 " is 6 UTF-16 code units (emoji is 2).
	text := "Hi 😊 @Mai @everyone"
	raw := `[{"id":"200","name":"Mai","everyone":false},{"id":"0","name":"everyone","everyone":true}]`
	open, waText, waJIDs := buildMentions(text, raw, 900)
	if len(open) != 2 {
		t.Fatalf("expected 2 open mentions, got %+v", open)
	}
	if open[0].ID != 200 || open[0].Offset != 6 || open[0].Length != 4 || open[0].Type != socket.MentionTypePerson {
		t.Fatalf("unexpected person mention: %+v", open[0])
	}
	if open[1].ID != 900 || open[1].Offset != 11 || open[1].Length != 9 || open[1].Type != socket.MentionTypeThread {
		t.Fatalf("unexpected everyone mention: %+v", open[1])
	}
	if waText != "Hi 😊 @200@msgr @everyone" {
		t.Fatalf("unexpected waText: %q", waText)
	}
	if len(waJIDs) != 1 || waJIDs[0] != "200@msgr" {
		t.Fatalf("unexpected waJIDs: %+v", waJIDs)
	}
}

func TestResolveSecretMentionsReplacesJIDsWithNames(t *testing.T) {
	e := open(t)
	e.take(people())
	got := e.resolveSecretMentions(mai, "hey @200@msgr and @300@msgr", []string{"200@msgr", "300@msgr"})
	if got != "hey @Mai and @Tuan" {
		t.Fatalf("got %q", got)
	}
}

func TestReplyStoredAndReadForOpenAndEncrypted(t *testing.T) {
	e := open(t)
	e.take(people())
	e.take(&table.LSTable{
		LSDeleteThenInsertThread: []*table.LSDeleteThenInsertThread{
			{ThreadKey: mai, ThreadType: table.ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 5000, OutgoingBubbleColor: 0xFF0084FF},
		},
		LSInsertMessage: []*table.LSInsertMessage{
			{ThreadKey: mai, MessageId: "mid.$1", SenderId: mai, TimestampMs: 1000, Text: "where are you"},
			{ThreadKey: mai, MessageId: "mid.$2", SenderId: me, TimestampMs: 2000, Text: "on my way", ReplySourceId: "mid.$1"},
		},
	})
	c := chats(t, e)
	if len(c) != 1 || c[0].ThemeColor != 0xFF0084FF {
		t.Fatalf("expected themeColor 0xFF0084FF, got %+v", c)
	}
	list := messages(t, e, mai)
	if len(list) != 2 || list[1].ReplyID != "mid.$1" || list[1].ReplySender != "Mai" || list[1].ReplyText != "where are you" {
		t.Fatalf("expected resolved open reply, got %+v", list)
	}

	// Encrypted quoted message
	chat := waTypes.JID{User: fmt.Sprint(tuan), Server: waTypes.MessengerServer}
	e.takeSecret(encrypted("wa1", tuan, chat, 10, words("ping")))
	replyEvt := &events.FBMessage{
		Info: waTypes.MessageInfo{
			MessageSource: waTypes.MessageSource{Chat: chat, Sender: waTypes.JID{User: fmt.Sprint(me), Server: waTypes.MessengerServer}},
			ID:            "wa2",
			Timestamp:     encrypted("wa2", me, chat, 11, words("pong")).Info.Timestamp,
		},
		FBApplication: &waMsgApplication.MessageApplication{
			Metadata: &waMsgApplication.MessageApplication_Metadata{
				QuotedMessage: &waMsgApplication.MessageApplication_Metadata_QuotedMessage{
					StanzaID:    proto.String("wa1"),
					Participant: proto.String(fmt.Sprintf("%d@msgr", tuan)),
				},
			},
		},
		Message: &waConsumerApplication.ConsumerApplication{Payload: &waConsumerApplication.ConsumerApplication_Payload{
			Payload: &waConsumerApplication.ConsumerApplication_Payload_Content{
				Content: &waConsumerApplication.ConsumerApplication_Content{
					Content: &waConsumerApplication.ConsumerApplication_Content_MessageText{
						MessageText: &waCommon.MessageText{Text: proto.String("pong")},
					},
				},
			},
		}},
	}
	if !e.takeSecret(replyEvt) {
		t.Fatal("encrypted reply not stored")
	}
	sec := messages(t, e, tuan)
	if len(sec) != 2 || sec[1].ReplyID != "wa1" || sec[1].ReplySender != "Tuan" || sec[1].ReplyText != "ping" {
		t.Fatalf("expected resolved encrypted reply, got %+v", sec)
	}
}

func TestDeleteForMeRemovesLocalMessage(t *testing.T) {
	e := open(t)
	e.take(people())
	e.take(&table.LSTable{
		LSDeleteThenInsertThread: []*table.LSDeleteThenInsertThread{
			{ThreadKey: mai, ThreadType: table.ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 5000},
		},
		LSInsertMessage: []*table.LSInsertMessage{
			{ThreadKey: mai, MessageId: "mid.$1", SenderId: mai, TimestampMs: 1000, Text: "keep"},
			{ThreadKey: mai, MessageId: "mid.$2", SenderId: me, TimestampMs: 2000, Text: "delete me"},
		},
	})
	if err := e.DeleteForMe(fmt.Sprint(mai), "mid.$2"); err != nil {
		t.Fatalf("DeleteForMe failed: %v", err)
	}
	list := messages(t, e, mai)
	if len(list) != 1 || list[0].ID != "mid.$1" {
		t.Fatalf("expected mid.$2 removed, got %+v", list)
	}
}

func TestTypingWhoTracksTypist(t *testing.T) {
	e := open(t)
	e.take(people())
	e.typing(&table.LSTable{
		LSUpdateTypingIndicator: []*table.LSUpdateTypingIndicator{
			{ThreadKey: mai, SenderId: mai, IsTyping: true},
		},
	})
	var typist Typist
	if err := json.Unmarshal([]byte(e.TypingWho(fmt.Sprint(mai))), &typist); err != nil {
		t.Fatal(err)
	}
	if typist.ID != fmt.Sprint(mai) || typist.Name != "Mai" || typist.Picture != "https://pictures/mai" {
		t.Fatalf("unexpected typist: %+v", typist)
	}
	e.typing(&table.LSTable{
		LSUpdateTypingIndicator: []*table.LSUpdateTypingIndicator{
			{ThreadKey: mai, SenderId: mai, IsTyping: false},
		},
	})
	if got := e.TypingWho(fmt.Sprint(mai)); got != "" {
		t.Fatalf("expected empty typist after stop, got %q", got)
	}
}
