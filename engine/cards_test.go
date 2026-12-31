package engine

import (
	"fmt"
	"testing"

	"go.mau.fi/whatsmeow/proto/waArmadilloApplication"
	"go.mau.fi/whatsmeow/proto/waArmadilloXMA"
	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"go.mau.fi/whatsmeow/proto/waMediaTransport"
	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func ofMessenger(id string, sender int64, chat waTypes.JID, at int64, content *waArmadilloApplication.Armadillo_Content) *events.FBMessage {
	news := encrypted(id, sender, chat, at, nil)
	news.Message = armadilloOf(content)
	return news
}

func picture() *waMediaTransport.ImageTransport {
	return &waMediaTransport.ImageTransport{Integral: &waMediaTransport.ImageTransport_Integral{Transport: transported()},
		Ancillary: &waMediaTransport.ImageTransport_Ancillary{Width: proto.Uint32(30), Height: proto.Uint32(40)}}
}

func TestSeveralPicturesInOneEncryptedMessage(t *testing.T) {
	e := open(t)
	e.take(people())
	chat := waTypes.JID{User: fmt.Sprint(mai), Server: waTypes.MessengerServer}
	gallery := &waArmadilloApplication.Armadillo_Content_ImageGalleryMessage{}
	var all []*waMediaTransport.ImageTransport
	for range 11 {
		all = append(all, picture())
	}
	if err := gallery.Set(all); err != nil {
		t.Fatal(err)
	}
	e.takeSecret(ofMessenger("5", mai, chat, 10, &waArmadilloApplication.Armadillo_Content{Content: &waArmadilloApplication.Armadillo_Content_ImageGalleryMessage_{ImageGalleryMessage: gallery}}))
	e.takeSecret(encrypted("6", mai, chat, 11, reaction("5", "👍")))
	list := messages(t, e, mai)
	if len(list) != 11 || list[0].ID != "5" || list[1].ID != "5#01" || list[10].ID != "5#10" || list[10].Kind != kindPhoto || list[10].URL != secretURL+"5#10" || list[10].Width != 30 {
		t.Fatalf("%+v", list)
	}
	if len(list[10].Reactions) != 1 || len(list[0].Reactions) != 0 {
		t.Errorf("the reaction stands below them all: %+v", list)
	}
	revoke := encrypted("7", mai, chat, 12, nil)
	revoke.Message = &waConsumerApplication.ConsumerApplication{Payload: &waConsumerApplication.ConsumerApplication_Payload{Payload: &waConsumerApplication.ConsumerApplication_Payload_ApplicationData{
		ApplicationData: &waConsumerApplication.ConsumerApplication_ApplicationData{ApplicationContent: &waConsumerApplication.ConsumerApplication_ApplicationData_Revoke{
			Revoke: &waConsumerApplication.ConsumerApplication_RevokeMessage{Key: &waCommon.MessageKey{ID: proto.String("5")}},
		}},
	}}}
	e.takeSecret(revoke)
	if list = messages(t, e, mai); len(list) != 1 || list[0].Kind != kindUnsent || kept(t, e, "glassenger_media") != 0 {
		t.Errorf("taken back, nothing stays: %+v", list)
	}
}

func TestALinkWithItsPreview(t *testing.T) {
	e := open(t)
	e.take(people())
	chat := waTypes.JID{User: fmt.Sprint(mai), Server: waTypes.MessengerServer}
	preview := func(text string) *waConsumerApplication.ConsumerApplication_Content {
		said := &waConsumerApplication.ConsumerApplication_ExtendedTextMessage{
			Text: &waCommon.MessageText{Text: proto.String(text)}, MatchedText: proto.String("https://a.example/x"), CanonicalURL: proto.String("https://a.example/x"),
			Title: proto.String("A title"), Description: proto.String("About it"),
		}
		if err := said.SetThumbnail(picture()); err != nil {
			t.Fatal(err)
		}
		return &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_ExtendedTextMessage{ExtendedTextMessage: said}}
	}
	e.takeSecret(encrypted("1", mai, chat, 10, preview("https://a.example/x")))
	e.takeSecret(encrypted("2", mai, chat, 11, preview("look https://a.example/x")))
	list := messages(t, e, mai)
	if len(list) != 3 {
		t.Fatalf("%+v", list)
	}
	alone, card, words := list[0], list[1], list[2]
	if alone.Kind != kindLink || alone.Text != "A title\nAbout it" || alone.Link != "https://a.example/x" || alone.URL != secretURL+"1" {
		t.Errorf("%+v", alone)
	}
	if card.Kind != kindLink || card.ID != "2#1" || card.URL != secretURL+"2#1" || words.ID != "2" || words.Kind != kindText || words.Text != "look https://a.example/x" {
		t.Errorf("%+v %+v", card, words)
	}
	if snippet := chats(t, e)[0].Snippet; snippet != words.Text {
		t.Error("the list shows the words and not the card:", snippet)
	}
}

func TestCardsKeepTheirPictureAndContactsAreAllThere(t *testing.T) {
	e := open(t)
	e.take(people())
	chat := waTypes.JID{User: fmt.Sprint(mai), Server: waTypes.MessengerServer}
	packed, _ := proto.Marshal(picture())
	e.takeSecret(ofMessenger("1", mai, chat, 10, &waArmadilloApplication.Armadillo_Content{Content: &waArmadilloApplication.Armadillo_Content_ExtendedContentMessage{
		ExtendedContentMessage: &waArmadilloXMA.ExtendedContentMessage{
			TargetType: waArmadilloXMA.ExtendedContentMessage_FB_SHORT.Enum(), Previews: []*waCommon.SubProtocol{{Payload: packed, Version: proto.Int32(1)}},
		},
	}}))
	e.takeSecret(ofMessenger("2", mai, chat, 11, &waArmadilloApplication.Armadillo_Content{Content: &waArmadilloApplication.Armadillo_Content_CommonSticker_{
		CommonSticker: &waArmadilloApplication.Armadillo_Content_CommonSticker{StickerType: waArmadilloApplication.Armadillo_Content_CommonSticker_LARGE_LIKE.Enum()},
	}}))
	person := func(name, phone string) *waConsumerApplication.ConsumerApplication_ContactMessage {
		one := &waConsumerApplication.ConsumerApplication_ContactMessage{}
		if err := one.Set(&waMediaTransport.ContactTransport{Integral: &waMediaTransport.ContactTransport_Integral{
			Contact: &waMediaTransport.ContactTransport_Integral_Vcard{Vcard: "BEGIN:VCARD\nFN:" + name + "\nTEL:" + phone + "\nEND:VCARD"},
		}}); err != nil {
			t.Fatal(err)
		}
		return one
	}
	e.takeSecret(encrypted("3", mai, chat, 12, &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_ContactsArrayMessage{
		ContactsArrayMessage: &waConsumerApplication.ConsumerApplication_ContactsArrayMessage{Contacts: []*waConsumerApplication.ConsumerApplication_ContactMessage{person("Ann", "+1 2"), person("Ben", "+3 4")}},
	}}))
	list := messages(t, e, mai)
	if len(list) != 4 {
		t.Fatalf("%+v", list)
	}
	if list[0].Kind != kindLink || list[0].URL != secretURL+"1" || list[0].Width != 30 {
		t.Errorf("%+v", list[0])
	}
	if list[1].Kind != kindText || list[1].Text != "👍" || list[1].Big != 3 {
		t.Errorf("%+v", list[1])
	}
	if list[2].Text != "Ann\n+1 2" || list[2].Link != "tel:+12" || list[3].Text != "Ben\n+3 4" || list[3].Link != "tel:+34" || list[3].Kind != kindContact {
		t.Errorf("%+v %+v", list[2], list[3])
	}
}

func TestAPowerUpIsNoFile(t *testing.T) {
	e := open(t)
	e.take(&table.LSTable{
		LSInsertMessage:        []*table.LSInsertMessage{{ThreadKey: tuan, MessageId: "mid.$a", SenderId: tuan, TimestampMs: 5, Text: "yay"}},
		LSInsertBlobAttachment: []*table.LSInsertBlobAttachment{{ThreadKey: tuan, MessageId: "mid.$a", AttachmentType: table.AttachmentTypePowerUp, Filename: "boom"}},
	})
	if list := messages(t, e, tuan); len(list) != 1 || list[0].Kind != kindText || list[0].Text != "yay" || list[0].Name != "" {
		t.Errorf("%+v", list)
	}
	if !hasLink("see www.a.co") || !hasLink("HTTPS://x.y") || hasLink("https:// alone") || hasLink("awww.no") {
		t.Error("links")
	}
}
