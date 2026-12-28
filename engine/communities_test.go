package engine

import (
	"testing"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func TestAChatOfACommunityNamesTheCommunity(t *testing.T) {
	e := open(t)
	e.take(inbox(
		&table.LSDeleteThenInsertThread{ThreadKey: 27, ThreadType: communityChat, ThreadName: "Garden Club", ThreadPictureUrl: "https://x/club", FolderName: "community", LastActivityTimestampMs: 50},
		&table.LSDeleteThenInsertThread{ThreadKey: 28, ThreadType: table.COMMUNITY_GROUP, ThreadName: "Main chat", ThreadPictureUrl: "https://x/bubble", FolderName: "community", LastActivityTimestampMs: 60, ParentThreadKey: 27},
	))
	list := shown(t, e)
	if len(list) != 1 || list["28"].Name != "Garden Club · Main chat" || list["28"].Picture != "https://x/club" || list["28"].Spare != "https://x/bubble" {
		t.Errorf("%+v", list)
	}
}

func TestTheThumbIsAnEmoji(t *testing.T) {
	m := &table.WrappedMessage{LSInsertMessage: &table.LSInsertMessage{StickerId: 369239383222810}, Stickers: []*table.LSInsertStickerAttachment{{PreviewUrl: "https://x/39178562_1505197616293642_n.png"}}}
	if kind, text, url := describe(m); kind != kindText || text != "👍" || url != "" {
		t.Error(kind, text, url)
	}
	e := open(t)
	_ = e.store.putMessage(message{Chat: mai, ID: "mid.1", Sender: mai, TS: 5, Kind: kindSticker, URL: "https://x/v/t39/39178562_1505197616293642_54_n.png?a=b"}, table.ONE_TO_ONE)
	if _, err := e.store.db.Exec(askAgain); err != nil {
		t.Fatal(err)
	}
	if m := messages(t, e, mai)[0]; m.Kind != kindText || m.Text != "👍" || m.URL != "" {
		t.Errorf("%+v", m)
	}
}
