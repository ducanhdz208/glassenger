package engine

import (
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"path/filepath"
	"strings"
	"testing"

	"go.mau.fi/whatsmeow/proto/waArmadilloBackupCommon"
	"go.mau.fi/whatsmeow/proto/waArmadilloBackupMessage"
	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"go.mau.fi/whatsmeow/proto/waMsgApplication"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/httpclient"
	"go.mau.fi/mautrix-meta/pkg/messagix/securehistory"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func packed(t *testing.T, id string, sender, at int64, app *waConsumerApplication.ConsumerApplication) *securehistory.DecryptedProtobuf {
	t.Helper()
	inner, err := proto.Marshal(app)
	if err != nil {
		t.Fatal(err)
	}
	outer, err := proto.Marshal(&waMsgApplication.MessageApplication{Payload: &waMsgApplication.MessageApplication_Payload{
		Content: &waMsgApplication.MessageApplication_Payload_SubProtocol{SubProtocol: &waMsgApplication.MessageApplication_SubProtocolPayload{
			SubProtocol: &waMsgApplication.MessageApplication_SubProtocolPayload_ConsumerMessage{
				ConsumerMessage: &waCommon.SubProtocol{Payload: inner, Version: proto.Int32(1)},
			},
		}},
	}})
	if err != nil {
		t.Fatal(err)
	}
	return &securehistory.DecryptedProtobuf{TimestampMS: at, Message: &waArmadilloBackupMessage.BackupMessage{
		Metadata: &waArmadilloBackupCommon.Metadata{
			SenderID: proto.String(fmt.Sprint(sender)), MessageID: proto.String(id), TimestampMS: proto.Int64(at),
		},
		Payload: &waArmadilloBackupMessage.BackupMessage_EncryptedTransportMessage{EncryptedTransportMessage: outer},
	}}
}

func content(c *waConsumerApplication.ConsumerApplication_Content) *waConsumerApplication.ConsumerApplication {
	return &waConsumerApplication.ConsumerApplication{Payload: &waConsumerApplication.ConsumerApplication_Payload{
		Payload: &waConsumerApplication.ConsumerApplication_Payload_Content{Content: c},
	}}
}

func edited(text string) *waConsumerApplication.ConsumerApplication {
	return content(&waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_EditMessage{
		EditMessage: &waConsumerApplication.ConsumerApplication_EditMessage{Message: &waCommon.MessageText{Text: proto.String(text)}},
	}})
}

func TestOldMessagesComeOutOfTheBackup(t *testing.T) {
	old := &securehistory.DecryptedMessage{
		Message: packed(t, "7", mai, 1234, content(words("first"))),
		Supplementals: map[string]*securehistory.DecryptedProtobuf{
			"a": packed(t, "8", mai, 2000, edited("second")), "b": packed(t, "9", mai, 3000, edited("third")), "c": packed(t, "10", tuan, 4000, edited("not his")), "d": nil,
		},
	}
	m, ok := fromArchive(old, mai)
	if !ok || m.ID != "7" || m.Sender != mai || m.TS != 1234 || m.Text != "third" || m.Kind != kindText {
		t.Errorf("%+v %v", m, ok)
	}
	old.Supplementals["e"] = packed(t, "11", mai, 5000, &waConsumerApplication.ConsumerApplication{Payload: &waConsumerApplication.ConsumerApplication_Payload{
		Payload: &waConsumerApplication.ConsumerApplication_Payload_ApplicationData{ApplicationData: &waConsumerApplication.ConsumerApplication_ApplicationData{
			ApplicationContent: &waConsumerApplication.ConsumerApplication_ApplicationData_Revoke{Revoke: &waConsumerApplication.ConsumerApplication_RevokeMessage{Key: &waCommon.MessageKey{ID: proto.String("7")}}},
		}},
	}})
	if m, ok = fromArchive(old, mai); !ok || m.Kind != kindUnsent || m.Text != "" {
		t.Errorf("an unsent message came back: %+v", m)
	}
	for _, broken := range []*securehistory.DecryptedMessage{nil, {}, {Message: &securehistory.DecryptedProtobuf{}}} {
		if _, ok = fromArchive(broken, mai); ok {
			t.Error("made something out of nothing")
		}
	}
}

func TestAWrongPINIsNeverSentAndNeverRepeated(t *testing.T) {
	e := open(t)
	for _, pin := range []string{"", "12345", "1234567", "12345a", "123456\n"} {
		if answer := e.Unlock(pin); !strings.Contains(answer, `"wrong"`) {
			t.Errorf("%q: %s", pin, answer)
		}
	}
	if answer := e.Unlock("123456"); !strings.Contains(answer, `"retry"`) { // there is no connection in a test
		t.Error(answer)
	}
	three, none := 3, 0
	for _, c := range []struct {
		err  error
		want Unlocked
	}{
		{&securehistory.RecoveryError{AttemptsRemaining: &three}, Unlocked{"wrong", 3}},
		{&securehistory.RecoveryError{AttemptsRemaining: &none}, Unlocked{"blocked", 0}},
		{securehistory.ErrNoPINBackup, Unlocked{"none", -1}},
		{fmt.Errorf("x: %w", httpclient.ErrTokenInvalidated), Unlocked{"login", -1}},
		{errors.New("no network"), Unlocked{"retry", -1}},
	} {
		if got := refusal(c.err); got != c.want {
			t.Errorf("%v: %+v", c.err, got)
		}
	}
}

func TestLockedHistoryAsksForThePIN(t *testing.T) {
	e := open(t)
	if _, err := e.olderSecret(t.Context(), nil, mai, table.ENCRYPTED_OVER_WA_ONE_TO_ONE, 5); err == nil || err.Error() != Locked {
		t.Error(err)
	}
	_ = e.store.setNote("backup", HistoryNone)
	if more, err := e.olderSecret(t.Context(), nil, mai, table.ENCRYPTED_OVER_WA_ONE_TO_ONE, 5); err != nil || more {
		t.Error("without a backup there is nothing to unlock", err)
	}
	if err := e.keepHistoryDevice(&securehistory.Device{ID: "1"}); err != nil || e.historyState() != HistoryOpen {
		t.Error(err, e.historyState())
	}
}

func TestTheChatBeforeEncryptionDoesNotReplaceTheEncryptedOne(t *testing.T) {
	secret := &table.LSTable{
		LSVerifyHybridThreadExists: []*table.LSVerifyHybridThreadExists{{ThreadKey: 555, ThreadJID: mai, ThreadType: table.ENCRYPTED_OVER_WA_ONE_TO_ONE}},
		LSDeleteThenInsertThread:   []*table.LSDeleteThenInsertThread{{ThreadKey: 555, ThreadType: table.ENCRYPTED_OVER_WA_ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 7000}},
	}
	before := &table.LSTable{LSDeleteThenInsertThread: []*table.LSDeleteThenInsertThread{
		{ThreadKey: mai, ThreadType: table.ONE_TO_ONE, FolderName: "e2ee_cutover", LastActivityTimestampMs: 100, Snippet: "long ago", ThreadPictureUrl: "https://pictures/old"},
	}}
	copyOf := func(news *table.LSTable) *table.LSTable { // applying a table changes nothing in it, but keep the cases apart
		var fresh table.LSTable
		text, _ := json.Marshal(news)
		_ = json.Unmarshal(text, &fresh)
		return &fresh
	}
	for name, order := range map[string][]*table.LSTable{"encrypted first": {secret, before}, "encrypted last": {before, secret}} {
		t.Run(name, func(t *testing.T) {
			e := open(t)
			e.take(people())
			for _, news := range order {
				e.take(copyOf(news))
			}
			list := chats(t, e)
			if len(list) != 1 || !list[0].Encrypted || list[0].Picture != "https://pictures/mai" || list[0].Spare != "https://pictures/old" || list[0].Snippet != "" || list[0].Activity != 7000 {
				t.Fatalf("%+v", list)
			}
			var past, key int64
			_ = e.store.db.QueryRow(`SELECT open_id, fb_key FROM glassenger_chats WHERE id = ?`, mai).Scan(&past, &key)
			if past != mai || key != 555 {
				t.Errorf("open_id %d, fb_key %d", past, key)
			}
		})
	}
}

func TestTheListSaysWhoSaidIt(t *testing.T) {
	e := open(t)
	e.take(people())
	e.take(&table.LSTable{
		LSDeleteThenInsertThread: []*table.LSDeleteThenInsertThread{
			{ThreadKey: 900, ThreadType: table.ENCRYPTED_OVER_WA_GROUP, ThreadName: "Trip", FolderName: "inbox", LastActivityTimestampMs: 9000, MuteExpireTimeMs: -1},
			{ThreadKey: mai, ThreadType: table.ENCRYPTED_OVER_WA_ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 5000},
		},
		LSAddParticipantIdToGroupThread: []*table.LSAddParticipantIdToGroupThread{
			{ThreadKey: 900, ContactId: tuan, Nickname: "Captain"}, {ThreadKey: 900, ContactId: mai}, {ThreadKey: mai, ContactId: mai, Nickname: "Mây ☁️"},
		},
	})
	_ = e.store.putMessage(message{Chat: 900, ID: "1", Sender: tuan, TS: 8990, Kind: kindPhoto}, table.ENCRYPTED_OVER_WA_GROUP)
	_ = e.store.putMessage(message{Chat: mai, ID: "2", Sender: me, TS: 4990, Kind: kindText, Text: "ok"}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE)
	list := chats(t, e)
	if g := list[0]; g.Name != "Trip" || g.Sender != "Captain" || g.Snippet != kindPhoto || g.Mine || !g.Muted || len(g.Faces) != 1 {
		t.Errorf("%+v", g)
	}
	if p := list[1]; p.Name != "Mây ☁️" || !p.Mine || p.Snippet != "ok" || p.Unread || p.Sender != "" {
		t.Errorf("%+v", p)
	}
	if err := e.Pin(fmt.Sprint(mai), true); err != nil {
		t.Fatal(err)
	}
	if list = chats(t, e); !list[0].Pinned || list[0].ID != fmt.Sprint(mai) {
		t.Errorf("pinned chats come first: %+v", list)
	}
}

func TestOnlyMissingPicturesAreAskedFor(t *testing.T) {
	e := open(t)
	e.take(people()) // Mai has a picture, Tuan has none
	for _, who := range []int64{mai, tuan} {
		_ = e.store.putMessage(message{Chat: who, ID: "1", Sender: who, TS: 5, Kind: kindText, Text: "a"}, table.ONE_TO_ONE)
	}
	if ids, err := e.store.withoutPicture(1000, 9); err != nil || len(ids) != 1 || ids[0] != tuan {
		t.Error(ids, err)
	}
	_, _ = e.store.db.Exec(`UPDATE glassenger_people SET asked = 5000`)
	if ids, _ := e.store.withoutPicture(1000, 9); len(ids) != 0 {
		t.Error("asked again too soon", ids)
	}
}

func TestADatabaseOfTheFirstVersionIsKept(t *testing.T) {
	dir := t.TempDir()
	db, err := sql.Open("sqlite3", filepath.Join(dir, "glassenger.db"))
	if err != nil {
		t.Fatal(err)
	}
	if _, err = db.Exec(schema + `
		INSERT INTO glassenger_chats VALUES (200, 555, 15, '', '', 'hi', 5000, 0, 'inbox');
		INSERT INTO glassenger_people VALUES (200, 'Mai Pham', 'Mai', '');
		INSERT INTO glassenger_messages VALUES (200, '1', 200, 5000, 'Text', 'hi', '', '', 0);
		INSERT INTO glassenger_notes VALUES ('self', '100');`); err != nil {
		t.Fatal(err)
	}
	_ = db.Close()
	for range 2 { // the second start finds the new columns
		e, err := Open(dir, &quiet{})
		if err != nil {
			t.Fatal(err)
		}
		if list := chats(t, e); len(list) != 1 || list[0].Name != "Mai Pham" || list[0].Snippet != "hi" || list[0].Unread {
			t.Errorf("%+v", list)
		}
		if m := messages(t, e, mai); len(m) != 1 || m[0].Text != "hi" {
			t.Errorf("%+v", m)
		}
		e.store.shut()
	}
}

func TestAChatKnowsTheFacesInIt(t *testing.T) {
	e := open(t)
	e.take(people())
	const stranger = 400
	for i, who := range []int64{mai, tuan, stranger, me} {
		_ = e.store.putMessage(message{Chat: 900, ID: fmt.Sprint(i), Sender: who, TS: int64(i + 1), Kind: kindText, Text: "a"}, table.ENCRYPTED_OVER_WA_GROUP)
	}
	ids, err := e.store.facesMissing(900, 1000, 9)
	if err != nil || len(ids) != 2 || ids[0] != stranger || ids[1] != tuan {
		t.Error("Mai has a picture and I need none:", ids, err)
	}
	if m := messages(t, e, 900); m[0].From != fmt.Sprint(mai) || m[0].Face != "https://pictures/mai" || m[2].From != fmt.Sprint(stranger) {
		t.Errorf("%+v", m)
	}
}

func TestAPictureKeepsItsShape(t *testing.T) {
	e := open(t)
	e.take(&table.LSTable{
		LSInsertMessage:        []*table.LSInsertMessage{{ThreadKey: mai, MessageId: "mid.$p", SenderId: mai, TimestampMs: 5}},
		LSInsertBlobAttachment: []*table.LSInsertBlobAttachment{{MessageId: "mid.$p", AttachmentType: table.AttachmentTypeImage, PreviewUrl: "https://p", PreviewWidth: 300, PreviewHeight: 800}},
	})
	if m := messages(t, e, mai); len(m) != 1 || m[0].Kind != kindPhoto || m[0].Width != 300 || m[0].Height != 800 {
		t.Errorf("%+v", m)
	}
}

func TestThePersonsOwnPictureComesFirst(t *testing.T) {
	e := open(t)
	e.take(people()) // Mai has a picture, Tuan has none
	e.take(&table.LSTable{LSDeleteThenInsertThread: []*table.LSDeleteThenInsertThread{
		{ThreadKey: mai, ThreadType: table.ENCRYPTED_OVER_WA_ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 3, ThreadPictureUrl: "https://dead/mai"},
		{ThreadKey: tuan, ThreadType: table.ENCRYPTED_OVER_WA_ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 2, ThreadPictureUrl: "https://dead/tuan"},
		{ThreadKey: 900, ThreadType: table.GROUP_THREAD, FolderName: "inbox", LastActivityTimestampMs: 1, ThreadPictureUrl: "https://pictures/group"},
	}})
	list := chats(t, e)
	if list[0].Picture != "https://pictures/mai" || list[0].Spare != "https://dead/mai" {
		t.Errorf("%+v", list[0])
	}
	if list[1].Picture != "https://dead/tuan" || list[2].Picture != "https://pictures/group" {
		t.Errorf("%+v", list[1:])
	}
	if ids, _ := e.store.withoutPicture(1000, 9); len(ids) != 1 || ids[0] != tuan {
		t.Error("Tuan's own picture has to be asked for, whatever the chat says:", ids)
	}
}

func TestPeopleOf020AreAskedForOnceMore(t *testing.T) {
	dir := t.TempDir()
	e, err := Open(dir, &quiet{})
	if err != nil {
		t.Fatal(err)
	}
	_, _ = e.store.db.Exec(`INSERT INTO glassenger_people (id, asked) VALUES (300, 77); DELETE FROM glassenger_notes WHERE name = 'asked again'`)
	asked := func() (at int64) {
		e.store.shut()
		if e, err = Open(dir, &quiet{}); err != nil {
			t.Fatal(err)
		}
		_ = e.store.db.QueryRow(`SELECT asked FROM glassenger_people WHERE id = 300`).Scan(&at)
		return
	}
	if asked() != 0 {
		t.Error("not asked again")
	}
	_, _ = e.store.db.Exec(`UPDATE glassenger_people SET asked = 88`)
	if asked() != 88 {
		t.Error("asked again at every start")
	}
	e.store.shut()
}

func TestPagesThatBringNothingNewAreNotTheEnd(t *testing.T) {
	for _, c := range []struct{ asked, newOn, endOn int }{{3, 3, 9}, {2, 9, 2}, {5, 9, 9}} {
		asked := 0
		more, err := untilNew(func() (bool, error) { asked++; return asked < c.endOn, nil }, func() int {
			if asked >= c.newOn {
				return 41
			}
			return 40
		})
		if err != nil || asked != c.asked || more != (c.asked < c.endOn) {
			t.Error(c, asked, more, err)
		}
	}
	if _, err := untilNew(func() (bool, error) { return false, errRefusedOne }, func() int { return 0 }); err != errRefusedOne {
		t.Error(err)
	}
}

func TestAllPartsOfAMessageDisappear(t *testing.T) {
	m := message{ID: "1", more: []message{{}, {}}, marks: marks{Lasting: 60, Expires: 5}}
	for _, part := range m.parts() {
		if part.Lasting != 60 || part.Expires != 5 {
			t.Errorf("%+v", part)
		}
	}
}
