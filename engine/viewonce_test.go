package engine

import (
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"strings"
	"testing"

	"go.mau.fi/whatsmeow/proto/waArmadilloApplication"
	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"go.mau.fi/whatsmeow/proto/waMediaTransport"
	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/securehistory"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func transported() *waMediaTransport.WAMediaTransport {
	return &waMediaTransport.WAMediaTransport{
		Integral:  &waMediaTransport.WAMediaTransport_Integral{DirectPath: proto.String("/v/once"), MediaKey: []byte{1}, FileSHA256: []byte{2}, FileEncSHA256: []byte{3}},
		Ancillary: &waMediaTransport.WAMediaTransport_Ancillary{Mimetype: proto.String("image/jpeg"), ObjectID: proto.String("9"), FileLength: proto.Uint64(10)},
	}
}

func ravenMessage(t *testing.T, id string, sender int64, chat waTypes.JID, at int64, how waArmadilloApplication.Armadillo_Content_RavenMessage_EphemeralType) *events.FBMessage {
	t.Helper()
	raven := &waArmadilloApplication.Armadillo_Content_RavenMessage{EphemeralType: how.Enum()}
	if err := raven.SetImageMessage(&waMediaTransport.ImageTransport{
		Integral:  &waMediaTransport.ImageTransport_Integral{Transport: transported()},
		Ancillary: &waMediaTransport.ImageTransport_Ancillary{Width: proto.Uint32(30), Height: proto.Uint32(40)},
	}); err != nil {
		t.Fatal(err)
	}
	news := encrypted(id, sender, chat, at, nil)
	news.Message = armadilloOf(&waArmadilloApplication.Armadillo_Content{Content: &waArmadilloApplication.Armadillo_Content_RavenMessageMsgr{RavenMessageMsgr: raven}})
	return news
}

func armadilloOf(content *waArmadilloApplication.Armadillo_Content) *waArmadilloApplication.Armadillo {
	return &waArmadilloApplication.Armadillo{Payload: &waArmadilloApplication.Armadillo_Payload{Payload: &waArmadilloApplication.Armadillo_Payload_Content{Content: content}}}
}

func played(id, of string, sender int64, chat waTypes.JID, at int64) *events.FBMessage {
	news := encrypted(id, sender, chat, at, nil)
	news.Message = armadilloOf(&waArmadilloApplication.Armadillo_Content{Content: &waArmadilloApplication.Armadillo_Content_RavenActionNotifMessage_{
		RavenActionNotifMessage: &waArmadilloApplication.Armadillo_Content_RavenActionNotifMessage{
			Key: &waCommon.MessageKey{ID: proto.String(of)}, ActionType: waArmadilloApplication.Armadillo_Content_RavenActionNotifMessage_PLAYED.Enum(),
		},
	}})
	return news
}

func kept(t *testing.T, e *Engine, table string) (count int) {
	t.Helper()
	if err := e.store.db.QueryRow(`SELECT count(*) FROM ` + table).Scan(&count); err != nil {
		t.Fatal(err)
	}
	return
}

func TestWhatMayBeLookedAtOnceIsKeptApart(t *testing.T) {
	e := open(t)
	e.take(people())
	chat := waTypes.JID{User: fmt.Sprint(mai), Server: waTypes.MessengerServer}
	e.takeSecret(ravenMessage(t, "1", mai, chat, 10, waArmadilloApplication.Armadillo_Content_RavenMessage_VIEW_ONCE))
	m := messages(t, e, mai)[0]
	if m.Kind != kindPhoto || m.Once != onceNew || m.URL != "" || m.Width != 30 || m.Height != 40 {
		t.Fatalf("%+v", m)
	}
	if kept(t, e, "glassenger_once") != 1 || kept(t, e, "glassenger_media") != 0 {
		t.Fatal("its key is with those of all other pictures")
	}
	if _, err := e.Media("200", "1"); err != errOnce {
		t.Error(err)
	}
	if _, err := e.File("200", "1"); err != errOnce {
		t.Error(err)
	}
	if e.Kept("200", "1") != "" || e.Forward("200", "1", "200") == nil {
		t.Error("it can be had another way")
	}
	if shared, _ := e.Shared("200", "media", 10); shared != "[]" {
		t.Error(shared)
	}
	if _, err := e.OpenOnce("200", "1"); err == nil {
		t.Error("there is no connection")
	}
	if messages(t, e, mai)[0].Once != onceNew {
		t.Error("what could not be fetched can be tried again")
	}
	// Looked at on another device of the person.
	e.takeSecret(played("2", "1", me, chat, 11))
	if m = messages(t, e, mai)[0]; m.Once != onceSeen || kept(t, e, "glassenger_once") != 0 {
		t.Fatalf("%+v", m)
	}
	// It comes a second time, as from the backup: it stays looked at.
	e.takeSecret(ravenMessage(t, "1", mai, chat, 10, waArmadilloApplication.Armadillo_Content_RavenMessage_VIEW_ONCE))
	if messages(t, e, mai)[0].Once != onceSeen || kept(t, e, "glassenger_once") != 0 {
		t.Error("it came back")
	}
	if _, err := e.OpenOnce("200", "1"); err == nil || !strings.Contains(err.Error(), "already") {
		t.Error(err)
	}
}

func TestOwnAndKeptPicturesToLookAtOnce(t *testing.T) {
	e := open(t)
	e.take(people())
	chat := waTypes.JID{User: fmt.Sprint(mai), Server: waTypes.MessengerServer}
	e.takeSecret(ravenMessage(t, "1", me, chat, 10, waArmadilloApplication.Armadillo_Content_RavenMessage_VIEW_ONCE))
	e.takeSecret(ravenMessage(t, "2", mai, chat, 11, waArmadilloApplication.Armadillo_Content_RavenMessage_KEEP_IN_CHAT))
	list := messages(t, e, mai)
	if list[0].Once != onceNew || kept(t, e, "glassenger_once") != 0 || list[1].Once != 0 || list[1].Kind != kindPhoto || list[1].URL != secretURL+"2" {
		t.Fatalf("%+v", list)
	}
	e.takeSecret(played("3", "1", mai, chat, 12))
	if list = messages(t, e, mai); list[0].Once != onceSeen || len(list) != 2 {
		t.Errorf("the other one has looked at it: %+v", list)
	}
	// Taken back, or deleted here, nothing is left to open.
	e.takeSecret(ravenMessage(t, "4", mai, chat, 13, waArmadilloApplication.Armadillo_Content_RavenMessage_ALLOW_REPLAY))
	if kept(t, e, "glassenger_once") != 1 {
		t.Fatal("not kept")
	}
	if err := e.DeleteForMe("200", "4"); err != nil || kept(t, e, "glassenger_once") != 0 {
		t.Error(err)
	}
}

func TestOutOfTheBackupWhatWasLookedAtStaysSo(t *testing.T) {
	e := open(t)
	wrapped := &waConsumerApplication.ConsumerApplication_ViewOnceMessage{}
	image := &waConsumerApplication.ConsumerApplication_ImageMessage{}
	if err := image.Set(&waMediaTransport.ImageTransport{Integral: &waMediaTransport.ImageTransport_Integral{Transport: transported()}}); err != nil {
		t.Fatal(err)
	}
	wrapped.ViewOnceContent = &waConsumerApplication.ConsumerApplication_ViewOnceMessage_ImageMessage{ImageMessage: image}
	entry := &securehistory.DecryptedMessage{Message: packed(t, "7", mai, 1234, content(&waConsumerApplication.ConsumerApplication_Content{
		Content: &waConsumerApplication.ConsumerApplication_Content_ViewOnceMessage{ViewOnceMessage: wrapped},
	}))}
	m, ok := fromArchive(entry, mai)
	e.complete(&m)
	if !ok || m.Kind != kindPhoto || m.Once != onceNew || m.secret == nil || m.Media != nil {
		t.Fatalf("%+v", m)
	}
	m.seenBy = []int64{me}
	if e.complete(&m); m.Once != onceSeen || m.secret != nil {
		t.Errorf("%+v", m)
	}
}

func TestAPictureToLookAtOnceInANormalChatOpensOneTime(t *testing.T) {
	server := httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) { _, _ = io.WriteString(w, "a picture") }))
	defer server.Close()
	before := loader.Transport
	loader.Transport = server.Client().Transport
	defer func() { loader.Transport = before }()
	e := open(t)
	e.take(&table.LSTable{
		LSInsertMessage: []*table.LSInsertMessage{{ThreadKey: tuan, MessageId: "mid.$o", SenderId: tuan, TimestampMs: 5}},
		LSInsertBlobAttachment: []*table.LSInsertBlobAttachment{{ThreadKey: tuan, MessageId: "mid.$o", AttachmentType: table.AttachmentTypeEphemeralImage,
			PreviewUrl: server.URL + "/once.jpg", PreviewWidth: 4, PreviewHeight: 3}},
	})
	m := messages(t, e, tuan)[0]
	if m.Kind != kindPhoto || m.Once != onceNew || m.URL != "" || m.Width != 4 {
		t.Fatalf("%+v", m)
	}
	if text, _ := e.Messages("300", 5); strings.Contains(text, "once.jpg") {
		t.Fatal("the app is told its address")
	}
	file, err := e.OpenOnce("300", "mid.$o")
	if err != nil {
		t.Fatal(err)
	}
	if data, _ := os.ReadFile(file); string(data) != "a picture" {
		t.Error(string(data))
	}
	if _, err = e.OpenOnce("300", "mid.$o"); err == nil {
		t.Error("a second time")
	}
	if e.CloseOnce("300", "mid.$o"); lies(file) || kept(t, e, "glassenger_once") != 0 || messages(t, e, tuan)[0].Once != onceSeen {
		t.Error("something is left of it")
	}
	// Read again from Facebook, and after a restart, it stays looked at.
	e.take(&table.LSTable{
		LSInsertMessage:        []*table.LSInsertMessage{{ThreadKey: tuan, MessageId: "mid.$o", SenderId: tuan, TimestampMs: 5}},
		LSInsertBlobAttachment: []*table.LSInsertBlobAttachment{{ThreadKey: tuan, MessageId: "mid.$o", AttachmentType: table.AttachmentTypeEphemeralImage, PreviewUrl: server.URL}},
	})
	if messages(t, e, tuan)[0].Once != onceSeen || kept(t, e, "glassenger_once") != 0 {
		t.Error("it came back")
	}
}
