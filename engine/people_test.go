package engine

import (
	"database/sql"
	"encoding/json"
	"fmt"
	"strings"
	"testing"
	"time"

	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"

	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func members(t *testing.T, e *Engine, chat string) (text string) {
	t.Helper()
	var info struct{ Members []Member }
	about, err := e.Info(chat)
	if err != nil || json.Unmarshal([]byte(about), &info) != nil {
		t.Fatal(about, err)
	}
	for _, m := range info.Members {
		text += m.Name
		if m.Admin {
			text += "*"
		}
		text += " "
	}
	return
}

func TestAGroupIsMadeAndNamed(t *testing.T) {
	e := open(t)
	e.take(people())
	var asked []string
	e.pretend = func(tasks []socket.Task) (*table.LSTable, error) {
		asked = append(asked, tasks[0].GetLabel())
		if made, ok := tasks[0].(*socket.CreateGroupTask); ok {
			return &table.LSTable{LSReplaceOptimisticThread: []*table.LSReplaceOptimisticThread{{ThreadKey1: made.SendPayload.ThreadID, ThreadKey2: 950}}}, nil
		}
		return &table.LSTable{}, nil
	}
	if _, err := e.CreateGroup("200", "Too few"); err == nil {
		t.Error("two people are no group")
	}
	id, err := e.CreateGroup("200 300", " Trip ")
	if err != nil || id != "950" || fmt.Sprint(asked) != "[130 32]" {
		t.Fatal(id, err, asked)
	}
	if list := chats(t, e); len(list) != 1 || list[0].Name != "Trip" || !list[0].Group || list[0].Unread {
		t.Error(list)
	}
	if got := members(t, e, id); got != "Me Myself* Mai Pham Tuan Le " {
		t.Error(got)
	}
}

func TestPeopleInAGroupChange(t *testing.T) {
	e := open(t)
	fill(e)
	asked, _ := answering(e)
	for _, err := range []error{e.AddPeople("900", "300"), e.MakeAdmin("900", "300", true), e.RemovePerson("900", "200")} {
		if err != nil {
			t.Fatal(err)
		}
	}
	if got := fmt.Sprint(*asked); got != `[23 900 {"thread_key":900,"contact_ids":[300],"sync_group":1} 25 admin_status {"thread_key":900,"contact_id":300,"is_admin":1} 140 remove_participant_v2 {"thread_id":900,"contact_id":200,"sync_group":1}]` {
		t.Error(got)
	}
	if got := members(t, e, "900"); got != "Me Myself* Tuan Le* " {
		t.Error(got)
	}
	if err := e.Leave("900"); err != nil {
		t.Fatal(err)
	}
	if list := chats(t, e); !list[2].Left {
		t.Error("it is not known that the person left", list[2])
	}
	e.take(&table.LSTable{LSAddParticipantIdToGroupThread: []*table.LSAddParticipantIdToGroupThread{{ThreadKey: 900, ContactId: me}}})
	if list := chats(t, e); list[2].Left {
		t.Error("they are back")
	}
}

func TestAnEncryptedGroupTellsWhoIsInIt(t *testing.T) {
	e := open(t)
	e.take(people())
	e.addGroup(960, "Secret", time.UnixMilli(5000), []int64{me, mai, 444})
	who := func(id int64) waTypes.JID { return waTypes.NewJID(fmt.Sprint(id), waTypes.MessengerServer) }
	if err := e.store.write(func(tx *sql.Tx) error {
		return keepGroup(tx, 960, []waTypes.GroupParticipant{{JID: who(me)}, {JID: who(mai), IsSuperAdmin: true}})
	}); err != nil {
		t.Fatal(err)
	}
	if got := members(t, e, "960"); got != "Me Myself Mai Pham* " {
		t.Error(got)
	}
	e.secretGroupNews(&events.GroupInfo{JID: waTypes.NewJID("960", waTypes.GroupServer), Name: &waTypes.GroupName{Name: "Open secret"}, Join: []waTypes.JID{who(tuan)}, Promote: []waTypes.JID{who(tuan)}, Demote: []waTypes.JID{who(mai)}})
	if got := members(t, e, "960"); got != "Me Myself Mai Pham Tuan Le* " || chats(t, e)[0].Name != "Open secret" {
		t.Error(got, chats(t, e)[0].Name)
	}
	e.secretGroupNews(&events.GroupInfo{JID: waTypes.NewJID("960", waTypes.GroupServer), Leave: []waTypes.JID{who(me)}, Timestamp: time.Now()})
	if !chats(t, e)[0].Left {
		t.Error("it is not known that the person is out")
	}
}

func TestPeopleAreFoundByName(t *testing.T) {
	e := open(t)
	_, say := answering(e)
	say.LSInsertSearchResult = []*table.LSInsertSearchResult{
		{ResultId: "400", ThreadType: table.ONE_TO_ONE, DisplayName: "Lan", ContextLine: "Hanoi", CanViewerMessage: true},
		{ResultId: "400", ThreadType: table.ONE_TO_ONE, DisplayName: "Lan", CanViewerMessage: true},
		{ResultId: "401", ThreadType: table.ONE_TO_ONE, DisplayName: "Not for me"},
		{ResultId: "402", ThreadType: table.GROUP_THREAD, DisplayName: "A group", CanViewerMessage: true},
		{ResultId: fmt.Sprint(me), ThreadType: table.ONE_TO_ONE, DisplayName: "Me", CanViewerMessage: true},
	}
	got, err := e.FindPeople("lan")
	if err != nil || got != `[{"id":"400","name":"Lan","picture":"","about":"Hanoi"},{"id":"402","name":"A group","picture":"","about":"","group":true}]` {
		t.Error(got, err)
	}
}

func TestANewChatIsEncrypted(t *testing.T) {
	e := open(t)
	e.take(people())
	var asked []string
	e.pretend = func(tasks []socket.Task) (*table.LSTable, error) {
		news := &table.LSTable{}
		for _, task := range tasks {
			asked = append(asked, task.GetLabel())
			if task.GetLabel() == "388" {
				news.LSIssueNewTask = []*table.LSIssueNewTask{{Context: 209, QueueName: "778", TaskValue: `{"thread_fbid":778}`}}
			}
		}
		return news, nil
	}
	if err := e.Meet("300"); err != nil {
		t.Fatal(err)
	}
	kind, listed := e.store.chatType(tuan)
	if fmt.Sprint(asked) != "[209 388 209]" || !kind.IsWhatsApp() {
		t.Error(asked, kind, listed)
	}
	if key, group, err := e.place(tuan); key != 778 || group != 95 || err != nil {
		t.Error(key, group, err)
	}
	if err := e.Meet("300"); err != nil || len(asked) != 3 {
		t.Error("they have met already", err, asked)
	}
}

func TestSearchDoesNotCareForAccents(t *testing.T) {
	e := open(t)
	fill(e)
	say := func(chat, at int64, sender int64, text string) {
		kind, _ := e.store.chatType(chat)
		if err := e.store.putMessage(message{Chat: chat, ID: fmt.Sprint("m", at), Sender: sender, TS: at, Kind: kindText, Text: text}, kind); err != nil {
			t.Fatal(err)
		}
	}
	say(mai, 6001, mai, "Đi ăn phở không?")
	say(mai, 6002, me, "phở à? được")
	say(mai, 6003, mai, "ok")
	say(900, 6004, mai, "ai ăn PHO")
	say(902, 6005, 902, "free pho")
	found := func(words, chat string) (ids string) {
		text, err := e.Search(words, chat, 10)
		var list []Hit
		if err != nil || json.Unmarshal([]byte(text), &list) != nil {
			t.Fatal(text, err)
		}
		for _, h := range list {
			ids += h.ID + " "
		}
		return
	}
	for words, ids := range map[string]string{"pho": "m6004 m6002 m6001 ", "ĂN phở": "m6004 m6001 ", "duoc": "m6002 ", "di an": "m6001 ", " ": "", "xyz": ""} {
		if got := found(words, ""); got != ids {
			t.Errorf("%q: %q instead of %q", words, got, ids)
		}
	}
	if got := found("pho", "200"); got != "m6002 m6001 " {
		t.Error(got)
	}
	if got := e.Depth("200", "m6001"); got != 3 || e.Depth("200", "nothing") != 0 {
		t.Error("depth", got)
	}
	if got := plainWords("ĐỨC " + strings.Repeat("ế", 2)); got != "duc ee" {
		t.Error(got)
	}
}
