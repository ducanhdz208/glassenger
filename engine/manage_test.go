package engine

import (
	"encoding/json"
	"errors"
	"fmt"
	"testing"

	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

const listKey = 777 // of the encrypted chat with Tuan in Facebook's own list

// answering lets the engine talk to a Facebook that says yes, or what it is told to say, and keeps what it was asked.
func answering(e *Engine) (asked *[]string, say *table.LSTable) {
	asked, say = new([]string), &table.LSTable{}
	e.pretend = func(tasks []socket.Task) (*table.LSTable, error) {
		for _, task := range tasks {
			payload, queue := task.Create()
			text, _ := json.Marshal(payload)
			*asked = append(*asked, task.GetLabel()+" "+queue+" "+string(text))
		}
		return say, nil
	}
	return
}

func asideChats(t *testing.T, e *Engine) (list []Chat) {
	t.Helper()
	text, err := e.Aside()
	if err != nil || json.Unmarshal([]byte(text), &list) != nil {
		t.Fatal(text, err)
	}
	return
}

func fill(e *Engine) {
	e.take(people())
	e.take(&table.LSTable{
		LSVerifyHybridThreadExists: []*table.LSVerifyHybridThreadExists{{ThreadKey: listKey, ThreadJID: tuan}},
		LSDeleteThenInsertThread: []*table.LSDeleteThenInsertThread{
			{ThreadKey: mai, ThreadType: table.ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 5000, LastReadWatermarkTimestampMs: 5000, Snippet: "hi"},
			{ThreadKey: listKey, ThreadType: table.ENCRYPTED_OVER_WA_ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 4000, LastReadWatermarkTimestampMs: 4000},
			{ThreadKey: 900, ThreadType: table.GROUP_THREAD, FolderName: "inbox", ThreadName: "Trip", LastActivityTimestampMs: 3000, LastReadWatermarkTimestampMs: 3000},
			{ThreadKey: 901, ThreadType: table.ONE_TO_ONE, FolderName: "pending", ThreadName: "Stranger", LastActivityTimestampMs: 2000},
			{ThreadKey: 902, ThreadType: table.ONE_TO_ONE, FolderName: "spam", ThreadName: "Prize", LastActivityTimestampMs: 1000},
		},
		LSAddParticipantIdToGroupThread: []*table.LSAddParticipantIdToGroupThread{{ThreadKey: 900, ContactId: me, IsAdmin: true}, {ThreadKey: 900, ContactId: mai}},
	})
}

func names(list []Chat) (text string) {
	for _, c := range list {
		text += c.Name + ":" + c.Folder + " "
	}
	return
}

func TestRequestsAndSpamLieBesideTheChats(t *testing.T) {
	e := open(t)
	fill(e)
	if got := names(chats(t, e)); got != "Mai Pham: Tuan Le: Trip: " {
		t.Error(got)
	}
	if got := names(asideChats(t, e)); got != "Stranger:requests Prize:spam " {
		t.Error(got)
	}
	asked, _ := answering(e)
	if err := e.Accept("901"); err != nil {
		t.Fatal(err)
	}
	if got := fmt.Sprint(*asked); got != `[66 message_request {"thread_key":901,"sync_group":1,"ig_folder":null}]` {
		t.Error(got)
	}
	if got := names(chats(t, e)); got != "Mai Pham: Tuan Le: Trip: Stranger: " {
		t.Error(got)
	}
}

func TestAStrangerDoesNotLearnThatOneLooked(t *testing.T) {
	e := open(t)
	fill(e)
	if !e.store.isRequest(901) || !e.store.isRequest(902) || e.store.isRequest(mai) {
		t.Error("requests are not told apart")
	}
	e.now.State = StateOnline
	if e.showsTyping(901, table.ONE_TO_ONE) || !e.showsTyping(mai, table.ONE_TO_ONE) {
		t.Error("typing")
	}
	e.hidden = true
	if e.showsTyping(mai, table.ONE_TO_ONE) {
		t.Error("typing is told although the person does not want to be seen")
	}
	asked, _ := answering(e)
	e.letIn(901)
	e.letIn(mai)
	if len(*asked) != 1 || e.store.isRequest(901) {
		t.Error("an answer has to let them in, once", *asked)
	}
}

func TestTypingTask(t *testing.T) {
	text, _ := json.Marshal(typingTask(900, table.GROUP_THREAD, true))
	if string(text) != `{"thread_key":900,"is_group_thread":1,"is_typing":1,"attribution":0,"sync_group":1,"thread_type":2}` {
		t.Error(string(text))
	}
}

func TestArchivedChatsComeBackWhenSomethingIsSaid(t *testing.T) {
	e := open(t)
	fill(e)
	asked, _ := answering(e)
	if err := e.Archive(fmt.Sprint(tuan), true); err != nil {
		t.Fatal(err)
	}
	if err := e.Archive(fmt.Sprint(mai), true); err != nil {
		t.Fatal(err)
	}
	if got := fmt.Sprint(*asked); got != `[146 777 {"thread_key":777,"remove_type":1,"sync_group":95} 146 200 {"thread_key":200,"remove_type":1,"sync_group":1}]` {
		t.Error(got)
	}
	if got := names(asideChats(t, e)); got != "Mai Pham:archived Tuan Le:archived Stranger:requests Prize:spam " {
		t.Error(got)
	}
	if err := e.store.putMessage(message{Chat: tuan, ID: "m", Sender: tuan, TS: 6000, Kind: kindText, Text: "psst"}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE); err != nil {
		t.Fatal(err)
	}
	list := chats(t, e)
	if got := names(list); got != "Tuan Le: Trip: " || !list[0].Unread {
		t.Error("something new has to bring it back: " + got)
	}
	*asked = nil
	if err := e.Archive(fmt.Sprint(mai), false); err != nil {
		t.Fatal(err)
	}
	if got := fmt.Sprint(*asked); got != `[242 unarchive_thread {"thread_id":200,"sync_group":1}]` {
		t.Error(got)
	}
	if got := names(chats(t, e)); got != "Tuan Le: Mai Pham: Trip: " {
		t.Error(got)
	}
}

func TestArchivedElsewhere(t *testing.T) {
	e := open(t)
	fill(e)
	e.take(&table.LSTable{LSMoveThreadToArchivedFolder: []*table.LSMoveThreadToArchivedFolder{{ThreadKey: mai}}})
	if got := names(chats(t, e)); got != "Tuan Le: Trip: " {
		t.Error(got)
	}
	e.take(&table.LSTable{LSMoveThreadToInboxAndUpdateParent: []*table.LSMoveThreadToInboxAndUpdateParent{{ThreadKey: mai}, {ThreadKey: 901}}})
	if got := names(chats(t, e)); got != "Mai Pham: Tuan Le: Trip: " {
		t.Error("a request must stay one: " + got)
	}
	e.take(&table.LSTable{LSDeleteThenInsertThread: []*table.LSDeleteThenInsertThread{{ThreadKey: mai, ThreadType: table.ONE_TO_ONE, ParentThreadKey: keyArchived, LastActivityTimestampMs: 5000}}})
	if got := names(chats(t, e)); got != "Tuan Le: Trip: " {
		t.Error(got)
	}
}

func TestWhatFacebookRefusesIsTakenBack(t *testing.T) {
	e := open(t)
	fill(e)
	_, say := answering(e)
	say.LSHandleFailedTask = []*table.LSHandleFailedTask{{Message: "no"}}
	for what, err := range map[string]error{"archive": e.Archive("200", true), "delete": e.DeleteChat("200"), "mute": e.Mute("200", true), "block": e.Block("200", true), "accept": e.Accept("901")} {
		if err == nil || err.Error() != "Messenger refused" {
			t.Error(what, err)
		}
	}
	list := chats(t, e)
	if got := names(list); got != "Mai Pham: Tuan Le: Trip: " || list[0].Muted || list[0].Blocked {
		t.Error(got, list[0])
	}
	e.pretend = func([]socket.Task) (*table.LSTable, error) { return nil, errOffline }
	if err := e.Archive("200", true); err != errOffline || len(chats(t, e)) != 3 {
		t.Error("without a connection it has to stay", err)
	}
}

func TestMarkedAsUnread(t *testing.T) {
	e := open(t)
	fill(e)
	asked, _ := answering(e)
	if chats(t, e)[0].Unread {
		t.Fatal("it was read")
	}
	if err := e.Unread("200"); err != nil {
		t.Fatal(err)
	}
	if got := fmt.Sprint(*asked); got != `[49 200 {"thread_key":200,"last_read_watermark_timestamp_ms":4999,"sync_group":1}]` {
		t.Error(got)
	}
	if !chats(t, e)[0].Unread {
		t.Error("the mark is missing")
	}
	e.take(&table.LSTable{LSMarkThreadRead: []*table.LSMarkThreadRead{{ThreadKey: mai, LastReadWatermarkTimestampMs: 4999}}})
	if !chats(t, e)[0].Unread {
		t.Error("the echo of the mark must not take it away")
	}
	e.unmark(mai)
	if chats(t, e)[0].Unread {
		t.Error("opening it has to take the mark away")
	}
	_ = e.Unread("200")
	if err := e.store.putMessage(message{Chat: mai, ID: "m", Sender: me, TS: 7000, Kind: kindText, Text: "hello"}, table.ONE_TO_ONE); err != nil {
		t.Fatal(err)
	}
	if chats(t, e)[0].Unread {
		t.Error("who answers has read it")
	}
}

func TestADeletedChatStaysDeleted(t *testing.T) {
	e := open(t)
	fill(e)
	asked, _ := answering(e)
	say := func(id string, at int64) {
		if err := e.store.putMessage(message{Chat: tuan, ID: id, Sender: tuan, TS: at, Kind: kindText, Text: id}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE); err != nil {
			t.Fatal(err)
		}
	}
	say("old", 4000)
	if err := e.DeleteChat(fmt.Sprint(tuan)); err != nil {
		t.Fatal(err)
	}
	if got := fmt.Sprint(*asked); got != `[146 777 {"thread_key":777,"remove_type":0,"sync_group":95}]` {
		t.Error(got)
	}
	say("older", 3000) // out of the backup
	e.take(&table.LSTable{LSDeleteThenInsertThread: []*table.LSDeleteThenInsertThread{{ThreadKey: listKey, ThreadType: table.ENCRYPTED_OVER_WA_ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 4000}}})
	if got := names(chats(t, e)); got != "Mai Pham: Trip: " || len(messages(t, e, tuan)) != 0 {
		t.Error("it came back: " + got)
	}
	say("new", 9000)
	if got := names(chats(t, e)); got != "Tuan Le: Mai Pham: Trip: " || len(messages(t, e, tuan)) != 1 {
		t.Error("what is new has to be there, and nothing else: " + got)
	}
}

func TestBlockedAndMuted(t *testing.T) {
	e := open(t)
	fill(e)
	asked, _ := answering(e)
	if err := errors.Join(e.Block("200", true), e.MuteUntil(fmt.Sprint(tuan), -1)); err != nil {
		t.Fatal(err)
	}
	list := chats(t, e)
	if !list[0].Blocked || list[0].Muted || !list[1].Muted || list[1].MutedUntil != -1 || len(*asked) != 3 {
		t.Error(list, *asked)
	}
	e.take(&table.LSTable{LSVerifyContactRowExists: []*table.LSVerifyContactRowExists{{ContactId: mai, Name: "Mai Pham"}}})
	if !chats(t, e)[0].Blocked {
		t.Error("a row that says nothing about it must not unblock somebody")
	}
	if err := e.Block("200", false); err != nil || chats(t, e)[0].Blocked {
		t.Error("not unblocked", err)
	}
	if e.Block(fmt.Sprint(me), true) == nil {
		t.Error("nobody blocks themself")
	}
}

func TestTheListsBesideDoNotMixWithTheChats(t *testing.T) {
	e := open(t)
	news := &table.LSTable{LSUpsertSyncGroupThreadsRange: []*table.LSUpsertSyncGroupThreadsRange{
		{SyncGroup: 1, ParentThreadKey: 0, HasMoreBefore: true}, {SyncGroup: 95, ParentThreadKey: keyArchived, MinThreadKey: 5, MinLastActivityTimestampMS: 6, HasMoreBefore: true},
	}}
	e.keepRanges(news)
	if len(news.LSUpsertSyncGroupThreadsRange) != 1 {
		t.Error("the library must not take the archive for the chats")
	}
	asked, _ := answering(e)
	if err := e.FetchAside(asideArchived, true); err != nil {
		t.Fatal(err)
	}
	if got := fmt.Sprint(*asked); got != `[145 trq {"is_after":0,"parent_thread_key":-10,"reference_thread_key":5,"reference_activity_timestamp":6,"additional_pages_to_fetch":0,"cursor":null,"messaging_tag":null,"sync_group":95}]` {
		t.Error(got)
	}
}
