package engine

import (
	"context"
	"database/sql"
	"encoding/json"
	"fmt"
	"path/filepath"
	"slices"
	"strings"
	"testing"
	"time"

	"go.mau.fi/whatsmeow"
	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"

	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func search(t *testing.T, e *Engine, words, chat, from, kind string, since, until int64) (ids string) {
	t.Helper()
	text, err := e.SearchWith(words, chat, from, kind, since, until, 50)
	var list []Hit
	if err != nil || json.Unmarshal([]byte(text), &list) != nil {
		t.Fatal(text, err)
	}
	for _, h := range list {
		ids += h.ID + " "
	}
	return ids
}

func indexed(t *testing.T, e *Engine) (count int) {
	t.Helper()
	if err := e.store.db.QueryRow(`SELECT count(*) FROM glassenger_words`).Scan(&count); err != nil {
		t.Fatal(err)
	}
	return count
}

func put1(t *testing.T, e *Engine, chat int64, id string, sender, ts int64, kind, text string) {
	t.Helper()
	if err := e.store.putMessage(message{Chat: chat, ID: id, Sender: sender, TS: ts, Kind: kind, Text: text}, table.ONE_TO_ONE); err != nil {
		t.Fatal(err)
	}
}

func TestTheSearchFollowsWhatBecomesOfAMessage(t *testing.T) {
	for name, whole := range map[string]bool{"index": true, "while it is made": false} {
		t.Run(name, func(t *testing.T) {
			e := open(t)
			e.take(people())
			put1(t, e, mai, "a", mai, 1000, kindText, "Đức ơi")
			put1(t, e, mai, "b", me, 2000, kindText, "duc day")
			put1(t, e, mai, "c", mai, 3000, kindPhoto, "")
			put1(t, e, mai, "once", mai, 4000, kindOnce, "duc secret")
			put1(t, e, mai, "locked", mai, 5000, kindLocked, "duc locked")
			put1(t, e, mai, "seen", mai, 6000, kindPhoto, "duc once only")
			if _, err := e.store.db.Exec(`UPDATE glassenger_messages SET once = 1 WHERE id = 'seen'`); err != nil {
				t.Fatal(err)
			}
			e.indexed.Store(whole)
			is := func(words, want string) {
				t.Helper()
				if got := search(t, e, words, "", "", "", 0, 0); got != want {
					t.Errorf("%q: %q instead of %q", words, got, want)
				}
			}
			is("DUC", "b a ")
			if _, err := e.store.db.Exec(`UPDATE glassenger_messages SET text = 'Huế', ts = 9000 WHERE id = 'a'`); err != nil {
				t.Fatal(err)
			}
			is("duc", "b ")
			is("hue", "a ")
			// Given another ID by Facebook.
			if err := e.store.settle(mai, "b", "mid.b", 0, stateSent); err != nil {
				t.Fatal(err)
			}
			is("duc", "mid.b ")
			// Taken back.
			if err := e.store.write(func(tx *sql.Tx) error { return erase(tx, mai, "mid.b") }); err != nil {
				t.Fatal(err)
			}
			is("duc", "")
			// Gone by itself: not told any more, even before it is swept away.
			put1(t, e, mai, "d", mai, 7000, kindText, "duc soon gone")
			if _, err := e.store.db.Exec(`UPDATE glassenger_messages SET expires = 1 WHERE id = 'd'`); err != nil {
				t.Fatal(err)
			}
			is("duc", "")
			if e.Depth("200", "d") != 0 || e.Depth("200", "c") != 5 {
				t.Error("depth", e.Depth("200", "d"), e.Depth("200", "c"))
			}
			if _, err := e.store.db.Exec(`DELETE FROM glassenger_messages WHERE id = 'd'`); err != nil {
				t.Fatal(err)
			}
			if n := indexed(t, e); n != 1 {
				t.Error("only the word from Huế is left:", n)
			}
			if _, err := e.store.forget(mai); err != nil {
				t.Fatal(err)
			}
			if n := indexed(t, e); n != 0 {
				t.Error("the chat is gone:", n)
			}
			put1(t, e, mai, "e", mai, time.Now().UnixMilli()+1000, kindText, "duc again")
			if err := e.Forget(); err != nil {
				t.Fatal(err)
			}
			if n := indexed(t, e); n != 0 {
				t.Error("logged out:", n)
			}
		})
	}
}

func TestASearchCanLeaveThingsOut(t *testing.T) {
	e := open(t)
	e.take(people())
	put1(t, e, mai, "a", mai, 1000, kindText, "pho at noon")
	put1(t, e, mai, "b", me, 2000, kindText, "pho tonight")
	put1(t, e, mai, "c", mai, 3000, kindPhoto, "pho")
	put1(t, e, mai, "d", mai, 4000, kindPhoto, "")
	put1(t, e, tuan, "e", tuan, 5000, kindFile, "menu pho.pdf")
	e.indexed.Store(true)
	for _, c := range []struct {
		words, chat, from, kind string
		since, until            int64
		want                    string
	}{
		{words: "pho", from: "200", want: "c a "},
		{words: "pho", kind: kindPhoto, want: "c "},
		{words: "pho", since: 2000, until: 3000, want: "c b "},
		{words: "pho", chat: "300", want: "e "},
		{kind: kindPhoto, want: "d c "},
		{from: "100", want: "b "},
		{words: " ", want: ""},
		{chat: "200", want: ""},
	} {
		if got := search(t, e, c.words, c.chat, c.from, c.kind, c.since, c.until); got != c.want {
			t.Errorf("%+v: %q", c, got)
		}
	}
	// A photo without words says what it is.
	text, _ := e.SearchWith("", "", "", kindPhoto, 0, 0, 1)
	if !strings.Contains(text, `"text":"Photo"`) {
		t.Error(text)
	}
}

// What an earlier version wrote gets its words in the background, in steps, and can be searched all the while.
func TestTheWordsOfAnEarlierVersionAreAdded(t *testing.T) {
	dir := t.TempDir()
	db, err := sql.Open("sqlite3", filepath.Join(dir, "glassenger.db"))
	if err != nil {
		t.Fatal(err)
	}
	// As 1.9.0 has made it: without what came later.
	later := []string{"muted_calls", "names_muted", "knocked", "asks", "no_picture", "once"}
	if _, err = db.Exec(schema + changes); err != nil {
		t.Fatal(err)
	}
	for _, c := range laterColumns {
		if !slices.Contains(later, c.column) {
			if _, err = db.Exec("ALTER TABLE " + c.table + " ADD COLUMN " + c.column + " " + c.kind); err != nil {
				t.Fatal(err)
			}
		}
	}
	forever := time.Now().Add(time.Hour).UnixMilli()
	if _, err = db.Exec(manageSchema+extras+`
		INSERT INTO glassenger_chats (id, type, folder, activity, muted) VALUES (200, 1, 'inbox', 5000, -1), (300, 1, 'inbox', 4000, ?1), (901, 1, 'pending', 3000, 0);
		INSERT INTO glassenger_people (id, name) VALUES (200, 'Mai Pham'), (300, 'Tuan Le');
		WITH RECURSIVE n(i) AS (SELECT 0 UNION ALL SELECT i + 1 FROM n WHERE i < 1199) INSERT INTO glassenger_messages (chat, id, sender, ts, kind, text) SELECT 200, 'm' || i, 200, i, 'Text', 'số ' || i FROM n;
		INSERT INTO glassenger_notes VALUES ('self', '100'), ('tidied', '1');`, forever); err != nil {
		t.Fatal(err)
	}
	_ = db.Close()
	e, err := Open(dir, &quiet{})
	if err != nil {
		t.Fatal(err)
	}
	defer shutAll(e)
	list := shown(t, e)
	if !list["200"].CallsMuted || list["200"].MutedUntil != -1 || !list["300"].CallsMuted || list["300"].MutedUntil != forever || list["200"].NamesMuted {
		t.Errorf("muting has always muted both: %+v %+v", list["200"], list["300"])
	}
	if e.Knocks() != 1 {
		t.Error("knocks", e.Knocks())
	}
	if got := search(t, e, "so 1199", "", "", "", 0, 0); got != "m1199 " {
		t.Error("before the index is whole:", got)
	}
	for deadline := time.Now().Add(5 * time.Second); !e.indexed.Load(); time.Sleep(10 * time.Millisecond) {
		if time.Now().After(deadline) {
			t.Fatal("never done", e.Log())
		}
	}
	if n := indexed(t, e); n != 1200 {
		t.Error(n)
	}
	if got := search(t, e, "so 1199", "", "", "", 0, 0); got != "m1199 " {
		t.Error("with the index:", got)
	}
	e.indexOld(context.Background(), 0) // and there is nothing left to do
	if e.store.note(indexNote) != "all" || indexed(t, e) != 1200 {
		t.Error(e.store.note(indexNote))
	}
}

func TestKnocksAreCountedUntilTheListIsLookedAt(t *testing.T) {
	e := open(t)
	_, say := answering(e)
	fill(e)
	if e.Knocks() != 1 || !e.ear().hears("knocks") {
		t.Fatal("one asks", e.Knocks())
	}
	e.ear().forget()
	// A look by itself, to have the number, is nobody looking.
	if e.fetchAside(asideRequests, false) != nil || e.Knocks() != 1 || e.ear().hears("knocks") {
		t.Error("nobody has looked", e.Knocks())
	}
	say.LSDeleteThenInsertThread = []*table.LSDeleteThenInsertThread{{ThreadKey: 903, ThreadType: table.ONE_TO_ONE, FolderName: "pending", ThreadName: "Another", LastActivityTimestampMs: 100}}
	if e.FetchAside(asideRequests, false) != nil || e.Knocks() != 0 || !e.ear().hears("knocks") {
		t.Error("they were looked at, and those that came with the answer", e.Knocks())
	}
	*say = table.LSTable{}
	knock := func(key int64) {
		e.take(&table.LSTable{LSDeleteThenInsertThread: []*table.LSDeleteThenInsertThread{{ThreadKey: key, ThreadType: table.ONE_TO_ONE, FolderName: "pending", LastActivityTimestampMs: time.Now().UnixMilli()}}})
	}
	knock(904)
	knock(901) // seen already, and says more
	if e.Knocks() != 1 {
		t.Error("only the new one", e.Knocks())
	}
	if err := e.Block("904", true); err != nil || e.Knocks() != 0 {
		t.Error("blocked", err, e.Knocks())
	}
	if err := e.DeleteChat("901"); err != nil {
		t.Fatal(err)
	}
	time.Sleep(2 * time.Millisecond)
	knock(901)
	if e.Knocks() != 1 {
		t.Error("declined, and asks again", e.Knocks())
	}
}

func TestRestrictedChatsLieBesideAndLearnNothing(t *testing.T) {
	e := open(t)
	asked, _ := answering(e)
	fill(e)
	e.take(&table.LSTable{LSDeleteThenInsertThread: []*table.LSDeleteThenInsertThread{
		{ThreadKey: 905, ThreadType: table.ONE_TO_ONE, FolderName: "restricted", ThreadName: "Loud", LastActivityTimestampMs: 500},
		{ThreadKey: 906, ThreadType: table.ONE_TO_ONE, FolderName: "salsa_restricted", ThreadName: "Louder", LastActivityTimestampMs: 400},
	}})
	if got := names(asideChats(t, e)); got != "Stranger:requests Prize:spam Loud:restricted Louder:restricted " {
		t.Error(got)
	}
	if !e.store.isRequest(905) || e.showsTyping(906, table.ONE_TO_ONE) || e.Knocks() != 1 {
		t.Error("they must not learn that one looks")
	}
	e.letIn(905)
	if len(*asked) != 0 {
		t.Error("answering lifts no restriction", *asked)
	}
}

func TestEveryListBesideTheChatsHasItsNextPage(t *testing.T) {
	e := open(t)
	asked, say := answering(e)
	for which, keys := range asideKeys {
		var ranges []*table.LSUpsertSyncGroupThreadsRange
		for _, key := range keys {
			for _, group := range []int64{1, 95} {
				ranges = append(ranges, &table.LSUpsertSyncGroupThreadsRange{SyncGroup: group, ParentThreadKey: key, MinThreadKey: -key * group, MinLastActivityTimestampMS: 1000 - key, HasMoreBefore: true})
			}
		}
		say.LSUpsertSyncGroupThreadsRange = ranges
		if err := e.FetchAside(which, false); err != nil {
			t.Fatal(err)
		}
		*asked, say.LSUpsertSyncGroupThreadsRange = nil, nil
		if err := e.FetchAside(which, true); err != nil {
			t.Fatal(err)
		}
		got := fmt.Sprint(*asked)
		for _, key := range keys {
			for _, group := range []int64{1, 95} {
				want := fmt.Sprintf(`"parent_thread_key":%d,"reference_thread_key":%d,"reference_activity_timestamp":%d`, key, -key*group, 1000-key)
				if !strings.Contains(got, want) {
					t.Error(which, "goes on where it was", want, got)
				}
			}
		}
		if len(*asked) != 2*len(keys) {
			t.Error(which, got)
		}
	}
}

func TestChatsBegunBesideOthersBelongToTheirCommunity(t *testing.T) {
	e := open(t)
	e.take(inbox(
		&table.LSDeleteThenInsertThread{ThreadKey: 27, ThreadType: communityChat, ThreadName: "Garden Club", FolderName: "community", LastActivityTimestampMs: 50},
		&table.LSDeleteThenInsertThread{ThreadKey: 28, ThreadType: table.COMMUNITY_GROUP, ThreadName: "Main chat", FolderName: "community", LastActivityTimestampMs: 60, ParentThreadKey: 27},
		&table.LSDeleteThenInsertThread{ThreadKey: 29, ThreadType: table.COMMUNITY_SUB_THREAD, ThreadName: "Roses", FolderName: "community", LastActivityTimestampMs: 70, ParentThreadKey: 27},
		&table.LSDeleteThenInsertThread{ThreadKey: 30, ThreadType: communityChat, ThreadName: "Alone", FolderName: "community", LastActivityTimestampMs: 40},
	))
	if list := shown(t, e); len(list) != 3 || list["29"].Name != "Garden Club · Roses" || !list["29"].Group || list["30"].Name != "Alone" {
		t.Errorf("%+v", list)
	}
	if got := fmt.Sprint(e.store.communityChats(12)); got != "[29 28 30]" {
		t.Error("asked for", got)
	}
	for _, chat := range []string{"28", "29", "30"} {
		if _, group, err := e.place(number(chat)); err != nil || group != 104 || e.showsTyping(number(chat), e.kindOf(number(chat))) {
			t.Error(chat, group, err)
		}
	}
}

func TestCallsAndNamesAreMutedAlone(t *testing.T) {
	e := open(t)
	asked, _ := answering(e)
	fill(e)
	mutes := func() (bool, bool, bool, int64) {
		c := shown(t, e)["900"]
		return c.Muted, c.CallsMuted, c.NamesMuted, c.MutedUntil
	}
	is := func(muted, calls, named bool, until int64) {
		t.Helper()
		if a, b, c, d := mutes(); a != muted || b != calls || c != named || d != until {
			t.Error(a, b, c, d)
		}
	}
	if err := e.MuteCalls("900", true); err != nil {
		t.Fatal(err)
	}
	is(false, true, false, 0)
	if len(*asked) != 1 || !strings.HasPrefix((*asked)[0], "229 ") || !strings.Contains((*asked)[0], `"mute_calls_expire_time_ms":-1`) {
		t.Error(*asked)
	}
	if err := e.MuteNames("900", true); err != nil {
		t.Fatal(err)
	}
	is(false, true, true, 0)
	if err := e.MuteUntil("900", -1); err != nil {
		t.Fatal(err)
	}
	is(true, true, true, -1)
	if err := e.MuteUntil("900", 0); err != nil {
		t.Fatal(err)
	}
	is(false, false, true, 0)
	if err := e.MuteNames("900", false); err != nil {
		t.Fatal(err)
	}
	is(false, false, false, 0)
	// What Messenger says about names counts until something else was chosen here.
	row := func(muted, calls, named int64) {
		e.take(&table.LSTable{LSUpdateOrInsertThread: []*table.LSUpdateOrInsertThread{{ThreadKey: 900, ThreadType: table.GROUP_THREAD, ThreadName: "Trip", FolderName: "inbox",
			LastActivityTimestampMs: 3000, MuteExpireTimeMs: muted, MuteCallsExpireTimeMs: calls, MuteMentionExpireTimeMs: named}}})
	}
	row(0, -1, -1)
	is(false, true, false, 0)
	if _, err := e.store.db.Exec(`UPDATE glassenger_chats SET names_muted = 0 WHERE id = 900`); err != nil {
		t.Fatal(err)
	}
	is(false, true, true, 0)
	row(5, 5, 0) // long over
	is(false, false, false, 0)
}

func TestAGroupWithoutAPictureIsNotAskedForAgain(t *testing.T) {
	e := open(t)
	fill(e)
	if _, err := e.store.db.Exec(`UPDATE glassenger_chats SET detour = ?, picture = '' WHERE id = 900`, detourPath+"?x=1"); err != nil {
		t.Fatal(err)
	}
	if e.store.detourOf("glassenger_chats", 900) == "" || len(e.store.groupsWithoutPicture()) != 1 {
		t.Fatal("it is worth a try")
	}
	e.noPictureThere(900)
	if e.store.detourOf("glassenger_chats", 900) != "" || len(e.store.groupsWithoutPicture()) != 0 {
		t.Error("Facebook has answered")
	}
	// The same news as at every start change nothing about that; a picture that was set anew does.
	e.take(&table.LSTable{LSUpdateOrInsertThread: []*table.LSUpdateOrInsertThread{{ThreadKey: 900, ThreadType: table.GROUP_THREAD, FolderName: "inbox", ThreadPictureUrl: detourPath + "?x=2", LastActivityTimestampMs: 3000}}})
	if len(e.store.groupsWithoutPicture()) != 0 {
		t.Error("asked again")
	}
	e.take(&table.LSTable{LSSetThreadImageURL: []*table.LSSetThreadImageURL{{ThreadKey: 900, ImageURL: detourPath + "?x=3"}}})
	if len(e.store.groupsWithoutPicture()) != 1 {
		t.Error("there is a new one")
	}
}

func TestANicknameFindsTheKeyByItself(t *testing.T) {
	e := open(t)
	e.take(people())
	_ = e.store.putMessage(message{Chat: tuan, ID: "1", Sender: tuan, TS: 5, Kind: kindText, Text: "hi"}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE)
	var asked []string
	e.pretend = func(tasks []socket.Task) (*table.LSTable, error) {
		news := &table.LSTable{}
		for _, task := range tasks {
			payload, _ := task.Create()
			asked = append(asked, task.GetLabel()+" "+toJSON(payload))
			if task.GetLabel() == "388" {
				news.LSIssueNewTask = []*table.LSIssueNewTask{{Context: 209, QueueName: "778", TaskValue: `{"thread_fbid":778}`}}
			}
		}
		return news, nil
	}
	if err := e.Nickname("300", fmt.Sprint(me), "Boss"); err != nil {
		t.Fatal(err)
	}
	if last := asked[len(asked)-1]; last != `44 {"thread_key":778,"contact_id":100,"nickname":"Boss","sync_group":95}` {
		t.Error(last)
	}
	info, err := e.Info("300")
	if err != nil || !strings.Contains(info, `"id":"100","name":"Me Myself","nick":"Boss"`) || !strings.Contains(info, `"id":"300"`) {
		t.Error(info, err)
	}
	// Who asks to be let in is not let in by the way.
	_ = e.store.putMessage(message{Chat: mai, ID: "2", Sender: mai, TS: 5, Kind: kindText, Text: "hi"}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE)
	if _, err = e.store.db.Exec(`UPDATE glassenger_chats SET folder = 'pending' WHERE id = 200`); err != nil {
		t.Fatal(err)
	}
	asked = nil
	if e.Nickname("200", "200", "Cat") == nil || e.SetTheme("200", "3") == nil || len(asked) != 0 {
		t.Error("nothing may be asked", asked)
	}
}

func TestWhoHidesDoesNotSeeOthers(t *testing.T) {
	e := open(t)
	answering(e)
	fill(e)
	at := time.Now().Add(-time.Hour).UnixMilli()
	e.lastSeen(map[int64]int64{mai: at})
	if _, err := e.store.db.Exec(`INSERT INTO glassenger_tray (person, rank, note, at) VALUES (200, 1, '', 0); UPDATE glassenger_chats SET folder = 'pending' WHERE id = 200`); err != nil {
		t.Fatal(err)
	}
	seen := func() (all []int64) {
		for _, c := range append(chats(t, e), asideChats(t, e)...) {
			if c.ID == "200" {
				all = append(all, c.Seen)
			}
		}
		text, err := e.People()
		var people []Friend
		if err != nil || json.Unmarshal([]byte(text), &people) != nil {
			t.Fatal(text, err)
		}
		for _, f := range people {
			if f.ID == "200" {
				all = append(all, f.Seen)
			}
		}
		return all
	}
	if got := seen(); !slices.Equal(got, []int64{at, at}) {
		t.Fatal(got)
	}
	e.ear().forget()
	e.Visible(false)
	// What comes in meanwhile is not shown either: an answer about who is there, or somebody who reads.
	if _, _, _, err := e.takePresence([]byte(`{"list_type":"full","list":[{"u":200,"p":2}]}`)); err != nil {
		t.Fatal(err)
	}
	later := at + 60_000
	e.lastSeen(map[int64]int64{mai: later})
	if got := seen(); !slices.Equal(got, []int64{0, 0}) || !e.ear().hears("chats") || !e.ear().hears("people") {
		t.Error(got, e.ear().heard)
	}
	e.Visible(true)
	if got := seen(); !slices.Equal(got, []int64{later, later}) {
		t.Error("it comes back", got)
	}
}

func TestSeveralTypeAtOnceAndOneStopping(t *testing.T) {
	e := open(t)
	fill(e)
	group := waTypes.JID{User: "900", Server: waTypes.GroupServer}
	says := func(who string, state waTypes.ChatPresence, media waTypes.ChatPresenceMedia) {
		e.secretPresence(&events.ChatPresence{MessageSource: waTypes.MessageSource{Chat: group, Sender: waTypes.JID{User: who, Server: waTypes.MessengerServer}}, State: state, Media: media})
	}
	who := func() (got string) {
		var list []Typist
		if err := json.Unmarshal([]byte(e.TypingWho("900")), &list); err != nil {
			t.Fatal(err)
		}
		for _, one := range list {
			got += fmt.Sprintf("%s:%s:%v ", one.ID, one.Name, one.Recording)
		}
		return got
	}
	says("200", waTypes.ChatPresenceComposing, waTypes.ChatPresenceMediaText)
	time.Sleep(2 * time.Millisecond)
	says("300", waTypes.ChatPresenceComposing, waTypes.ChatPresenceMediaAudio)
	says("200", waTypes.ChatPresenceComposing, waTypes.ChatPresenceMediaText) // says so again, and stays in front
	if got := who(); got != "200:Mai:false 300:Tuan:true " || !e.ear().hears("typing900 300") {
		t.Error(got, e.ear().heard)
	}
	says("200", waTypes.ChatPresencePaused, waTypes.ChatPresenceMediaText)
	if got := who(); got != "300:Tuan:true " || !e.ear().hears("quiet900 200") {
		t.Error(got)
	}
	// Whoever is not heard of again is forgotten after a while.
	e.lock.Lock()
	w := e.typists[900][300]
	w.until = time.Now().Add(-time.Second)
	e.typists[900][300] = w
	e.lock.Unlock()
	if got := e.TypingWho("900"); got != "[]" {
		t.Error(got)
	}
}

func TestEveryCallStandsInTheListOnce(t *testing.T) {
	e := open(t)
	answering(e)
	fill(e)
	now := time.Now().UnixMilli()
	const minute = 60_000
	// Told by the connection, and by a card that came when it began.
	put1(t, e, mai, "call:1", mai, now-10*minute, kindCall, "Video call\n6:49")
	put1(t, e, mai, "mid.card", mai, now-16*minute, kindCall, "Video call")
	// Another one of the same person, known by its card alone.
	put1(t, e, mai, "mid.old", me, now-60*minute, kindCall, "Audio call")
	put1(t, e, tuan, "call:2", me, now-5*minute, kindCall, "Voice call\nNo answer")
	put1(t, e, tuan, "call:3", tuan, now-minute, kindCall, "Missed voice call")
	put1(t, e, tuan, "words", tuan, now, kindText, "call me")
	text, err := e.Calls(10)
	var list []Called
	if err != nil || json.Unmarshal([]byte(text), &list) != nil {
		t.Fatal(text, err)
	}
	want := []Called{
		{ID: "call:3", Chat: "300", TS: now - minute, Missed: true},
		{ID: "call:2", Chat: "300", TS: now - 5*minute, Mine: true, Missed: true},
		{ID: "call:1", Chat: "200", TS: now - 10*minute, Video: true, Length: 409_000},
		{ID: "mid.old", Chat: "200", TS: now - 60*minute, Mine: true},
	}
	if !slices.Equal(list, want) {
		t.Errorf("%+v", list)
	}
	if text, _ = e.Calls(1); json.Unmarshal([]byte(text), &list) != nil || len(list) != 1 {
		t.Error(text)
	}
}

func TestACallInAGroupIsNotedOnce(t *testing.T) {
	e := open(t)
	fill(e)
	_ = e.store.putMessage(message{Chat: 950, ID: "1", Sender: mai, TS: 5, Kind: kindText, Text: "hi"}, table.ENCRYPTED_OVER_WA_GROUP)
	group := waTypes.JID{User: "950", Server: waTypes.GroupServer}
	began := time.Now().Add(-10 * time.Second)
	say := func(kind, id string, at time.Time, lasted time.Duration) {
		e.takeCall(&events.FBCallEvent{ID: id, ParentID: "g", Chat: group, Actor: waTypes.JID{User: "200", Server: waTypes.MessengerServer}, Timestamp: at, CallType: "video", EventType: kind, Duration: lasted})
	}
	say("started", "1", began, 0)
	list := messages(t, e, 950)
	if len(list) != 2 || list[1].Text != "Started a video call" || list[1].Kind != kindCall {
		t.Fatalf("%+v", list)
	}
	if slices.ContainsFunc(e.ear().heard, func(word string) bool { return strings.HasPrefix(word, "ring") }) {
		t.Error("it can't be taken here", e.ear().heard)
	}
	say("ended", "2", began.Add(time.Minute), time.Minute)
	list = messages(t, e, 950)
	if len(list) != 2 || list[1].Text != "Video call\n1:00" || list[1].TS != began.UnixMilli() {
		t.Errorf("%+v", list)
	}
	if _, err := e.store.db.Exec(`UPDATE glassenger_chats SET muted_calls = -1 WHERE id = 950`); err != nil {
		t.Fatal(err)
	}
	e.takeCall(&events.FBCallEvent{ID: "9", Chat: group, Actor: waTypes.JID{User: "200", Server: waTypes.MessengerServer}, Timestamp: time.Now(), CallType: "voice", EventType: "started"})
	if len(messages(t, e, 950)) != 2 {
		t.Error("its calls are muted")
	}
}

func TestOnlyWhatCanBeFetchedAgainIsCleared(t *testing.T) {
	e := open(t)
	e.take(people())
	add := func(id, kind, url string, state int, once int, sealed bool) {
		m := message{Chat: mai, ID: id, Sender: me, TS: 5, Kind: kind, URL: url, State: state}
		if err := e.store.putMessage(m, table.ONE_TO_ONE); err != nil {
			t.Fatal(err)
		}
		if _, err := e.store.db.Exec(`UPDATE glassenger_messages SET once = ? WHERE id = ?`, once, id); err != nil {
			t.Fatal(err)
		}
		if sealed {
			if _, err := e.store.db.Exec(`INSERT INTO glassenger_media VALUES (200, ?, '{}')`, id); err != nil {
				t.Fatal(err)
			}
		}
		for _, file := range []string{e.pictureFile("200", id), e.wholeFile("200", id)} {
			if err := e.keepPicture(file, []byte("1234")); err != nil {
				t.Fatal(err)
			}
		}
	}
	add("open", kindPhoto, "https://x/a.jpg", stateSent, 0, false)
	add("sealed", kindVideo, "glassenger:sealed", stateSent, 0, true)
	add("mine", kindPhoto, "glassenger:mine", stateSent, 0, false) // Facebook has not said where it is
	add("sending", kindPhoto, "glassenger:sending", stateSending, 0, true)
	add("failed", kindPhoto, "glassenger:failed", stateFailed, 0, true)
	add("once", kindPhoto, "glassenger:once", stateSent, 1, true)
	stray := e.pictureFile("200", "nobody")
	if err := e.keepPicture(stray, []byte("12")); err != nil {
		t.Fatal(err)
	}
	space := func() (s Space) {
		text, err := e.Room()
		if err != nil || json.Unmarshal([]byte(text), &s) != nil {
			t.Fatal(text, err)
		}
		return s
	}
	if s := space(); s.Files != 16 || s.Messages <= 0 {
		t.Error(s)
	}
	if err := e.ClearFiles(); err != nil {
		t.Fatal(err)
	}
	for _, id := range []string{"open", "sealed"} {
		if lies(e.pictureFile("200", id)) || lies(e.wholeFile("200", id)) {
			t.Error("still there", id)
		}
	}
	for _, id := range []string{"mine", "sending", "failed", "once"} {
		if !lies(e.pictureFile("200", id)) {
			t.Error("gone for ever", id)
		}
	}
	if !lies(stray) || space().Files != 0 {
		t.Error(space())
	}
}

func TestAFoundGroupCanBeOpened(t *testing.T) {
	e := open(t)
	asked, say := answering(e)
	fill(e)
	say.LSInsertSearchResult = []*table.LSInsertSearchResult{
		{ResultId: "900", ThreadType: table.GROUP_THREAD, DisplayName: "Trip"},
		{ResultId: "960", ThreadType: table.GROUP_THREAD, DisplayName: "Not mine"},
		{ResultId: "961", ThreadType: table.ENCRYPTED_OVER_WA_GROUP, DisplayName: "Unknown and sealed", CanViewerMessage: true},
		{ResultId: "962", ThreadType: table.GROUP_THREAD, DisplayName: "Choir", CanViewerMessage: true},
	}
	got, err := e.FindPeople("i")
	if err != nil || got != `[{"id":"900","name":"Trip","picture":"","about":"","group":true},{"id":"962","name":"Choir","picture":"","about":"","group":true}]` {
		t.Error(got, err)
	}
	if len(shown(t, e)) != 3 {
		t.Error("finding adds nothing to the list")
	}
	*say, *asked = table.LSTable{}, nil
	if err = e.Meet("962"); err != nil || len(*asked) != 1 || !strings.HasPrefix((*asked)[0], "209 ") {
		t.Error("its chat is asked for", *asked, err)
	}
	*asked = nil
	if err = e.Meet("900"); err != nil || len(*asked) != 0 {
		t.Error("this one is known", *asked, err)
	}
}

// sealed stands for the encrypted connection where it is asked about who gets into a group.
type sealedGroup struct {
	admin, asks bool
	done        []string
}

func (s *sealedGroup) GetGroupInfo(context.Context, waTypes.JID) (*waTypes.GroupInfo, error) {
	info := &waTypes.GroupInfo{Participants: []waTypes.GroupParticipant{{JID: waTypes.JID{User: "100", Server: waTypes.MessengerServer}, IsAdmin: s.admin}}}
	info.IsJoinApprovalRequired = s.asks
	return info, nil
}

func (s *sealedGroup) GetGroupRequestParticipants(context.Context, waTypes.JID) ([]waTypes.GroupParticipantRequest, error) {
	return []waTypes.GroupParticipantRequest{{JID: waTypes.JID{User: "300", Server: waTypes.MessengerServer}}}, nil
}

func (s *sealedGroup) UpdateGroupRequestParticipants(_ context.Context, group waTypes.JID, people []waTypes.JID, change whatsmeow.ParticipantRequestChange) ([]waTypes.GroupParticipant, error) {
	s.done = append(s.done, fmt.Sprintf("%s %s %s", change, people[0].User, group.User))
	return nil, nil
}

func (s *sealedGroup) SetGroupJoinApprovalMode(_ context.Context, group waTypes.JID, on bool) error {
	s.asks = on
	return nil
}

func TestTheWayIntoAGroup(t *testing.T) {
	e := open(t)
	answering(e)
	fill(e)
	line := &sealedGroup{admin: true}
	e.pretendGroups = line
	_ = e.store.putMessage(message{Chat: 950, ID: "1", Sender: mai, TS: 5, Kind: kindText, Text: "hi"}, table.ENCRYPTED_OVER_WA_GROUP)
	invite := func(chat string) (i Invite) {
		if err := json.Unmarshal([]byte(e.Invite(chat)), &i); err != nil {
			t.Fatal(err)
		}
		return i
	}
	// A group that is not encrypted: what Facebook has told, and nothing to change.
	if got := invite("900"); got.Problem != errNoLink.Error() || got.On || got.MayChange {
		t.Errorf("%+v", got)
	}
	e.take(&table.LSTable{
		LSUpdateThreadInviteLinksInfo: []*table.LSUpdateThreadInviteLinksInfo{{ThreadKey: 900, ThreadInvitesEnabled: 1, ThreadInviteLink: "https://m.me/j/AbC-1_x/"}},
		LSUpdateThreadApprovalMode:    []*table.LSUpdateThreadApprovalMode{{ThreadKey: 900, Value: true}},
	})
	if got := invite("900"); got != (Invite{Link: "https://m.me/j/AbC-1_x/", On: true, Asks: true}) {
		t.Errorf("%+v", got)
	}
	if e.SetInvite("900", true, true) != errOpenLink || e.SetAsks("900", false) != errOpenAsks || e.AnswerAsker("900", "300", true) != errOpenAskers {
		t.Error("nothing of it can be changed")
	}
	if text, err := e.Askers("900"); err != nil || text != "[]" {
		t.Error(text, err)
	}
	// An encrypted one.
	if got := invite("950"); got != (Invite{MayChange: true}) {
		t.Errorf("%+v", got)
	}
	if err := e.SetAsks("950", true); err != nil || !line.asks || !invite("950").Asks {
		t.Error(err)
	}
	if text, err := e.Askers("950"); err != nil || text != `[{"id":"300","name":"Tuan Le","nick":"","picture":"","me":false,"admin":false}]` {
		t.Error(text, err)
	}
	if err := e.AnswerAsker("950", "300", false); err != nil || e.AnswerAsker("950", "300", true) != nil || fmt.Sprint(line.done) != "[reject 300 950 approve 300 950]" {
		t.Error(err, line.done)
	}
	if e.SetInvite("950", true, false) != errSecretLink {
		t.Error("there is no link to turn on")
	}
	line.admin = false
	if got := invite("950"); got.Problem != errSecretLink.Error() || got.MayChange {
		t.Errorf("%+v", got)
	}
	if got := invite("200"); got.Problem != errNoGroup.Error() {
		t.Errorf("%+v", got)
	}
	// Joining.
	for _, link := range []string{"https://m.me/j/AbC-1_x/", "https://www.messenger.com/j/AbC-1_x?ref=a"} {
		if chat, err := e.Join(link); err != nil || chat != "900" {
			t.Error(link, chat, err)
		}
	}
	for link, want := range map[string]error{"https://m.me/j/other/": errNoJoining, "https://m.me/somebody": errNotALink, "https://example.com/j/AbC-1_x": errNotALink, "AbC": errNotALink} {
		if _, err := e.Join(link); err != want {
			t.Error(link, err)
		}
	}
}

// The app draws its line "Unread messages" from what the list says before the chat is opened.
func TestTheListTellsUpToWhereAChatWasRead(t *testing.T) {
	e := open(t)
	answering(e)
	fill(e)
	e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{{ThreadKey: mai, MessageId: "mid.new", SenderId: mai, TimestampMs: 7000, Text: "are you there"}}})
	if c := shown(t, e)["200"]; !c.Unread || c.ReadTo != 5000 {
		t.Fatalf("%+v", c)
	}
	e.Seen("200")
	if c := shown(t, e)["200"]; c.Unread || c.ReadTo != 7000 {
		t.Errorf("%+v", c)
	}
}

// A nickname is not to be shortened, and only who has no first name is shortened by the app.
func TestWhatPeopleAreCalledForShort(t *testing.T) {
	e := open(t)
	fill(e)
	e.take(&table.LSTable{LSVerifyContactRowExists: []*table.LSVerifyContactRowExists{{ContactId: 400, Name: "Le Van An"}}})
	for _, sender := range []int64{mai, 400} {
		_ = e.store.putMessage(message{Chat: 900, ID: fmt.Sprint("m", sender), Sender: sender, TS: 90_000 + sender, Kind: kindText, Text: "a"}, table.GROUP_THREAD)
	}
	called := func() (got string) {
		for _, m := range messages(t, e, 900) {
			if strings.HasPrefix(m.ID, "m") {
				got += m.Sender + "/" + m.Called + " "
			}
		}
		return
	}
	if got := called(); got != "Mai/Mai Le Van An/ " {
		t.Error(got)
	}
	if _, err := e.store.db.Exec(`INSERT INTO glassenger_members (chat, person, nick) VALUES (900, 400, 'Big Boss') ON CONFLICT DO UPDATE SET nick = 'Big Boss'`); err != nil {
		t.Fatal(err)
	}
	if got := called(); got != "Mai/Mai Big Boss/Big Boss " {
		t.Error(got)
	}
	for _, c := range chats(t, e) {
		if want := map[string]string{fmt.Sprint(mai): "Mai", fmt.Sprint(tuan): "Tuan"}[c.ID]; c.Called != want {
			t.Errorf("%+v", c)
		}
	}
}
