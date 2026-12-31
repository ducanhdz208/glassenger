package engine

import (
	"bytes"
	"image"
	encoder "image/jpeg"
	"os"
	"path/filepath"
	"testing"
	"time"

	"go.mau.fi/whatsmeow"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func blob(number, url string) *table.LSInsertBlobAttachment {
	return &table.LSInsertBlobAttachment{ThreadKey: tuan, MessageId: "mid.p", AttachmentFbid: number, AttachmentType: table.AttachmentTypeImage, PreviewUrl: url, PreviewWidth: 4, PreviewHeight: 3}
}

func pictures(blobs ...*table.LSInsertBlobAttachment) *table.LSTable {
	return &table.LSTable{
		LSInsertMessage:        []*table.LSInsertMessage{{ThreadKey: tuan, MessageId: "mid.p", SenderId: me, TimestampMs: 7}},
		LSInsertBlobAttachment: blobs,
	}
}

func TestAPictureThatIsNamedTwiceIsShownOnce(t *testing.T) {
	e := open(t)
	e.take(pictures(blob("1", "https://x/a.jpg"), blob("1", "https://x/a.jpg")))
	if list := messages(t, e, tuan); len(list) != 1 {
		t.Errorf("%d: %+v", len(list), list)
	}
	// Two that were sent on purpose stay two, and what is read again with fewer pictures loses the rest.
	e.take(pictures(blob("1", "https://x/a.jpg"), blob("2", "https://x/a.jpg")))
	if list := messages(t, e, tuan); len(list) != 2 {
		t.Errorf("%d: %+v", len(list), list)
	}
	e.take(pictures(blob("1", "https://x/a.jpg")))
	if list := messages(t, e, tuan); len(list) != 1 {
		t.Errorf("%d: %+v", len(list), list)
	}
}

func TestDoubledPicturesOfOlderVersionsGo(t *testing.T) {
	e := open(t)
	for id, url := range map[string]string{"mid.1": "https://x/a.jpg?s=1", "mid.1#1": "https://x/a.jpg?s=2", "mid.1#2": "https://x/b.jpg?s=1", "mid.2": "glassenger:mid.2"} {
		_ = e.store.putMessage(message{Chat: tuan, ID: id, Sender: me, TS: 5, Kind: kindPhoto, URL: url}, table.ONE_TO_ONE)
	}
	if _, err := e.store.db.Exec(tidied); err != nil {
		t.Fatal(err)
	}
	if list := messages(t, e, tuan); len(list) != 3 {
		t.Errorf("%d: %+v", len(list), list)
	}
}

func TestAPictureStandsInTheChatBeforeItIsSent(t *testing.T) {
	e := open(t)
	var data bytes.Buffer
	_ = encoder.Encode(&data, image.NewRGBA(image.Rect(0, 0, 40, 30)), nil)
	file := filepath.Join(t.TempDir(), "one.jpg")
	_ = os.WriteFile(file, data.Bytes(), 0o600)
	for chat, kind := range map[int64]table.ThreadType{tuan: table.ONE_TO_ONE, mai: table.ENCRYPTED_OVER_WA_ONE_TO_ONE} {
		_ = e.store.putMessage(message{Chat: chat, ID: "first", Sender: chat, TS: 5, Kind: kindText, Text: "hi"}, kind)
	}
	for _, chat := range []string{"200", "300"} {
		if err := e.SendPictures(chat, file+"\n"+file, ""); err != nil {
			t.Fatal(err)
		}
		list := messages(t, e, number(chat))
		if len(list) != 3 || list[1].Kind != kindPhoto || list[1].Width != 40 || list[1].Height != 30 || !list[1].Mine {
			t.Fatalf("%+v", list)
		}
		if opened, err := e.Media(chat, list[1].ID); err != nil {
			t.Error(err)
		} else if kept, _ := os.ReadFile(opened); !bytes.Equal(kept, data.Bytes()) {
			t.Error("it is another picture")
		}
	}
	// Nobody is connected here, so they fail, and can be sent again.
	for wait := 0; wait < 60; wait++ {
		if messages(t, e, tuan)[2].State == stateFailed {
			break
		}
		time.Sleep(50 * time.Millisecond)
	}
	if last := messages(t, e, tuan)[2]; last.State != stateFailed || e.Again("300", last.ID) != nil {
		t.Errorf("%+v", last)
	}
	if e.SendPictures("300", "/nowhere", "") == nil {
		t.Error("there is no such picture")
	}
}

func TestAPictureKeepsItsFileWhenItGetsItsName(t *testing.T) {
	e := open(t)
	_ = e.store.putMessage(message{Chat: tuan, ID: "local:5", OTID: "5", Sender: me, TS: 5, Kind: kindPhoto, URL: secretURL + "local:5", State: stateSending}, table.ONE_TO_ONE)
	if err := e.store.settle(tuan, "local:5", "mid.5", 6, stateSent); err != nil {
		t.Fatal(err)
	}
	if m := messages(t, e, tuan)[0]; m.ID != "mid.5" || m.URL != secretURL+"mid.5" || m.Tag != "5" {
		t.Errorf("%+v", m)
	}
}

func TestAnEncryptedPictureCanBeOpenedByTheOtherSide(t *testing.T) {
	content, err := secretContent(message{Kind: kindPhoto, Width: 1200, Height: 900}, whatsmeow.UploadResponse{DirectPath: "/v/a", ObjectID: "9", MediaKey: []byte{1}, FileSHA256: []byte{2}, FileEncSHA256: []byte{3}}, whatsmeow.UploadResponse{}, 0, 0)
	if err != nil {
		t.Fatal(err)
	}
	m := openMedia(content, nil)
	if m == nil || m.Path != "/v/a" || m.Object != "9" || m.Width != 1200 || m.Height != 900 || len(m.Key) != 1 {
		t.Errorf("%+v", m)
	}
}

func TestWhoIsCloseIsWhoOneTalksTo(t *testing.T) {
	e := open(t)
	now := time.Now().UnixMilli()
	const day = 86_400_000
	say := func(chat, sender int64, count int, days int64, kind table.ThreadType) {
		for i := range count {
			_ = e.store.putMessage(message{Chat: chat, ID: string(rune('a'+i)) + time.UnixMilli(days).String() + string(rune(sender)), Sender: sender, TS: now - days*day - int64(i), Kind: kindText, Text: "x"}, kind)
		}
	}
	say(mai, me, 6, 2, table.ONE_TO_ONE)
	say(mai, mai, 6, 2, table.ONE_TO_ONE)
	say(tuan, tuan, 9, 0, table.ONE_TO_ONE)   // writes a lot, and gets no answer
	say(900, tuan, 20, 0, table.GROUP_THREAD) // a loud group
	say(901, me, 9, 60, table.ONE_TO_ONE)     // long ago
	list := shown(t, e)
	if !(list["200"].Close > list["300"].Close && list["200"].Close > list["900"].Close && list["300"].Close > list["901"].Close) {
		t.Errorf("mai %v, tuan %v, group %v, long ago %v", list["200"].Close, list["300"].Close, list["900"].Close, list["901"].Close)
	}
}
