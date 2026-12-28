package engine

import (
	"testing"
	"time"

	"go.mau.fi/whatsmeow/proto/waArmadilloApplication"
	"go.mau.fi/whatsmeow/proto/waArmadilloXMA"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func TestACardSaysWhatItIsAndWhereItLeads(t *testing.T) {
	card := func(title, action, kind string) *table.WrappedXMA {
		return &table.WrappedXMA{LSInsertXmaAttachment: &table.LSInsertXmaAttachment{TitleText: title, SourceText: "example.com", PreviewUrl: detourPath + "?a=1"}, CTA: &table.LSInsertAttachmentCta{ActionUrl: action, Type_: kind}}
	}
	s := describeCard(card("A title", "https://l.facebook.com/l.php?u=https%3A%2F%2Fexample.com%2Fa&h=secret", "xma_web_url"))
	if s.kind != kindLink || s.text != "A title\nexample.com" || s.link != "https://example.com/a" || s.picture == "" {
		t.Errorf("%+v", s)
	}
	if s = describeCard(card("", "", "xma_rtc_missed_video_call")); s.kind != kindCall && s.text == "" {
		t.Errorf("%+v", s)
	}
	for address, clean := range map[string]string{"/reel/5": site + "/reel/5", "intent://x": "", "javascript:alert(1)": "", "fb://profile/1": "", "http://a.b/c": "http://a.b/c"} {
		if got := cleanLink(address); got != clean {
			t.Error(address, got)
		}
	}
}

func TestEncryptedCardsHaveNames(t *testing.T) {
	extended := func(kind waArmadilloXMA.ExtendedContentMessage_ExtendedContentType, title, to string) *waArmadilloApplication.Armadillo_Content {
		return &waArmadilloApplication.Armadillo_Content{Content: &waArmadilloApplication.Armadillo_Content_ExtendedContentMessage{ExtendedContentMessage: &waArmadilloXMA.ExtendedContentMessage{
			TargetType: kind.Enum(), TitleText: proto.String(title), Ctas: []*waArmadilloXMA.ExtendedContentMessage_CTA{{ActionURL: proto.String(to)}},
		}}}
	}
	if s, ok := describeArmadillo(extended(waArmadilloXMA.ExtendedContentMessage_FB_SHORT, "", "https://www.facebook.com/reel/1")); !ok || s.text != "A reel on Facebook\nfacebook.com" || s.link == "" {
		t.Errorf("%+v", s)
	}
	if s, _ := describeArmadillo(extended(waArmadilloXMA.ExtendedContentMessage_RTC_MISSED_AUDIO_CALL, "", "")); s.kind != kindCall || s.text != "Missed voice call" {
		t.Errorf("%+v", s)
	}
	if _, ok := describeArmadillo(nil); ok {
		t.Error("nothing is no message")
	}
}

func TestCommunityGroupsAndNewGroupsAreShown(t *testing.T) {
	e := open(t)
	e.take(people())
	e.take(inbox(&table.LSDeleteThenInsertThread{ThreadKey: 700, ThreadType: table.COMMUNITY_GROUP, ThreadName: "Club", FolderName: "community", LastActivityTimestampMs: 50}))
	if c := shown(t, e)["700"]; !c.Group || c.Name != "Club" {
		t.Errorf("%+v", c)
	}
	if !e.addGroup(800, "Trip", time.UnixMilli(40), []int64{me, mai, tuan}) || e.addGroup(800, "Other", time.UnixMilli(90), nil) {
		t.Error("it is new once")
	}
	if c := shown(t, e)["800"]; !c.Group || !c.Encrypted || c.Name != "Trip" || c.Unread {
		t.Errorf("%+v", c)
	}
}

func TestANicknameNeedsAConnection(t *testing.T) {
	e := open(t)
	if e.Nickname("200", "200", "Cat") == nil {
		t.Error("nobody was told")
	}
	if payload, queue := (&nicknameTask{ThreadKey: 1, ContactID: 2}).Create(); toJSON(payload) != `{"thread_key":1,"contact_id":2,"nickname":"","sync_group":0}` || queue != "thread_participant_nickname" {
		t.Error(toJSON(payload), queue)
	}
}
