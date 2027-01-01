package engine

import (
	"fmt"
	"slices"
	"strings"
	"testing"
	"time"

	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"

	"go.mau.fi/mautrix-meta/pkg/messagix/securehistory"
	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// What went wrong once, up to 1.4.6.

func TestSomebodyTakesAMessageBackInANormalChat(t *testing.T) {
	e := open(t)
	blob := func(id string) *table.LSInsertBlobAttachment {
		return &table.LSInsertBlobAttachment{ThreadKey: tuan, MessageId: "mid.$a", AttachmentFbid: id, AttachmentType: table.AttachmentTypeImage, PreviewUrl: "https://p/" + id}
	}
	put := func() {
		e.take(&table.LSTable{
			LSInsertMessage:        []*table.LSInsertMessage{{ThreadKey: tuan, MessageId: "mid.$a", SenderId: tuan, TimestampMs: 5}},
			LSInsertBlobAttachment: []*table.LSInsertBlobAttachment{blob("1"), blob("2")},
		})
	}
	for name, news := range map[string]*table.LSTable{
		"live": {LSDeleteThenInsertMessage: []*table.LSDeleteThenInsertMessage{{ThreadKey: tuan, MessageId: "mid.$a", SenderId: tuan, TimestampMs: 5, IsUnsent: true}}},
		"in a page": {
			LSInsertNewMessageRange: []*table.LSInsertNewMessageRange{{ThreadKey: tuan}},
			LSUpsertMessage:         []*table.LSUpsertMessage{{ThreadKey: tuan, MessageId: "mid.$a", SenderId: tuan, TimestampMs: 5, IsUnsent: true}},
		},
	} {
		put()
		if list := messages(t, e, tuan); len(list) != 2 || list[0].URL == "" {
			t.Fatalf("%s: %+v", name, list)
		}
		e.take(news)
		if list := messages(t, e, tuan); len(list) != 1 || list[0].Kind != kindUnsent || list[0].URL != "" {
			t.Errorf("%s: %+v", name, list)
		}
		_, _ = e.store.db.Exec(`DELETE FROM glassenger_messages`)
	}
}

func TestAnEditIsToldToTheOpenChat(t *testing.T) {
	e := open(t)
	e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{{ThreadKey: tuan, MessageId: "mid.$a", SenderId: tuan, TimestampMs: 5, Text: "one"}}})
	q := e.listener.(*quiet)
	q.heard = nil
	e.take(&table.LSTable{LSEditMessage: []*table.LSEditMessage{{MessageID: "mid.$a", Text: "two", EditCount: 1}}})
	if messages(t, e, tuan)[0].Text != "two" || !slices.Contains(q.heard, "messages300") {
		t.Error(q.heard)
	}
}

func TestAPageWithoutItsRangeIsStored(t *testing.T) {
	e := open(t)
	e.take(&table.LSTable{LSUpsertMessage: []*table.LSUpsertMessage{{ThreadKey: tuan, MessageId: "mid.$a", SenderId: tuan, TimestampMs: 5, Text: "one"}}})
	if len(messages(t, e, tuan)) != 1 {
		t.Error("it was dropped")
	}
}

func TestTheBackupLagsBehind(t *testing.T) {
	e := open(t)
	backup := func(id string, by, at int64, text string, more map[string]*securehistory.DecryptedProtobuf) {
		m, _ := fromArchive(&securehistory.DecryptedMessage{Message: packed(t, id, by, at, content(words(text))), Supplementals: more}, mai)
		if err := e.store.putMessage(m, table.ENCRYPTED_OVER_WA_ONE_TO_ONE); err != nil {
			t.Fatal(err)
		}
	}
	e.takeSecret(encrypted("1", me, withMai, 10, words("hi")))
	e.takeSecret(encrypted("2", mai, withMai, 20, reaction("1", "❤")))
	e.takeSecret(encrypted("3", mai, withMai, 30, reaction("1", "😂")))
	heart := map[string]*securehistory.DecryptedProtobuf{"a": packed(t, "2", mai, 20000, content(reaction("1", "❤")))}
	backup("1", me, 10432, "hi", heart)
	if r := messages(t, e, mai)[0].Reactions; len(r) != 1 || r[0].Emoji != "😂" {
		t.Error("the newer reaction", r)
	}
	e.takeSecret(encrypted("4", mai, withMai, 40, reaction("1", "")))
	backup("1", me, 10432, "hi", heart)
	if r := messages(t, e, mai)[0].Reactions; len(r) != 0 {
		t.Error("it was taken back", r)
	}

	e.secretRead(&events.Receipt{MessageSource: waTypes.MessageSource{Chat: withMai, Sender: withMai}, MessageIDs: []string{"1"}, Type: waTypes.ReceiptTypeRead, Timestamp: time.Unix(50, 0)})
	backup("1", me, 10432, "hi", nil)
	var upTo int64
	_ = e.store.db.QueryRow(`SELECT upto FROM glassenger_reads WHERE person = ?`, mai).Scan(&upTo)
	if at := messages(t, e, mai)[0].TS; at > upTo {
		t.Error("it was seen, and still is", at, upTo)
	}

	e.takeSecret(encrypted("5", mai, withMai, 60, words("away with it")))
	if err := e.DeleteForMe("200", "5"); err != nil {
		t.Fatal(err)
	}
	backup("5", mai, 60432, "away with it", nil)
	if list := messages(t, e, mai); len(list) != 1 {
		t.Errorf("it came back: %+v", list)
	}
}

func TestAnArchivedChatWithSomethingNewStays(t *testing.T) {
	e := open(t)
	now := time.Now().UnixMilli()
	row := func(at int64) *table.LSDeleteThenInsertThread {
		return &table.LSDeleteThenInsertThread{ThreadKey: mai, ThreadType: table.ENCRYPTED_OVER_WA_ONE_TO_ONE, FolderName: "archived", LastActivityTimestampMs: at, LastReadWatermarkTimestampMs: now - 100000}
	}
	e.take(inbox(row(now - 100000)))
	if _, there := shown(t, e)["200"]; there {
		t.Error("it is archived")
	}
	e.takeSecret(encrypted("1", mai, withMai, now/1000, words("hi")))
	e.take(inbox(row(now)))
	if c, there := shown(t, e)["200"]; !there || !c.Unread {
		t.Error("there is something new in it")
	}
}

func TestTheOldChatGoesAndTheEncryptedOneStays(t *testing.T) {
	e := open(t)
	e.takeSecret(encrypted("1", mai, withMai, time.Now().Unix(), words("hi")))
	e.take(&table.LSTable{LSDeleteThread: []*table.LSDeleteThread{{ThreadKey: mai}}})
	if _, there := shown(t, e)["200"]; !there {
		t.Error("it is gone")
	}
}

func TestACallIsConfirmedWhoeverEndsIt(t *testing.T) {
	e := open(t)
	call := func(kind string, who int64) *events.FBCallEvent {
		return &events.FBCallEvent{ID: "x" + kind, ParentID: "p", Chat: withMai, Actor: waTypes.JID{User: fmt.Sprint(who), Server: waTypes.MessengerServer}, EventType: kind, CallType: "voice", Timestamp: time.Now()}
	}
	if !e.takeCall(call("missed", mai)) || !e.takeCall(call("ended", me)) {
		t.Error("it would come again and again")
	}
}

// After a break Facebook tells only the end of a chat. What was said before that has to be asked for.
func TestAHoleInAChatIsFilled(t *testing.T) {
	e := open(t)
	e.take(people())
	e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{{ThreadKey: tuan, MessageId: "mid.$001", SenderId: tuan, TimestampMs: 1000, Text: "1"}}})
	page := func(from, to int, more bool) *table.LSTable {
		news := &table.LSTable{LSInsertNewMessageRange: []*table.LSInsertNewMessageRange{{
			ThreadKey: tuan, MinTimestampMs: int64(from * 1000), MinMessageId: fmt.Sprintf("mid.$%03d", from), MaxTimestampMs: int64(to * 1000), MaxMessageId: fmt.Sprintf("mid.$%03d", to), HasMoreBefore: more,
		}}}
		for i := from; i <= to; i++ {
			news.LSUpsertMessage = append(news.LSUpsertMessage, &table.LSUpsertMessage{ThreadKey: tuan, MessageId: fmt.Sprintf("mid.$%03d", i), SenderId: tuan, TimestampMs: int64(i * 1000), Text: fmt.Sprint(i)})
		}
		return news
	}
	asked := 0
	e.pretend = func(tasks []socket.Task) (*table.LSTable, error) {
		asked++
		if task, ok := tasks[0].(*socket.FetchMessagesTask); ok {
			first := int(task.ReferenceTimestampMs/1000) - 10
			return page(max(1, first), int(task.ReferenceTimestampMs/1000)-1, first > 1), nil
		}
		return page(21, 30, true), nil
	}
	e.take(&table.LSTable{LSDeleteThenInsertThread: []*table.LSDeleteThenInsertThread{{ThreadKey: tuan, ThreadType: table.ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 30_000}}})
	e.catchUp(tuan)
	if list := messages(t, e, tuan); len(list) != 30 {
		t.Errorf("%d of 30 are there", len(list))
	}
	if asked != 3 {
		t.Error("asked", asked)
	}
	var holes int
	if _ = e.store.db.QueryRow(`SELECT count(*) FROM glassenger_holes`).Scan(&holes); holes != 0 {
		t.Error("the hole is still written down")
	}
}

func TestTextsGoOutInTheirOrder(t *testing.T) {
	e := open(t)
	wait1, done1 := e.inTurn(mai, sendWithin)
	wait2, done2 := e.inTurn(mai, sendWithin)
	other, doneOther := e.inTurn(tuan, sendWithin)
	wait1()
	other() // another chat does not wait
	doneOther()
	second := make(chan bool)
	go func() { wait2(); close(second) }()
	select {
	case <-second:
		t.Error("the second went first")
	case <-time.After(30 * time.Millisecond):
	}
	done1()
	<-second
	done2()
	if len(e.turns) != 0 {
		t.Error("left over", len(e.turns))
	}
}

func TestOwnMessagesAreFoundWithoutReadingTheWholeChat(t *testing.T) {
	e := open(t)
	for _, query := range []string{
		`DELETE FROM glassenger_messages WHERE chat = 1 AND otid = '5' AND otid <> '' AND id <> '7'`,
		`SELECT chat FROM glassenger_messages WHERE id = '7'`,
		`DELETE FROM glassenger_messages WHERE chat = 1 AND id > '7' || '#' AND id < '7' || '$'`,
	} {
		rows, err := e.store.db.Query("EXPLAIN QUERY PLAN " + query)
		if err != nil {
			t.Fatal(err)
		}
		for rows.Next() {
			var a, b, c int
			var how string
			_ = rows.Scan(&a, &b, &c, &how)
			if !strings.Contains(how, "otid=") && !strings.Contains(how, "id=") && !strings.Contains(how, "id>") {
				t.Error(query, how)
			}
		}
		_ = rows.Close()
	}
}
