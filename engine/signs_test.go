package engine

import (
	"context"
	"net/http"
	"net/http/httptest"
	"slices"
	"testing"
	"time"

	"go.mau.fi/whatsmeow/proto/waArmadilloApplication"
	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func (q *quiet) hears(what string) bool {
	q.lock.Lock()
	defer q.lock.Unlock()
	return slices.Contains(q.heard, what)
}

func (q *quiet) forget() {
	q.lock.Lock()
	defer q.lock.Unlock()
	q.heard = nil
}

func (e *Engine) ear() *quiet { return e.listener.(*quiet) }

// The list shows how far an own message has come. Up to 1.6.0 it was not told that the sending had ended, and went on showing "sending".
func TestTheListLearnsHowTheSendingWent(t *testing.T) {
	e := open(t)
	fill(e)
	m := message{Chat: tuan, ID: "77", Sender: me, TS: 9_000_000, Kind: kindText, Text: "hi", OTID: "77", State: stateSending}
	if err := e.store.putMessage(m, table.ENCRYPTED_OVER_WA_ONE_TO_ONE); err != nil {
		t.Fatal(err)
	}
	was := sendWithin
	sendWithin = 50 * time.Millisecond
	defer func() { sendWithin = was }()
	e.ear().forget()
	e.deliver(m, table.ENCRYPTED_OVER_WA_ONE_TO_ONE) // there is no connection
	if got := shown(t, e)["300"].Mark; got != "failed" || !e.ear().hears("chats") {
		t.Error(got, e.ear().heard)
	}
	e.ear().forget()
	if err := e.Again("300", "77"); err != nil {
		t.Fatal(err)
	}
	if !e.ear().hears("chats") {
		t.Error("it still says that this was not sent", e.ear().heard)
	}
	for range 100 { // it ends in the background
		if time.Sleep(10 * time.Millisecond); shown(t, e)["300"].Mark == "failed" {
			return
		}
	}
	t.Error("still sending")
}

func receipt(kind waTypes.ReceiptType, ids ...string) *events.Receipt {
	return &events.Receipt{MessageSource: waTypes.MessageSource{Chat: withTuan, Sender: withTuan}, MessageIDs: ids, Type: kind, Timestamp: time.UnixMilli(9_500_000)}
}

// The answer to a message may get lost, or the app is closed while it waits for it. Once the other phone says that it has the message, it was sent.
func TestWhatHasArrivedWasSent(t *testing.T) {
	for _, kind := range []waTypes.ReceiptType{waTypes.ReceiptTypeDelivered, waTypes.ReceiptTypeRead} {
		e := open(t)
		fill(e)
		for i, id := range []string{"76", "77"} {
			if err := e.store.putMessage(message{Chat: tuan, ID: id, Sender: me, TS: 9_000_000 + int64(i), Kind: kindText, Text: "hi", State: stateFailed}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE); err != nil {
				t.Fatal(err)
			}
		}
		e.ear().forget()
		e.secretRead(receipt(kind, "77"))
		list := messages(t, e, tuan)
		if list[0].State != stateFailed || list[1].State != stateSent || !e.ear().hears("chats") {
			t.Errorf("%v: %+v", kind, list)
		}
		if got := shown(t, e)["300"].Mark; got == "failed" {
			t.Error(kind, got)
		}
	}
}

// The other phone can be faster than the answer of the server.
func TestAReceiptThatComesBeforeTheAnswerStillCounts(t *testing.T) {
	e := open(t)
	fill(e)
	if err := e.store.putMessage(message{Chat: tuan, ID: "77", Sender: me, TS: 9_000_123, Kind: kindText, Text: "hi", State: stateSending}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE); err != nil {
		t.Fatal(err)
	}
	e.secretRead(receipt(waTypes.ReceiptTypeDelivered, "77"))
	e.secretRead(receipt(waTypes.ReceiptTypeRead, "77"))
	if err := e.store.settle(tuan, "77", "", 9_002_000, stateSent); err != nil { // the clock of the phone is slow
		t.Fatal(err)
	}
	if got := shown(t, e)["300"].Mark; got != "seen" {
		t.Error("it was read, and says", got)
	}
	if r := readers(t, e, "300")["300"]; r.UpTo != 9_002_000 || r.Got != 9_002_000 {
		t.Errorf("%+v", r)
	}
}

// Facebook's list can be ahead of the messages. An own one that stands last then hid that somebody has answered.
func TestNewsAfterAnOwnMessageAreUnread(t *testing.T) {
	e := open(t)
	fill(e)
	e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{{ThreadKey: mai, MessageId: "mid.1", SenderId: me, TimestampMs: 100_000, Text: "are you there?"}}})
	if shown(t, e)["200"].Unread {
		t.Error("one's own message is no news")
	}
	e.take(inbox(&table.LSDeleteThenInsertThread{ThreadKey: mai, ThreadType: table.ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 900_000, LastReadWatermarkTimestampMs: 100_000, Snippet: "yes", SnippetSenderContactId: mai}))
	if c := shown(t, e)["200"]; !c.Unread || c.Snippet != "yes" || c.Mine {
		t.Errorf("%+v", c)
	}
	// In an encrypted chat the two clocks differ a little.
	if err := e.store.putMessage(message{Chat: tuan, ID: "1", Sender: me, TS: 200_000, Kind: kindText, Text: "hi"}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE); err != nil {
		t.Fatal(err)
	}
	list := func(at int64) {
		e.take(inbox(&table.LSDeleteThenInsertThread{ThreadKey: listKey, ThreadType: table.ENCRYPTED_OVER_WA_ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: at, LastReadWatermarkTimestampMs: 4000}))
	}
	if list(200_700); shown(t, e)["300"].Unread {
		t.Error("that was one's own message")
	}
	if list(900_000); !shown(t, e)["300"].Unread {
		t.Error("something was said since")
	}
}

// What is gone from a chat is gone from the phone as well: the pictures, and also the voices, videos and files. Those stayed up to 1.6.0.
func TestWhatIsGoneLeavesNoFile(t *testing.T) {
	past := time.Now().UnixMilli() - 1000
	for name, one := range map[string]struct {
		chat, id string
		sender   int64
		parts    []string
		do       func(e *Engine) error
	}{
		"disappeared": {"300", "1", tuan, nil, func(e *Engine) error {
			_, _ = e.store.db.Exec(`UPDATE glassenger_messages SET expires = ? WHERE id = '1'`, past)
			e.vanish()
			return nil
		}},
		"taken back": {"300", "1", tuan, nil, func(e *Engine) error {
			e.takeSecret(revoke("2", tuan, withTuan, "1"))
			return nil
		}},
		"taken back in a normal chat": {"200", "mid.1", mai, []string{"mid.1#1"}, func(e *Engine) error {
			e.take(&table.LSTable{LSDeleteThenInsertMessage: []*table.LSDeleteThenInsertMessage{{ThreadKey: mai, MessageId: "mid.1", IsUnsent: true}}})
			return nil
		}},
		"deleted here":   {"300", "1", tuan, nil, func(e *Engine) error { return e.DeleteForMe("300", "1") }},
		"the whole chat": {"200", "mid.1", mai, []string{"mid.1#1"}, func(e *Engine) error { return e.DeleteChat("200") }},
	} {
		e := open(t)
		fill(e)
		answering(e)
		chat := number(one.chat)
		kind, _ := e.store.chatType(chat)
		var files []string
		for i, id := range append([]string{one.id}, one.parts...) {
			if err := e.store.putMessage(message{Chat: chat, ID: id, Sender: one.sender, TS: past + int64(i), Kind: kindVideo}, kind); err != nil {
				t.Fatal(err)
			}
			files = append(files, e.pictureFile(one.chat, id), e.wholeFile(one.chat, id))
		}
		other := e.wholeFile("900", one.id)
		for _, path := range append(files, other) {
			if _, err := e.keepCopy(file(t, "a", 9), path); err != nil {
				t.Fatal(err)
			}
		}
		if err := one.do(e); err != nil {
			t.Fatal(name, err)
		}
		for i, path := range files {
			if lies(path) {
				t.Error(name, "left file", i)
			}
		}
		if !lies(other) {
			t.Error(name, "took a file of another message")
		}
	}
}

// Whoever logs out leaves nothing, whichever table came with whichever version.
func TestForgetEmptiesEveryTable(t *testing.T) {
	e := open(t)
	fill(e)
	e.take(pollNews())
	for _, query := range []string{`INSERT INTO glassenger_delivered VALUES (200, 200, 5)`, `INSERT INTO glassenger_pins VALUES (200, 'mid.1', 5)`, `INSERT INTO glassenger_votes VALUES ('1', 1, 200, 5)`} {
		if _, err := e.store.db.Exec(query); err != nil {
			t.Fatal(err)
		}
	}
	e.lookedInto.Store(int64(900), true)
	e.finds.Store("cat", foundBefore{time.Now(), "[]"})
	e.store.closest(time.Now())
	if err := e.Forget(); err != nil {
		t.Fatal(err)
	}
	names, err := e.store.tables()
	if err != nil || len(names) < 15 {
		t.Fatal(names, err)
	}
	for _, name := range names {
		var left int
		if err := e.store.db.QueryRow(`SELECT count(*) FROM ` + name).Scan(&left); err != nil || left > 0 {
			t.Error(name, left, err)
		}
	}
	if _, known := e.lookedInto.Load(int64(900)); known {
		t.Error("the next account would not learn who is in its groups")
	}
	if _, known := e.finds.Load("cat"); known || e.store.close.list != nil {
		t.Error("something is still remembered")
	}
}

func TestTheListShowsWhatIsLeftAfterDeleting(t *testing.T) {
	e := open(t)
	fill(e)
	e.pretend = func([]socket.Task) (*table.LSTable, error) { return &table.LSTable{}, nil }
	e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{
		{ThreadKey: mai, MessageId: "mid.1", SenderId: me, TimestampMs: 6000, Text: "this stays"},
		{ThreadKey: mai, MessageId: "mid.2", SenderId: mai, TimestampMs: 7000, Text: "this goes"},
	}})
	if err := e.DeleteForMe("200", "mid.2"); err != nil {
		t.Fatal(err)
	}
	if c := shown(t, e)["200"]; c.Snippet != "this stays" || !c.Mine || c.Activity != 6000 {
		t.Errorf("%+v", c)
	}
	if err := e.DeleteForMe("200", "mid.1"); err != nil {
		t.Fatal(err)
	}
	if c, there := shown(t, e)["200"]; !there || c.Snippet != "" {
		t.Errorf("%+v", c)
	}
}

// Facebook only deletes a message as a whole, and it knows nothing of one that it never got.
func TestFacebookIsAskedToDeleteOnlyWhatIsMeant(t *testing.T) {
	e := open(t)
	fill(e)
	asked := make(chan string, 10)
	e.pretend = func(tasks []socket.Task) (*table.LSTable, error) {
		for _, task := range tasks {
			asked <- task.(*socket.DeleteMessageMeOnlyTask).MessageId
		}
		return &table.LSTable{}, nil
	}
	for id, state := range map[string]int{"mid.1": stateSent, "mid.1#1": stateSent, "local:9": stateFailed} {
		if err := e.store.putMessage(message{Chat: mai, ID: id, Sender: me, TS: 6000, Kind: kindPhoto, State: state}, table.ONE_TO_ONE); err != nil {
			t.Fatal(err)
		}
	}
	for _, one := range []struct{ id, want string }{{"local:9", ""}, {"mid.1#1", ""}, {"mid.1", "mid.1"}} {
		if err := e.DeleteForMe("200", one.id); err != nil {
			t.Fatal(err)
		}
		got := ""
		select {
		case got = <-asked:
		case <-time.After(100 * time.Millisecond):
		}
		if got != one.want {
			t.Errorf("%s: Facebook deletes %q", one.id, got)
		}
	}
	if list := messages(t, e, mai); len(list) != 0 {
		t.Error(list)
	}
}

func TestAChatIsNotUnreadForWhatHasDisappeared(t *testing.T) {
	e := open(t)
	fill(e)
	at := time.Now().Add(-time.Hour)
	e.takeSecret(lasting("1", "gone soon", at, 2*60*60, 0))
	if !shown(t, e)["300"].Unread {
		t.Fatal("it is new")
	}
	if _, err := e.store.db.Exec(`UPDATE glassenger_messages SET expires = 1 WHERE id = '1'`); err != nil {
		t.Fatal(err)
	}
	if c := shown(t, e)["300"]; c.Unread || c.Snippet != "" {
		t.Errorf("there is nothing to read: %+v", c)
	}
	e.takeSecret(encrypted("2", tuan, withTuan, at.Unix()+10, words("this stays")))
	e.takeSecret(lasting("3", "gone soon", at.Add(20*time.Second), 2*60*60, 0))
	if _, err := e.store.db.Exec(`UPDATE glassenger_messages SET expires = 1 WHERE id = '3'`); err != nil {
		t.Fatal(err)
	}
	if c := shown(t, e)["300"]; !c.Unread || c.Snippet != "this stays" {
		t.Errorf("there is one left: %+v", c)
	}
}

func TestSomebodyTypesUntilTheySayIt(t *testing.T) {
	e := open(t)
	fill(e)
	writes := func(chat, who int64, on bool) *table.LSTable {
		return &table.LSTable{LSUpdateTypingIndicator: []*table.LSUpdateTypingIndicator{{ThreadKey: chat, SenderId: who, IsTyping: on}}}
	}
	e.typing(writes(900, mai, true))
	e.ear().forget()
	e.typing(writes(900, tuan, false))
	if e.TypingWho("900") == "[]" || e.ear().hears("quiet900 300") {
		t.Error("somebody else is still at it")
	}
	e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{{ThreadKey: 900, MessageId: "mid.1", SenderId: tuan, TimestampMs: 9000, Text: "me too"}}})
	if e.TypingWho("900") == "[]" {
		t.Error("that was not from the one who types")
	}
	e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{{ThreadKey: 900, MessageId: "mid.2", SenderId: mai, TimestampMs: 9001, Text: "there it is"}}})
	if e.TypingWho("900") != "[]" || !e.ear().hears("quiet900 200") {
		t.Error("they have said it")
	}

	// One's own other device types as well, and in an encrypted chat it says so to this one.
	e.secretPresence(&events.ChatPresence{MessageSource: waTypes.MessageSource{Chat: withTuan, Sender: withTuan}, State: waTypes.ChatPresenceComposing})
	e.secretPresence(&events.ChatPresence{MessageSource: waTypes.MessageSource{Chat: withTuan, Sender: waTypes.JID{User: "100", Server: waTypes.MessengerServer}}, State: waTypes.ChatPresenceComposing})
	if e.TypingWho("300") == "[]" {
		t.Error("the other one still types")
	}
	e.takeSecret(encrypted("1", tuan, withTuan, 20, words("hi")))
	if e.TypingWho("300") != "[]" || !e.ear().hears("quiet300 300") {
		t.Error("they have said it, encrypted")
	}
}

// With a reaction in a normal chat comes the time of the message, so one to an older message was no news.
func TestAReactionIsAsNewAsItIs(t *testing.T) {
	e := open(t)
	fill(e)
	begun := time.Now().UnixMilli()
	old := begun - 3*day
	_ = e.store.putMessage(message{Chat: mai, ID: "mid.1", Sender: me, TS: old, Kind: kindText, Text: "hello?"}, table.ONE_TO_ONE)
	put := func(emoji string) []*table.LSUpsertReaction {
		return []*table.LSUpsertReaction{{ThreadKey: mai, MessageId: "mid.1", ActorId: mai, Reaction: emoji, TimestampMs: old}}
	}
	page := func(emoji string) *table.LSTable {
		return &table.LSTable{
			LSUpsertMessage:  []*table.LSUpsertMessage{{ThreadKey: mai, MessageId: "mid.1", SenderId: me, TimestampMs: old, Text: "hello?"}},
			LSUpsertReaction: put(emoji),
		}
	}
	if e.take(page("😮")); len(reacted(t, e, begun-1)) != 0 {
		t.Error("an old page tells nothing new")
	}
	if e.take(&table.LSTable{LSUpsertReaction: put("❤")}); len(reacted(t, e, begun-1)) != 1 {
		t.Error("nobody was told of it")
	}
	if e.take(page("❤")); len(reacted(t, e, begun-1)) != 1 {
		t.Error("the page that came afterwards made it old")
	}
}

// Messenger's phones say in thousandths when a timer was set, the library in seconds. Read as they are, a later change looked older.
func TestTheLatestTimerCountsInWhateverUnit(t *testing.T) {
	e := open(t)
	fill(e)
	now := time.Now()
	if err := e.here(tuan, `UPDATE glassenger_chats SET timer = 3600, timer_at = ? WHERE id = ?`, now.Add(-time.Hour).UnixMilli(), tuan); err != nil { // see SetTimer
		t.Fatal(err)
	}
	off := lasting("7", "", now, 0, now.Unix())
	off.Message = nil
	e.takeSecret(off)
	if got := shown(t, e)["300"].Timer; got != 0 {
		t.Error("the other one has turned it off, and here it is", got)
	}
}

// Whoever wants to use a connection looks under the lock whether it was ended. Between the two, a line could begin that nobody closed.
func TestNothingBeginsWhileItStops(t *testing.T) {
	e := open(t)
	ctx, cancel := context.WithCancel(t.Context())
	e.stop = func() {
		if e.lock.TryLock() {
			e.lock.Unlock()
			t.Error("somebody could begin something now")
		}
		cancel()
	}
	e.Stop()
	if ctx.Err() == nil {
		t.Error("it goes on")
	}
}

func TestACutPictureIsNoPicture(t *testing.T) {
	var size int
	server := httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) { _, _ = w.Write(make([]byte, size)) }))
	defer server.Close()
	trusting(t, server)
	size = largestPicture
	if data, err := fetchPlain(t.Context(), server.URL); err != nil || len(data) != size {
		t.Error(len(data), err)
	}
	size++
	if data, err := fetchPlain(t.Context(), server.URL); err == nil {
		t.Error("cut off, and taken for a whole one", len(data))
	}
}

// Encrypted messages carry whole seconds. The second one of a second was taken for the first: neither unread nor told, and in no certain order.
func TestTwoMessagesInOneSecond(t *testing.T) {
	e := open(t)
	fill(e)
	e.takeSecret(encrypted("9", tuan, withTuan, 5000, words("one")))
	first := messages(t, e, tuan)[0]
	e.Seen("300")
	if shown(t, e)["300"].Unread {
		t.Fatal("it was read")
	}
	e.takeSecret(encrypted("8", tuan, withTuan, 5000, words("two")))
	e.takeSecret(encrypted("7", tuan, withTuan, 5000, words("three")))
	list := messages(t, e, tuan)
	if len(list) != 3 || list[0].Text != "one" || list[1].Text != "two" || list[2].Text != "three" || list[0].TS != first.TS || list[1].TS <= first.TS || list[2].TS <= list[1].TS || list[2].TS >= 5_001_000 {
		t.Errorf("%+v", list)
	}
	if c := shown(t, e)["300"]; !c.Unread || c.Snippet != "three" {
		t.Errorf("%+v", c)
	}
	// Another device tells by the second as well.
	e.readElsewhere(waTypes.MessageInfo{MessageSource: waTypes.MessageSource{Sender: waTypes.JID{User: "100", Server: waTypes.MessengerServer}}}, readNote("300", 5000))
	if shown(t, e)["300"].Unread {
		t.Error("all of it was read there")
	}
	e.takeSecret(encrypted("8", tuan, withTuan, 5000, words("two"))) // it comes once more
	if list = messages(t, e, tuan); len(list) != 3 || list[1].Text != "two" || shown(t, e)["300"].Unread {
		t.Errorf("%+v", list)
	}
}

func readNote(chat string, second int64) *waArmadilloApplication.Armadillo_ApplicationData_MetadataSyncNotification {
	type action = waArmadilloApplication.Armadillo_ApplicationData_MetadataSyncAction
	return &waArmadilloApplication.Armadillo_ApplicationData_MetadataSyncNotification{Actions: []*action{{
		ActionType: &waArmadilloApplication.Armadillo_ApplicationData_MetadataSyncAction_ChatAction{ChatAction: &waArmadilloApplication.Armadillo_ApplicationData_MetadataSyncAction_SyncChatAction{
			ChatID: proto.String(chat),
			Action: &waArmadilloApplication.Armadillo_ApplicationData_MetadataSyncAction_SyncChatAction_ChatRead{ChatRead: &waArmadilloApplication.Armadillo_ApplicationData_MetadataSyncAction_SyncChatAction_ActionChatRead{
				Read: proto.Bool(true), MessageRange: &waArmadilloApplication.Armadillo_ApplicationData_MetadataSyncAction_SyncActionMessageRange{LastMessageTimestamp: proto.Int64(second)},
			}},
		}},
	}}}
}
