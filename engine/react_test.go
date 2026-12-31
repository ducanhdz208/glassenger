package engine

import (
	"encoding/json"
	"fmt"
	"testing"

	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	waTypes "go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/securehistory"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func reaction(id, emoji string) *waConsumerApplication.ConsumerApplication_Content {
	return &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_ReactionMessage{
		ReactionMessage: &waConsumerApplication.ConsumerApplication_ReactionMessage{Key: &waCommon.MessageKey{ID: proto.String(id)}, Text: proto.String(emoji)},
	}}
}

func TestReactionsAreCounted(t *testing.T) {
	e := open(t)
	e.take(people())
	_ = e.store.putMessage(message{Chat: mai, ID: "mid.1", Sender: me, TS: 50, Kind: kindText, Text: "hello?"}, table.GROUP_THREAD)
	up := func(person int64, emoji string, at int64) *table.LSUpsertReaction {
		return &table.LSUpsertReaction{ThreadKey: mai, MessageId: "mid.1", ActorId: person, Reaction: emoji, TimestampMs: at}
	}
	e.take(&table.LSTable{LSUpsertReaction: []*table.LSUpsertReaction{up(mai, "❤", 1), up(tuan, "😆", 2), up(me, "❤️", 3)}})
	got := messages(t, e, mai)[0].Reactions
	if len(got) != 2 || got[0].Emoji != "❤️" || got[0].Count != 2 || !got[0].Mine || got[0].Who == "" || got[1].Mine {
		t.Errorf("%+v", got)
	}
	e.take(&table.LSTable{
		LSDeleteReaction: []*table.LSDeleteReaction{{ThreadKey: mai, MessageId: "mid.1", ActorId: tuan}},
		LSUpsertReaction: []*table.LSUpsertReaction{up(mai, "👍", 5)},
	})
	if got = messages(t, e, mai)[0].Reactions; len(got) != 2 || got[0].Emoji != "❤️" || got[0].Count != 1 || got[1].Emoji != "👍" {
		t.Errorf("one was changed and one taken back: %+v", got)
	}
}

func TestEncryptedReactionsComeAndGo(t *testing.T) {
	e := open(t)
	chat := waTypes.JID{User: "200", Server: waTypes.MessengerServer}
	e.takeSecret(encrypted("5", me, chat, 1, words("look")))
	e.takeSecret(encrypted("6", mai, chat, 2, reaction("5", "😮")))
	list := messages(t, e, mai)
	if len(list) != 1 || len(list[0].Reactions) != 1 || list[0].Reactions[0].Emoji != "😮" {
		t.Fatalf("%+v", list)
	}
	e.takeSecret(encrypted("7", mai, chat, 3, reaction("5", "")))
	if list = messages(t, e, mai); len(list[0].Reactions) != 0 {
		t.Errorf("%+v", list)
	}
}

func TestReactionsComeOutOfTheBackup(t *testing.T) {
	old := &securehistory.DecryptedMessage{Message: packed(t, "7", mai, 1234, content(words("first"))), Supplementals: map[string]*securehistory.DecryptedProtobuf{
		"a": packed(t, "8", tuan, 2000, content(reaction("7", "❤"))), "b": packed(t, "9", tuan, 3000, content(reaction("7", "😢"))), "c": packed(t, "10", me, 2500, content(reaction("7", "👍"))),
	}}
	m, ok := fromArchive(old, mai)
	if !ok || m.Reactions[tuan] != "😢" || m.Reactions[me] != "👍" {
		t.Errorf("%+v", m)
	}
}

func TestAReactionThatWasNotSentGoesAway(t *testing.T) {
	e := open(t)
	_ = e.store.putMessage(message{Chat: mai, ID: "mid.1", Sender: mai, TS: 50, Kind: kindText, Text: "hi"}, table.ONE_TO_ONE)
	if e.React(fmt.Sprint(mai), "mid.1", "❤") == nil {
		t.Error("there is no connection")
	}
	if got := messages(t, e, mai)[0].Reactions; len(got) != 0 {
		t.Errorf("%+v", got)
	}
	if e.React(fmt.Sprint(mai), "unknown", "❤") == nil {
		t.Error("there is no such message")
	}
}

func TestAReactionNamesTheMessage(t *testing.T) {
	m := message{Chat: 900, ID: "5", Sender: mai}
	key := func(kind table.ThreadType, m message) *waCommon.MessageKey {
		return secretReaction(m, kind, me, "❤").GetPayload().GetContent().GetReactionMessage().GetKey()
	}
	if k := key(table.ENCRYPTED_OVER_WA_GROUP, m); k.GetID() != "5" || k.GetFromMe() || k.GetParticipant() != "200@msgr" || k.GetRemoteJID() != "900@g.us" {
		t.Error(k)
	}
	if k := key(table.ENCRYPTED_OVER_WA_ONE_TO_ONE, message{Chat: mai, ID: "6", Sender: me}); !k.GetFromMe() || k.Participant != nil {
		t.Error(k)
	}
}

func TestEmojiOfSeveralPartsStayWhole(t *testing.T) {
	for plain, sent := range map[string]string{
		"❤️": "❤", "❤": "❤", "☠️": "☠", "‼️": "‼", "👍": "👍", "1️⃣": "1️⃣",
		"❤️‍🔥": "❤️‍🔥", "❤‍🔥": "❤️‍🔥", "🏳️‍🌈": "🏳️‍🌈", "😮‍💨": "😮‍💨",
	} {
		if got := onWire(plain); got != sent {
			t.Errorf("%q goes out as %q and not as %q", plain, got, sent)
		}
	}
	e := open(t)
	e.take(people())
	_ = e.store.putMessage(message{Chat: mai, ID: "mid.1", Sender: me, TS: 50, Kind: kindText, Text: "hello?"}, table.GROUP_THREAD)
	up := func(person int64, emoji string, at int64) *table.LSUpsertReaction {
		return &table.LSUpsertReaction{ThreadKey: mai, MessageId: "mid.1", ActorId: person, Reaction: emoji, TimestampMs: at}
	}
	e.take(&table.LSTable{LSUpsertReaction: []*table.LSUpsertReaction{up(mai, "❤‍🔥", 1), up(me, "❤️‍🔥", 2), up(tuan, "‼", 3)}})
	got := messages(t, e, mai)[0].Reactions
	if len(got) != 2 || got[0].Emoji != "❤️‍🔥" || got[0].Count != 2 || !got[0].Mine || got[1].Emoji != "‼️" {
		t.Errorf("%+v", got)
	}
	text, err := e.Reactors(fmt.Sprint(mai), "mid.1#2")
	var list []Reactor
	if err != nil || json.Unmarshal([]byte(text), &list) != nil || len(list) != 3 {
		t.Fatal(text, err)
	}
	if list[0].Name != "Mai Pham" || list[0].Emoji != "❤️‍🔥" || list[0].Me || !list[1].Me || list[0].Picture == "" || list[2].ID != fmt.Sprint(tuan) {
		t.Errorf("%+v", list)
	}
}

func TestAReactionToSeveralPicturesStandsBelowThemAll(t *testing.T) {
	e := open(t)
	blob := func(id string) *table.LSInsertBlobAttachment {
		return &table.LSInsertBlobAttachment{ThreadKey: tuan, MessageId: "mid.$a", AttachmentFbid: id, AttachmentType: table.AttachmentTypeImage, PreviewUrl: "https://p/" + id}
	}
	e.take(&table.LSTable{
		LSInsertMessage:        []*table.LSInsertMessage{{ThreadKey: tuan, MessageId: "mid.$a", SenderId: tuan, TimestampMs: 5}},
		LSInsertBlobAttachment: []*table.LSInsertBlobAttachment{blob("1"), blob("2"), blob("3")},
		LSUpsertReaction:       []*table.LSUpsertReaction{{ThreadKey: tuan, MessageId: "mid.$a", ActorId: tuan, Reaction: "😆", TimestampMs: 6}},
	})
	list := messages(t, e, tuan)
	if len(list) != 3 || len(list[0].Reactions) != 0 || len(list[1].Reactions) != 0 || len(list[2].Reactions) != 1 {
		t.Errorf("%+v", list)
	}
}

func TestAReactionInACommunityGoesToItsList(t *testing.T) {
	if reactionTask(1, "mid.1", table.COMMUNITY_GROUP, me, "👍").SyncGroup != 104 || reactionTask(1, "mid.1", table.GROUP_THREAD, me, "👍").SyncGroup != 1 {
		t.Error("in the wrong list Facebook says yes and does nothing")
	}
}
