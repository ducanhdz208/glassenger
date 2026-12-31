package engine

import (
	"fmt"
	"os"
	"strings"
	"testing"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	waTypes "go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/securehistory"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func TestTheSamePersonTwiceAndTwoOfTheSameName(t *testing.T) {
	twice := `[{"id":"200","name":"Mai"}]`
	open, wire, jids := buildMentions("@Mai and @Mai, not @Maisie", twice, 900)
	if len(open) != 2 || open[1].Offset != 9 || wire != "@200@msgr and @200@msgr, not @Maisie" || len(jids) != 1 {
		t.Errorf("%+v %q %v", open, wire, jids)
	}
	both := `[{"id":"200","name":"An"},{"id":"300","name":"An"}]`
	if open, wire, _ = buildMentions("@An @An", both, 900); len(open) != 2 || open[0].ID != 200 || open[1].ID != 300 || wire != "@200@msgr @300@msgr" {
		t.Errorf("%+v %q", open, wire)
	}
	longer := `[{"id":"200","name":"An"},{"id":"300","name":"An Nguyen"}]`
	if _, wire, _ = buildMentions("@An Nguyen @An", longer, 900); wire != "@300@msgr @200@msgr" {
		t.Error(wire)
	}
}

func TestEverybodyIsNamedWithACommandInAnEncryptedGroup(t *testing.T) {
	said := secretText("😊 @Mai @everyone", `[{"id":"0","name":"everyone","everyone":true},{"id":"200","name":"Mai"}]`)
	commands := said.GetCommands()
	if said.GetText() != "😊 @200@msgr @everyone" || len(commands) != 1 || commands[0].GetCommandType() != waCommon.Command_EVERYONE || commands[0].GetOffset() != 13 || commands[0].GetLength() != 9 {
		t.Errorf("%q %+v", said.GetText(), commands)
	}
	if len(secretText("@everyone", "").GetCommands()) != 0 {
		t.Error("only when it was chosen")
	}
}

func TestWhoIsNamedIsKeptWithTheMessage(t *testing.T) {
	e := open(t)
	e.take(people())
	group := waTypes.JID{User: "900", Server: waTypes.GroupServer}
	said := &waCommon.MessageText{Text: proto.String("@200@msgr @everyone"), MentionedJID: []string{"200@msgr"}, Commands: []*waCommon.Command{{CommandType: waCommon.Command_EVERYONE.Enum()}}}
	e.takeSecret(encrypted("1", tuan, group, 5, &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_MessageText{MessageText: said}}))
	m := messages(t, e, 900)[0]
	if m.Text != "@Mai @everyone" || !m.Named || len(m.Mentions) != 2 || m.Mentions[0] != (Mention{ID: "200", Name: "Mai"}) || !m.Mentions[1].Everyone {
		t.Errorf("%+v", m)
	}
	edit := &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_EditMessage{
		EditMessage: &waConsumerApplication.ConsumerApplication_EditMessage{
			Key: &waCommon.MessageKey{ID: proto.String("1")}, Message: &waCommon.MessageText{Text: proto.String("@300@msgr"), MentionedJID: []string{"300@msgr"}},
		},
	}}
	e.takeSecret(encrypted("2", tuan, group, 6, edit))
	if m = messages(t, e, 900)[0]; m.Text != "@Tuan" || len(m.Mentions) != 1 || m.Mentions[0].ID != "300" {
		t.Errorf("%+v", m)
	}
}

func TestWhoIsNamedInANormalChat(t *testing.T) {
	e := open(t)
	e.take(people())
	e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{{
		ThreadKey: 900, MessageId: "mid.$1", SenderId: mai, TimestampMs: 5, Text: "😊 @Tuan Le and @everyone",
		MentionIds: "300,900", MentionOffsets: "3,16", MentionLengths: "8,9", MentionTypes: "p,t",
	}}})
	m := messages(t, e, 900)[0]
	if len(m.Mentions) != 2 || m.Mentions[0] != (Mention{ID: "300", Name: "Tuan Le"}) || m.Mentions[1] != (Mention{ID: "0", Name: "everyone", Everyone: true}) {
		t.Errorf("%+v", m.Mentions)
	}
	// Places that don't fit the words name nobody.
	e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{{ThreadKey: 900, MessageId: "mid.$2", SenderId: mai, TimestampMs: 6, Text: "hi",
		MentionIds: "300,300", MentionOffsets: "9,-1", MentionLengths: "4,4", MentionTypes: "p,p"}}})
	if m = messages(t, e, 900)[1]; len(m.Mentions) != 0 {
		t.Errorf("%+v", m.Mentions)
	}
}

func TestSendingAgainAndEditingKeepWhoIsNamed(t *testing.T) {
	e := open(t)
	e.take(people())
	_ = e.store.putMessage(message{Chat: tuan, ID: "local:5", OTID: "5", Sender: me, TS: 5, Kind: kindText, Text: "@Tuan look", State: stateFailed,
		mentionsJSON: `[{"id":"300","name":"Tuan","everyone":false}]`}, table.ONE_TO_ONE)
	if m := messages(t, e, tuan)[0]; len(m.Mentions) != 1 || m.Mentions[0].ID != "300" {
		t.Fatalf("%+v", m)
	}
	var named string
	_ = e.store.db.QueryRow(`SELECT mentions FROM glassenger_messages WHERE id = 'local:5'`).Scan(&named)
	if !strings.Contains(named, `"300"`) || e.Again(fmt.Sprint(tuan), "local:5") != nil {
		t.Fatal(named)
	}
	_, _ = e.store.db.Exec(`UPDATE glassenger_messages SET text = 'look' WHERE id = 'local:5'`)
	if m := messages(t, e, tuan)[0]; len(m.Mentions) != 0 {
		t.Errorf("a name that was taken out names nobody: %+v", m)
	}
}

func TestWhatIsTooLongStaysAndDoesNotGoOut(t *testing.T) {
	e := open(t)
	_ = e.store.putMessage(message{Chat: tuan, ID: "first", Sender: tuan, TS: 5, Kind: kindText, Text: "hi"}, table.ONE_TO_ONE)
	long := strings.Repeat("é", mostCharacters+1)
	if err := e.Send(fmt.Sprint(tuan), long); err == nil || !strings.Contains(err.Error(), "20,000") {
		t.Fatal(err)
	}
	list := messages(t, e, tuan)
	if len(list) != 2 || list[1].State != stateFailed || list[1].Text != long {
		t.Fatalf("what was written is kept: %d", len(list))
	}
	if err := e.Again(fmt.Sprint(tuan), list[1].ID); err == nil || messages(t, e, tuan)[1].State != stateFailed {
		t.Error(err)
	}
	if e.SendMedia(fmt.Sprint(tuan), toJSON([]piece{{Kind: kindFile, File: file(t, "a", 9)}}), long, "", "") == nil || len(messages(t, e, tuan)) != 2 {
		t.Error("words that are too long don't go out below a file")
	}
	if tooLong(strings.Repeat("é", mostCharacters)) != nil {
		t.Error("20,000 characters are taken")
	}
}

func TestAMessageIsChangedFiveTimesAtMost(t *testing.T) {
	e := open(t)
	now := time.Now().UnixMilli()
	e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{{ThreadKey: tuan, MessageId: "mid.$a", SenderId: me, TimestampMs: now, Text: "one"}}})
	e.take(&table.LSTable{LSEditMessage: []*table.LSEditMessage{{MessageID: "mid.$a", Text: "six", EditCount: 5}}})
	if err := e.Edit(fmt.Sprint(tuan), "mid.$a", "seven"); err == nil || !strings.Contains(err.Error(), "5 times") {
		t.Error(err)
	}
	if e.Edit(fmt.Sprint(tuan), "mid.$a", strings.Repeat("a", mostCharacters+1)) == nil {
		t.Error("too long")
	}
}

func TestWordsFollowEncryptedPictures(t *testing.T) {
	e := open(t)
	_ = e.store.putMessage(message{Chat: mai, ID: "first", Sender: mai, TS: 5, Kind: kindText, Text: "hi"}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE)
	photo := piece{Kind: kindPhoto, File: file(t, "a.jpg", 0)}
	_ = os.WriteFile(photo.File, []byte("\xff\xd8\xff\xe0 not much of a picture"), 0o600)
	named := `[{"id":"200","name":"Mai"}]`
	if err := e.SendMedia("200", toJSON([]piece{photo, photo}), "look @Mai", "", named); err != nil {
		t.Fatal(err)
	}
	list := settledDown(t, e, mai)
	if len(list) != 4 || list[1].Text != "" || list[2].Text != "" || list[3].Text != "look @Mai" || len(list[3].Mentions) != 1 {
		t.Fatalf("%+v", list)
	}
	// A picture that is passed on takes along what stood below it.
	content, err := secretContent(message{Kind: kindPhoto, Text: "look @Mai", mentionsJSON: named}, whatsmeow.UploadResponse{}, whatsmeow.UploadResponse{}, 0, 0)
	caption := content.GetImageMessage().GetCaption()
	if err != nil || caption.GetText() != "look @200@msgr" || len(caption.GetMentionedJID()) != 1 {
		t.Error(err, caption)
	}
	photo.Once = true
	if e.SendMedia("200", toJSON([]piece{photo}), "", "", "") == nil || len(messages(t, e, mai)) != 4 {
		t.Error("it must not go out as a picture that stays")
	}
}

func TestVotesOfAnEncryptedPollAreNoMessages(t *testing.T) {
	e := open(t)
	e.take(people())
	chat := waTypes.JID{User: fmt.Sprint(mai), Server: waTypes.MessengerServer}
	vote := &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_PollUpdateMessage{
		PollUpdateMessage: &waConsumerApplication.ConsumerApplication_PollUpdateMessage{PollCreationMessageKey: &waCommon.MessageKey{ID: proto.String("1")}},
	}}
	if !e.takeSecret(encrypted("2", mai, chat, 5, vote)) || len(messages(t, e, mai)) != 0 {
		t.Error("a vote is shown as something that was said")
	}
	if _, ok := fromArchive(&securehistory.DecryptedMessage{Message: packed(t, "3", mai, 6, content(vote))}, mai); ok {
		t.Error("and so out of the backup")
	}
}
