package engine

import (
	"os"
	"strings"
	"testing"

	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"go.mau.fi/whatsmeow/proto/waMediaTransport"
	waTypes "go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/securehistory"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func photo(t *testing.T, key []byte) *waConsumerApplication.ConsumerApplication_Content {
	t.Helper()
	inner, err := proto.Marshal(&waMediaTransport.ImageTransport{
		Integral: &waMediaTransport.ImageTransport_Integral{Transport: &waMediaTransport.WAMediaTransport{
			Integral:  &waMediaTransport.WAMediaTransport_Integral{DirectPath: proto.String("/v/first"), MediaKey: key, FileSHA256: []byte("s"), FileEncSHA256: []byte("e")},
			Ancillary: &waMediaTransport.WAMediaTransport_Ancillary{ObjectID: proto.String("obj")},
		}},
		Ancillary: &waMediaTransport.ImageTransport_Ancillary{Width: proto.Uint32(300), Height: proto.Uint32(700)},
	})
	if err != nil {
		t.Fatal(err)
	}
	return &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_ImageMessage{
		ImageMessage: &waConsumerApplication.ConsumerApplication_ImageMessage{
			Image: &waCommon.SubProtocol{Payload: inner, Version: proto.Int32(1)}, Caption: &waCommon.MessageText{Text: proto.String("look")},
		},
	}}
}

func TestAnEncryptedPhotoCanBeOpenedLater(t *testing.T) {
	e := open(t)
	if !e.takeSecret(encrypted("7", mai, waTypes.JID{User: "200", Server: waTypes.MessengerServer}, 10, photo(t, []byte("key")))) {
		t.Fatal("not stored")
	}
	m := messages(t, e, mai)
	if len(m) != 1 || m[0].URL != "orbit:7" || m[0].Width != 300 || m[0].Height != 700 || m[0].Text != "look" || m[0].Kind != kindPhoto {
		t.Fatalf("%+v", m)
	}
	if _, err := e.Media("200", "7"); err == nil || !strings.Contains(err.Error(), "not connected") {
		t.Error("there is no connection in a test:", err)
	}
	if _, err := e.Media("200", "8"); err == nil {
		t.Error("made up a picture")
	}
	if err := e.Forget(); err != nil {
		t.Fatal(err)
	}
	if _, err := os.Stat(e.pictures); !os.IsNotExist(err) {
		t.Error("opened pictures are left behind")
	}
}

func TestTheHistoryBringsAFreshAddress(t *testing.T) {
	files := []securehistory.ArchiveAttachment{{ObjectID: "other", URL: "/v/wrong"}, {ObjectID: "obj", URL: "https://cdn.example/v/fresh?x=1"}}
	if m := openMedia(photo(t, []byte("key")), files); m == nil || m.Path != "/v/fresh?x=1" || string(m.Key) != "key" || m.Object != "obj" {
		t.Errorf("%+v", m)
	}
	if m := openMedia(photo(t, nil), nil); m != nil {
		t.Error("nobody can open a picture without a key")
	}
	if openMedia(words("hi"), nil) != nil || openMedia(nil, nil) != nil {
		t.Error("a text has no picture")
	}
}

func TestSeveralPhotosInOneMessage(t *testing.T) {
	e := open(t)
	e.take(&table.LSTable{
		LSInsertMessage: []*table.LSInsertMessage{{ThreadKey: mai, MessageId: "mid.$p", SenderId: mai, TimestampMs: 5}},
		LSInsertBlobAttachment: []*table.LSInsertBlobAttachment{
			{MessageId: "mid.$p", AttachmentType: table.AttachmentTypeImage, PreviewUrl: "https://1"}, {MessageId: "mid.$p", AttachmentType: table.AttachmentTypeImage, PreviewUrl: "https://2"},
		},
	})
	if m := messages(t, e, mai); len(m) != 2 || m[0].URL != "https://1" || m[1].URL != "https://2" {
		t.Errorf("%+v", m)
	}
	e.take(&table.LSTable{LSDeleteMessage: []*table.LSDeleteMessage{{ThreadKey: mai, MessageId: "mid.$p"}}})
	if m := messages(t, e, mai); len(m) != 1 || m[0].Kind != kindUnsent || m[0].URL != "" {
		t.Errorf("unsent pictures are still there: %+v", m)
	}
}
