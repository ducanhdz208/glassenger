package engine

import (
	"fmt"
	"testing"
	"time"

	"go.mau.fi/whatsmeow/proto/waArmadilloApplication"
	"go.mau.fi/whatsmeow/proto/waMsgApplication"
	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func TestSomeMessagesOnlyRunOutOnceTheyAreSeen(t *testing.T) {
	e := open(t)
	e.take(people())
	chat := waTypes.JID{User: fmt.Sprint(mai), Server: waTypes.MessengerServer}
	now := time.Now().Unix()
	lasting := func(id string, how waMsgApplication.MessageApplication_EphemeralSetting_EphemeralityType, seconds uint32) *events.FBMessage {
		news := encrypted(id, mai, chat, now-100, words(id))
		news.FBApplication = &waMsgApplication.MessageApplication{Metadata: &waMsgApplication.MessageApplication_Metadata{
			Ephemeral: &waMsgApplication.MessageApplication_Metadata_ChatEphemeralSetting{ChatEphemeralSetting: &waMsgApplication.MessageApplication_EphemeralSetting{
				EphemeralExpiration: proto.Uint32(seconds), EphemeralityType: how.Enum(),
			}},
		}}
		return news
	}
	e.takeSecret(lasting("1", waMsgApplication.MessageApplication_EphemeralSetting_SEEN_BASED_WITH_TIMER, 30))
	e.takeSecret(lasting("2", waMsgApplication.MessageApplication_EphemeralSetting_SEEN_ONCE, 0))
	e.overdue()
	list := messages(t, e, mai)
	if len(list) != 2 || list[0].Expires != 0 || list[1].Expires != 0 {
		t.Fatalf("nobody has seen them: %+v", list)
	}
	_ = e.store.markRead(mai, (now-100)*1000+999)
	begun := time.Now().UnixMilli()
	e.overdue()
	if list = messages(t, e, mai); list[0].Expires < begun+30_000 || list[0].Expires > begun+40_000 || list[1].Expires < begun+afterSeeing*1000 {
		t.Fatalf("%+v", list)
	}
	_, _ = e.store.db.Exec(`UPDATE glassenger_messages SET expires = 1 WHERE chat = ? AND id = '1'`, mai)
	e.vanish()
	// The backup still has it, and must not bring it back.
	e.takeSecret(lasting("1", waMsgApplication.MessageApplication_EphemeralSetting_SEEN_BASED_WITH_TIMER, 30))
	if list = messages(t, e, mai); len(list) != 1 || list[0].ID != "2" {
		t.Errorf("%+v", list)
	}
}

func TestWhoTookAScreenshotOrFilmedTheScreen(t *testing.T) {
	e := open(t)
	e.take(people())
	chat := waTypes.JID{User: fmt.Sprint(mai), Server: waTypes.MessengerServer}
	for i, what := range []waArmadilloApplication.Armadillo_Content_ScreenshotAction_ScreenshotType{
		waArmadilloApplication.Armadillo_Content_ScreenshotAction_SCREENSHOT_IMAGE, waArmadilloApplication.Armadillo_Content_ScreenshotAction_SCREEN_RECORDING,
	} {
		e.takeSecret(ofMessenger(fmt.Sprint(i+1), mai, chat, int64(10+i), &waArmadilloApplication.Armadillo_Content{Content: &waArmadilloApplication.Armadillo_Content_ScreenshotAction_{
			ScreenshotAction: &waArmadilloApplication.Armadillo_Content_ScreenshotAction{ScreenshotType: what.Enum()},
		}}))
	}
	if list := messages(t, e, mai); len(list) != 2 || list[0].Text != "Mai took a screenshot" || list[1].Text != "Mai recorded the screen" || list[0].Kind != kindInfo {
		t.Errorf("%+v", list)
	}
}

func TestANewKeyIsSaidOnce(t *testing.T) {
	e := open(t)
	e.take(people())
	chat := waTypes.JID{User: fmt.Sprint(mai), Server: waTypes.MessengerServer}
	changed := func(user string, device uint16) {
		e.handleSecret(t.Context(), nil, nil, &events.IdentityChange{JID: waTypes.JID{User: user, Device: device, Server: waTypes.MessengerServer}, Timestamp: time.Now()})
	}
	changed("200", 0) // there is no chat with them yet
	e.takeSecret(encrypted("1", mai, chat, 10, words("hi")))
	_ = e.store.markRead(mai, 11_000)
	changed("100", 0) // one's own
	changed("200", 1)
	changed("200", 2)
	list := messages(t, e, mai)
	if len(list) != 2 || list[1].Kind != kindInfo || list[1].Text != "Mai's encryption key changed" {
		t.Fatalf("%+v", list)
	}
	if chats(t, e)[0].Unread {
		t.Error("it is no news")
	}
}

func TestAGroupGetsNoTimerFromHere(t *testing.T) {
	e := open(t)
	_ = e.store.putMessage(message{Chat: 900, ID: "1", Sender: mai, TS: 5, Kind: kindText, Text: "hi"}, table.ENCRYPTED_OVER_WA_GROUP)
	if err := e.SetTimer("900", 3600); err != errGroupTimer {
		t.Error(err)
	}
	if len(messages(t, e, 900)) != 1 {
		t.Error("nothing is said about it in the chat")
	}
}
