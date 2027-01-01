package engine

import (
	"encoding/json"
	"errors"
	"fmt"
	"strings"
	"sync"
	"testing"

	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	"google.golang.org/protobuf/proto"
	"time"

	"go.mau.fi/mautrix-meta/pkg/messagix/httpclient"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
	"go.mau.fi/mautrix-meta/pkg/messagix/types"
)

// Made-up people: me is 100, Mai is 200, Tuan is 300.
const me, mai, tuan = 100, 200, 300

type quiet struct {
	lock  sync.Mutex
	heard []string
}

func (q *quiet) Changed(what, chat string) {
	q.lock.Lock()
	defer q.lock.Unlock()
	q.heard = append(q.heard, what+chat)
}

func open(t *testing.T) *Engine {
	t.Helper()
	e, err := Open(t.TempDir(), &quiet{})
	if err != nil {
		t.Fatal(err)
	}
	e.store.self.Store(me)
	t.Cleanup(func() { shutAll(e) })
	return e
}

// shutAll waits: something in the background may still be reading, and the folder is about to go.
func shutAll(all ...*Engine) {
	for _, e := range all {
		e.store.shut()
	}
	for _, e := range all {
		for range 1000 {
			if e.store.db.Stats().OpenConnections+e.store.sure.Stats().OpenConnections == 0 {
				break
			}
			time.Sleep(time.Millisecond)
		}
	}
}

func chats(t *testing.T, e *Engine) (list []Chat) {
	t.Helper()
	text, err := e.Chats()
	if err != nil || json.Unmarshal([]byte(text), &list) != nil {
		t.Fatal(text, err)
	}
	return
}

func messages(t *testing.T, e *Engine, chat int64) (list []Message) {
	t.Helper()
	text, err := e.Messages(fmt.Sprint(chat), 50)
	if err != nil || json.Unmarshal([]byte(text), &list) != nil {
		t.Fatal(text, err)
	}
	return
}

func people() *table.LSTable {
	return &table.LSTable{LSVerifyContactRowExists: []*table.LSVerifyContactRowExists{
		{ContactId: me, Name: "Me Myself", FirstName: "Me"},
		{ContactId: mai, Name: "Mai Pham", FirstName: "Mai", ProfilePictureUrl: "https://pictures/mai"},
		{ContactId: tuan, Name: "Tuan Le", FirstName: "Tuan"},
	}}
}

func TestChatsTakeNameAndPictureFromThePerson(t *testing.T) {
	e := open(t)
	e.take(people())
	e.take(&table.LSTable{LSDeleteThenInsertThread: []*table.LSDeleteThenInsertThread{
		{ThreadKey: mai, ThreadType: table.ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 5000, LastReadWatermarkTimestampMs: 4000, Snippet: "hi"},
		{ThreadKey: 900, ThreadType: table.GROUP_THREAD, FolderName: "inbox", LastActivityTimestampMs: 9000, LastReadWatermarkTimestampMs: 9000, Snippet: "ok"},
		{ThreadKey: 901, ThreadType: table.ONE_TO_ONE, FolderName: "spam", LastActivityTimestampMs: 9999},
		{ThreadKey: 902, ThreadType: table.FOLDER, FolderName: "inbox", LastActivityTimestampMs: 9999},
	}, LSAddParticipantIdToGroupThread: []*table.LSAddParticipantIdToGroupThread{
		{ThreadKey: 900, ContactId: me}, {ThreadKey: 900, ContactId: mai}, {ThreadKey: 900, ContactId: tuan},
	}})
	list := chats(t, e)
	if len(list) != 2 {
		t.Fatalf("spam and folders have to stay out: %+v", list)
	}
	if list[0].Name != "Mai, Tuan" || !list[0].Group || list[0].Unread {
		t.Errorf("group: %+v", list[0])
	}
	if list[1].Name != "Mai Pham" || list[1].Picture != "https://pictures/mai" || !list[1].Unread || list[1].Snippet != "hi" {
		t.Errorf("person: %+v", list[1])
	}
}

func TestSentMessageAppearsOnce(t *testing.T) {
	for name, echoFirst := range map[string]bool{"answer first": false, "echo first": true} {
		t.Run(name, func(t *testing.T) {
			e := open(t)
			e.take(people())
			pending := message{Chat: mai, ID: "local:77", OTID: "77", Sender: me, TS: 1000, Kind: kindText, Text: "yo", State: stateSending}
			if err := e.store.putMessage(pending, table.ONE_TO_ONE); err != nil {
				t.Fatal(err)
			}
			echo := func() {
				e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{
					{ThreadKey: mai, MessageId: "mid.$a", OfflineThreadingId: "77", SenderId: me, TimestampMs: 1010, Text: "yo"},
				}})
			}
			if echoFirst {
				echo()
			}
			if err := e.store.settle(mai, "local:77", "mid.$a", 1010, stateSent); err != nil {
				t.Fatal(err)
			}
			if !echoFirst {
				echo()
			}
			list := messages(t, e, mai)
			if len(list) != 1 || list[0].ID != "mid.$a" || list[0].State != stateSent || !list[0].Mine {
				t.Errorf("%+v", list)
			}
			if c := chats(t, e); len(c) != 1 || c[0].Unread || c[0].Snippet != "yo" {
				t.Errorf("my own message is not unread: %+v", c)
			}
		})
	}
}

func TestSendWithoutConnectionFailsAndStays(t *testing.T) {
	e := open(t)
	e.take(&table.LSTable{LSDeleteThenInsertThread: []*table.LSDeleteThenInsertThread{
		{ThreadKey: mai, ThreadType: table.ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 1},
	}})
	if err := e.Send(fmt.Sprint(mai), "  hello  "); err != nil {
		t.Fatal(err)
	}
	for wait := 0; wait < 100; wait++ {
		if list := messages(t, e, mai); len(list) == 1 && list[0].State == stateFailed {
			if list[0].Text != "hello" {
				t.Errorf("%+v", list)
			}
			return
		}
		time.Sleep(10 * time.Millisecond)
	}
	t.Error("the message never failed")
}

func TestSentIDNeedsAConfirmation(t *testing.T) {
	good := &table.LSTable{LSReplaceOptimsiticMessage: []*table.LSReplaceOptimsiticMessage{{OfflineThreadingId: "5", MessageId: "mid.$x"}}}
	if id, err := sentID(good, "5"); id != "mid.$x" || err != nil {
		t.Error(id, err)
	}
	if _, err := sentID(good, "6"); err == nil {
		t.Error("another message's confirmation was taken")
	}
	if _, err := sentID(&table.LSTable{LSHandleFailedTask: []*table.LSHandleFailedTask{{Message: "no"}}}, "5"); err == nil {
		t.Error("a refusal was taken for a success")
	}
}

func encrypted(id string, sender int64, chat waTypes.JID, at int64, content *waConsumerApplication.ConsumerApplication_Content) *events.FBMessage {
	return &events.FBMessage{
		Info: waTypes.MessageInfo{
			MessageSource: waTypes.MessageSource{Chat: chat, Sender: waTypes.JID{User: fmt.Sprint(sender), Server: waTypes.MessengerServer}},
			ID:            id, Timestamp: time.Unix(at, 0),
		},
		Message: &waConsumerApplication.ConsumerApplication{Payload: &waConsumerApplication.ConsumerApplication_Payload{
			Payload: &waConsumerApplication.ConsumerApplication_Payload_Content{Content: content},
		}},
	}
}

func words(text string) *waConsumerApplication.ConsumerApplication_Content {
	return &waConsumerApplication.ConsumerApplication_Content{
		Content: &waConsumerApplication.ConsumerApplication_Content_MessageText{MessageText: &waCommon.MessageText{Text: proto.String(text)}},
	}
}

func TestEncryptedMessageOpensItsChat(t *testing.T) {
	e := open(t)
	e.take(people())
	chat := waTypes.JID{User: fmt.Sprint(mai), Server: waTypes.MessengerServer}
	if !e.takeSecret(encrypted("1", mai, chat, 10, words("secret"))) {
		t.Fatal("not stored")
	}
	list := chats(t, e)
	if len(list) != 1 || !list[0].Encrypted || list[0].Group || !list[0].Unread || list[0].Name != "Mai Pham" || list[0].Snippet != "secret" {
		t.Errorf("%+v", list)
	}
	edit := &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_EditMessage{
		EditMessage: &waConsumerApplication.ConsumerApplication_EditMessage{
			Key: &waCommon.MessageKey{ID: proto.String("1")}, Message: &waCommon.MessageText{Text: proto.String("changed")},
		},
	}}
	if !e.takeSecret(encrypted("2", mai, chat, 11, edit)) {
		t.Fatal("not stored")
	}
	if m := messages(t, e, mai); len(m) != 1 || m[0].Text != "changed" || m[0].Sender != "Mai" {
		t.Errorf("%+v", m)
	}
	// Nobody changes what somebody else has said.
	if !e.takeSecret(encrypted("3", tuan, chat, 12, edit)) {
		t.Fatal("not taken")
	}
	e.takeSecret(encrypted("4", me, chat, 13, words("mine")))
	edit.GetEditMessage().Key.ID, edit.GetEditMessage().Message.Text = proto.String("4"), proto.String("forged")
	e.takeSecret(encrypted("5", mai, chat, 14, edit))
	if m := messages(t, e, mai); len(m) != 2 || m[1].Text != "mine" {
		t.Errorf("%+v", m)
	}
}

func TestEncryptedMessageIsNotAcknowledgedWhenItCannotBeStored(t *testing.T) {
	e := open(t)
	e.store.shut()
	if e.takeSecret(encrypted("1", mai, waTypes.JID{User: fmt.Sprint(mai), Server: waTypes.MessengerServer}, 10, words("lost?"))) {
		t.Error("it would never be sent again")
	}
}

func TestTwoKeysOfAnEncryptedChatAreOneChat(t *testing.T) {
	e := open(t)
	e.take(people())
	thread := func() *table.LSDeleteThenInsertThread {
		return &table.LSDeleteThenInsertThread{ThreadKey: 555, ThreadType: table.ENCRYPTED_OVER_WA_ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 7000}
	}
	e.take(&table.LSTable{LSDeleteThenInsertThread: []*table.LSDeleteThenInsertThread{thread()}})
	e.take(&table.LSTable{
		LSVerifyHybridThreadExists: []*table.LSVerifyHybridThreadExists{{ThreadKey: 555, ThreadJID: mai, ThreadType: table.ENCRYPTED_OVER_WA_ONE_TO_ONE}},
		LSDeleteThenInsertThread:   []*table.LSDeleteThenInsertThread{thread()},
	})
	list := chats(t, e)
	if len(list) != 1 || list[0].ID != fmt.Sprint(mai) || list[0].Name != "Mai Pham" {
		t.Fatalf("%+v", list)
	}
	if _, key := e.store.chatType(mai); key != 555 {
		t.Errorf("Facebook's key got lost: %d", key)
	}
}

func TestSeenClearsUnread(t *testing.T) {
	e := open(t)
	e.take(people())
	e.take(&table.LSTable{LSDeleteThenInsertThread: []*table.LSDeleteThenInsertThread{{ThreadKey: mai, ThreadType: table.ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 5000}}})
	e.Seen(fmt.Sprint(mai))
	if list := chats(t, e); list[0].Unread {
		t.Errorf("%+v", list)
	}
}

func TestInterruptedSendingIsMarkedAsFailed(t *testing.T) {
	dir := t.TempDir()
	e, _ := Open(dir, &quiet{})
	e.store.self.Store(me)
	_ = e.store.setNote("self", fmt.Sprint(me))
	_ = e.store.putMessage(message{Chat: mai, ID: "local:1", OTID: "1", Sender: me, TS: 1, Kind: kindText, Text: "a", State: stateSending}, table.ONE_TO_ONE)
	e.store.shut()
	e, err := Open(dir, &quiet{})
	if err != nil {
		t.Fatal(err)
	}
	if m := messages(t, e, mai); len(m) != 1 || m[0].State != stateFailed || !m[0].Mine {
		t.Errorf("%+v", m)
	}
}

func TestRefusalsAreNeverTriedAgain(t *testing.T) {
	for _, c := range []struct {
		err   error
		state string
		again bool
	}{
		{httpclient.ErrCheckpointRequired, StateCheck, false},
		{httpclient.ErrAccountSuspended, StateCheck, false},
		{fmt.Errorf("inbox: %w", httpclient.ErrTokenInvalidatedRedirect), StateLogin, false},
		{httpclient.ErrUserIDIsZero, StateLogin, false},
		{&types.ErrorResponse{ErrorCode: 1357053}, StateError, false},
		{errors.New("odd"), StateError, false},
		{httpclient.ErrRequestFailed, StateOffline, true},
	} {
		if state, again := verdict(c.err); state.State != c.state || again != c.again {
			t.Errorf("%v: %+v %v", c.err, state, again)
		}
	}
}

func TestIncompleteLoginIsRefusedBeforeAnythingIsSent(t *testing.T) {
	if err := open(t).Start(`{"c_user":"100"}`); err == nil {
		t.Error("cookies are missing")
	}
}

func TestJournalKeepsNoSecrets(t *testing.T) {
	e := open(t)
	e.log.Error().Str("cookie", "xs=SECRET").Any("table", "hello Mai").Err(errors.New(`Get "https://www.facebook.com/x?token=SECRET": user 100012345678 failed`)).Msg("Trouble")
	text := e.Log()
	if strings.Contains(text, "SECRET") || strings.Contains(text, "Mai") || strings.Contains(text, "100012345678") || !strings.Contains(text, "Trouble") {
		t.Error(text)
	}
}

func TestForgetLeavesNothing(t *testing.T) {
	e := open(t)
	e.take(people())
	_ = e.store.putMessage(message{Chat: mai, ID: "1", Sender: mai, TS: 1, Kind: kindText, Text: "a"}, table.ONE_TO_ONE)
	if err := e.Forget(); err != nil {
		t.Fatal(err)
	}
	if len(chats(t, e)) != 0 || len(messages(t, e, mai)) != 0 || e.Cookies() != "" {
		t.Error("something is left")
	}
}

func TestMeIsKnownWithoutAConnection(t *testing.T) {
	e := open(t)
	if got := e.Me(); got != `{"id":"","name":"","picture":""}` {
		t.Error(got)
	}
	_ = e.store.setNote("self", fmt.Sprint(me))
	e.take(people())
	if got := e.Me(); got != `{"id":"100","name":"Me Myself","picture":""}` {
		t.Error(got)
	}
}

// Two accounts run side by side in one app, each with a folder of its own.
func TestTwoAccountsDoNotMix(t *testing.T) {
	one, two := open(t), open(t)
	two.store.self.Store(tuan)
	one.take(people())
	_ = one.store.putMessage(message{Chat: mai, ID: "1", Sender: mai, TS: 1, Kind: kindText, Text: "for one"}, table.ONE_TO_ONE)
	if len(chats(t, two)) != 0 || len(chats(t, one)) != 1 {
		t.Error("the chats of one account show up in the other")
	}
	if err := one.Forget(); err != nil {
		t.Fatal(err)
	}
	_ = two.store.putMessage(message{Chat: mai, ID: "1", Sender: mai, TS: 1, Kind: kindText, Text: "for two"}, table.ONE_TO_ONE)
	if len(chats(t, one)) != 0 || len(chats(t, two)) != 1 {
		t.Error("logging out of one account touched the other")
	}
}
