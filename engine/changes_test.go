package engine

import (
	"context"
	"fmt"
	"testing"
	"time"

	"go.mau.fi/whatsmeow/proto/armadilloutil"
	"go.mau.fi/whatsmeow/proto/waArmadilloApplication"
	"go.mau.fi/whatsmeow/proto/waArmadilloXMA"
	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"go.mau.fi/whatsmeow/proto/waMsgApplication"
	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/securehistory"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

var (
	withMai = waTypes.JID{User: fmt.Sprint(mai), Server: waTypes.MessengerServer}
	trip    = waTypes.JID{User: "900", Server: waTypes.GroupServer}
)

func revocation(id string) *waConsumerApplication.ConsumerApplication {
	return &waConsumerApplication.ConsumerApplication{Payload: &waConsumerApplication.ConsumerApplication_Payload{
		Payload: &waConsumerApplication.ConsumerApplication_Payload_ApplicationData{ApplicationData: &waConsumerApplication.ConsumerApplication_ApplicationData{
			ApplicationContent: &waConsumerApplication.ConsumerApplication_ApplicationData_Revoke{Revoke: &waConsumerApplication.ConsumerApplication_RevokeMessage{Key: &waCommon.MessageKey{ID: proto.String(id)}}},
		}},
	}}
}

func revoke(id string, sender int64, chat waTypes.JID, target string) *events.FBMessage {
	news := encrypted(id, sender, chat, 20, nil)
	news.Message = revocation(target)
	return news
}

func rewording(target, text string, at int64) *waConsumerApplication.ConsumerApplication_Content {
	return &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_EditMessage{
		EditMessage: &waConsumerApplication.ConsumerApplication_EditMessage{Key: &waCommon.MessageKey{ID: proto.String(target)}, Message: &waCommon.MessageText{Text: proto.String(text)}, TimestampMS: proto.Int64(at)},
	}}
}

func TestOnlyTheAuthorTakesAMessageBack(t *testing.T) {
	for _, chat := range []waTypes.JID{withMai, trip} {
		e := open(t)
		id := number(chat.User)
		e.takeSecret(encrypted("1", mai, chat, 10, photo(t, []byte("key"))))
		e.takeSecret(encrypted("2", me, chat, 11, words("mine")))
		e.takeSecret(encrypted("3", me, chat, 12, reaction("1", "😮")))
		// It is taken, or it would be delivered again for ever, but nothing happens.
		if !e.takeSecret(revoke("4", tuan, chat, "1")) || !e.takeSecret(revoke("5", mai, chat, "2")) || !e.takeSecret(encrypted("1", tuan, chat, 13, words("forged"))) {
			t.Fatal("not taken")
		}
		if m := messages(t, e, id); len(m) != 2 || m[0].Kind != kindPhoto || len(m[0].Reactions) != 1 || m[1].Text != "mine" {
			t.Fatalf("%+v", m)
		}
		e.takeSecret(revoke("7", mai, chat, "1"))
		e.takeSecret(revoke("8", me, chat, "2"))
		for _, one := range messages(t, e, id) {
			if one.Kind != kindUnsent || one.Text != "" || one.URL != "" {
				t.Errorf("%+v", one)
			}
		}
		var left int
		if _ = e.store.db.QueryRow(`SELECT (SELECT count(*) FROM glassenger_media) + (SELECT count(*) FROM glassenger_reactions)`).Scan(&left); left != 0 {
			t.Error("something is left of them", left)
		}
	}
}

func TestWhatComesBeforeItsMessageWaitsForIt(t *testing.T) {
	e := open(t)
	e.takeSecret(revoke("1", mai, withMai, "10"))
	e.takeSecret(revoke("2", tuan, withMai, "11")) // not his, as will turn out
	e.takeSecret(encrypted("3", mai, withMai, 9, rewording("12", "latest", 9002)))
	e.takeSecret(encrypted("4", mai, withMai, 9, rewording("12", "earlier", 9001)))
	for _, one := range [][2]string{{"10", "oops"}, {"11", "stays"}, {"12", "first"}} {
		e.takeSecret(encrypted(one[0], mai, withMai, 8, words(one[1])))
	}
	// The backup still has the first words.
	old, _ := fromArchive(&securehistory.DecryptedMessage{Message: packed(t, "10", mai, 8000, content(words("oops")))}, mai)
	_ = e.store.putMessage(old, table.ENCRYPTED_OVER_WA_ONE_TO_ONE)
	if m := messages(t, e, mai); len(m) != 3 || m[0].Kind != kindUnsent || m[0].Text != "" || m[1].Text != "stays" || m[2].Text != "latest" {
		t.Errorf("%+v", m)
	}
}

func TestTheBackupObeysOnlyTheAuthor(t *testing.T) {
	old := &securehistory.DecryptedMessage{
		Message:       packed(t, "7", mai, 1234, content(words("hello"))),
		Supplementals: map[string]*securehistory.DecryptedProtobuf{"a": packed(t, "8", tuan, 2000, revocation("7"))},
	}
	if m, ok := fromArchive(old, 900); !ok || m.Text != "hello" || !m.Past {
		t.Errorf("%+v", m)
	}
}

func TestAnswersToNotesAndStories(t *testing.T) {
	e := open(t)
	inner, _ := armadilloutil.Marshal(content(words("so nice")), 1)
	outer, _ := armadilloutil.Marshal(&waMsgApplication.MessageApplication{Payload: &waMsgApplication.MessageApplication_Payload{
		Content: &waMsgApplication.MessageApplication_Payload_SubProtocol{SubProtocol: &waMsgApplication.MessageApplication_SubProtocolPayload{
			SubProtocol: &waMsgApplication.MessageApplication_SubProtocolPayload_ConsumerMessage{ConsumerMessage: inner},
		}},
	}}, 2)
	preview := photo(t, []byte("key")).GetImageMessage().GetImage()
	for i, card := range []*waArmadilloXMA.ExtendedContentMessage{
		{TargetType: waArmadilloXMA.ExtendedContentMessage_FB_STORY_REPLY.Enum(), AssociatedMessage: outer, Previews: []*waCommon.SubProtocol{preview}, Ctas: []*waArmadilloXMA.ExtendedContentMessage_CTA{{NativeURL: proto.String("https://www.facebook.com/stories/1")}}},
		{TargetType: waArmadilloXMA.ExtendedContentMessage_MSG_NOTE_REPLY.Enum(), AssociatedMessage: outer, SubtitleText: proto.String("tired")},
	} {
		news := encrypted(fmt.Sprint(i+1), mai, withMai, 10, nil)
		news.Message = &waArmadilloApplication.Armadillo{Payload: &waArmadilloApplication.Armadillo_Payload{Payload: &waArmadilloApplication.Armadillo_Payload_Content{
			Content: &waArmadilloApplication.Armadillo_Content{Content: &waArmadilloApplication.Armadillo_Content_ExtendedContentMessage{ExtendedContentMessage: card}},
		}}}
		e.takeSecret(news)
	}
	m := messages(t, e, mai)
	if len(m) != 2 || m[0].Kind != kindText || m[0].Text != "so nice" || m[0].About != aboutStory || m[0].Thumb != "glassenger:1#story" || m[0].Link == "" || m[0].URL != "" {
		t.Fatalf("%+v", m)
	}
	if m[1].Text != "so nice" || m[1].About != aboutNote || m[1].Quote != "tired" || m[1].Thumb != "" {
		t.Errorf("%+v", m[1])
	}
	e.take(&table.LSTable{
		LSInsertMessage:       []*table.LSInsertMessage{{ThreadKey: tuan, MessageId: "mid.$s", SenderId: tuan, TimestampMs: 5, Text: "wow", ReplySourceTypeV2: table.ReplySourceTypeFBStoryShare, ReplySourceId: "77"}},
		LSInsertXmaAttachment: []*table.LSInsertXmaAttachment{{MessageId: "mid.$s", AttachmentFbid: "1", PreviewUrl: "https://story", TitleText: "Story"}},
	})
	if m = messages(t, e, tuan); len(m) != 1 || m[0].Text != "wow" || m[0].About != aboutStory || m[0].Thumb != "https://story" || m[0].ReplyID != "" {
		t.Errorf("%+v", m)
	}
}

func TestThePastMakesNothingUnread(t *testing.T) {
	e := open(t)
	now := time.Now().UnixMilli()
	unread := func(chat int64) bool { return shown(t, e)[fmt.Sprint(chat)].Unread }
	say := func(id string, chat, sender, at int64, past bool) {
		if err := e.store.putMessage(message{Chat: chat, ID: id, Sender: sender, TS: at, Kind: kindText, Text: id, Past: past}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE); err != nil {
			t.Fatal(err)
		}
	}
	say("old", mai, mai, now-1000, true)
	if unread(mai) {
		t.Error("found in the backup")
	}
	say("old", mai, mai, now-1000, false)
	if !unread(mai) {
		t.Error("the same message came in live, so it is new")
	}
	e.Seen(fmt.Sprint(mai))
	if unread(mai) {
		t.Error("it was read")
	}
	thread := func(key, activity, readTo int64) *table.LSDeleteThenInsertThread {
		return &table.LSDeleteThenInsertThread{ThreadKey: key, ThreadType: table.ENCRYPTED_OVER_WA_ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: activity, LastReadWatermarkTimestampMs: readTo}
	}
	// Facebook's time of the message that was just read is a little later.
	e.take(inbox(thread(mai, now-400, 5), thread(501, 5000, 0), thread(502, 5000, 4000), thread(503, now-1000, 0), thread(504, 5000, 5000)))
	for chat, want := range map[int64]bool{mai: false, 501: false, 502: true, 503: true, 504: false} {
		if unread(chat) != want {
			t.Error(chat, !want)
		}
	}
	// The mark stays when the other key of a chat becomes known.
	e.take(&table.LSTable{LSVerifyHybridThreadExists: []*table.LSVerifyHybridThreadExists{{ThreadKey: 504, ThreadJID: tuan}}})
	say("older", tuan, tuan, 4900, true)
	if c, ok := shown(t, e)["300"]; !ok || c.Unread {
		t.Errorf("%+v", c)
	}
}

func TestOldUnreadChatsAreRepairedOnce(t *testing.T) {
	dir := t.TempDir()
	e, _ := Open(dir, &quiet{})
	now := time.Now().UnixMilli()
	for _, query := range []string{`DROP TRIGGER glassenger_put_away_again`, `ALTER TABLE glassenger_chats DROP COLUMN news`,
		fmt.Sprintf(`INSERT INTO glassenger_chats (id, type, folder, activity, read_to) VALUES (200, 15, 'inbox', 5000, 0), (300, 15, 'inbox', %d, 5)`, now-day)} {
		if _, err := e.store.db.Exec(query); err != nil {
			t.Fatal(err)
		}
	}
	e.store.shut()
	e, err := Open(dir, &quiet{})
	if err != nil {
		t.Fatal(err)
	}
	defer e.store.shut()
	if list := shown(t, e); list["200"].Unread || !list["300"].Unread {
		t.Errorf("%+v", list)
	}
}

func TestWhoIsThereIsAskedNowAndThen(t *testing.T) {
	e := open(t)
	looks := 0
	ctx, stop := context.WithCancel(t.Context())
	e.watchBy(ctx, time.Millisecond, func(context.Context) error {
		if looks++; looks == 4 {
			stop()
		}
		return nil
	})
	if looks != 4 {
		t.Error(looks)
	}
	e.lookedAt = time.Time{}
	refused := 0
	for range 2 { // opening the app again does not ask again either
		e.watchBy(t.Context(), time.Millisecond, func(context.Context) error {
			refused++
			return fmt.Errorf("%w: answer 403", errNotWelcome)
		})
	}
	if refused != 1 {
		t.Error("asked again after a refusal", refused)
	}
}
