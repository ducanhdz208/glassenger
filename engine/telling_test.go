package engine

import (
	"encoding/json"
	"testing"
	"time"

	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	waTypes "go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/whatsmeow/proto/waCommon"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func reacted(t *testing.T, e *Engine, since int64) (list []Reacted) {
	t.Helper()
	text, err := e.Reacted(since)
	if err != nil || json.Unmarshal([]byte(text), &list) != nil {
		t.Fatal(text, err)
	}
	return
}

func TestOnlyReactionsOfOthersToOwnMessagesAreTold(t *testing.T) {
	e := open(t)
	e.take(people())
	_ = e.store.putMessage(message{Chat: mai, ID: "mine", Sender: me, TS: 50, Kind: kindText, Text: "hello?"}, table.ONE_TO_ONE)
	_ = e.store.putMessage(message{Chat: mai, ID: "photo", Sender: me, TS: 55, Kind: kindPhoto}, table.ONE_TO_ONE)
	_ = e.store.putMessage(message{Chat: mai, ID: "theirs", Sender: mai, TS: 60, Kind: kindText, Text: "yes"}, table.ONE_TO_ONE)
	up := func(id string, person int64, emoji string, at int64) *table.LSUpsertReaction {
		return &table.LSUpsertReaction{ThreadKey: mai, MessageId: id, ActorId: person, Reaction: emoji, TimestampMs: at}
	}
	e.take(&table.LSTable{LSUpsertReaction: []*table.LSUpsertReaction{
		up("mine", mai, "❤", 100), up("mine", me, "👍", 110), up("theirs", tuan, "😆", 120), up("theirs", me, "😆", 125), up("photo", tuan, "😮", 130), up("mine", mai, "👍", 90),
	}})
	got := reacted(t, e, 0)
	if len(got) != 2 || got[0].ID != "mine" || got[0].Name != "Mai" || got[0].Text != "hello?" || got[0].Chat != "200" || got[1].Text != kindPhoto || got[1].TS != 130 {
		t.Fatalf("%+v", got)
	}
	if got = reacted(t, e, 130); len(got) != 0 {
		t.Errorf("told already: %+v", got)
	}
	e.take(&table.LSTable{LSDeleteReaction: []*table.LSDeleteReaction{{ThreadKey: mai, MessageId: "photo", ActorId: tuan}}, LSDeleteMessage: []*table.LSDeleteMessage{{ThreadKey: mai, MessageId: "mine"}}})
	if got = reacted(t, e, 0); len(got) != 0 {
		t.Errorf("taken back, and unsent: %+v", got)
	}
}

func TestMentionsByNameAreKnown(t *testing.T) {
	e := open(t)
	e.take(people())
	const group = 900
	say := func(id, ids, types string, at int64) *table.LSInsertMessage {
		return &table.LSInsertMessage{ThreadKey: group, MessageId: id, SenderId: mai, TimestampMs: at, Text: id, MentionIds: ids, MentionTypes: types}
	}
	e.take(&table.LSTable{
		LSUpdateOrInsertThread: []*table.LSUpdateOrInsertThread{{ThreadKey: group, ThreadType: table.GROUP_THREAD, FolderName: "inbox", LastActivityTimestampMs: 1, MuteExpireTimeMs: -1}},
		LSInsertMessage:        []*table.LSInsertMessage{say("me", "300,100", "p,p", 1), say("other", "300", "p", 2), say("all", "900", "t", 3), say("silent", "100", "s", 4), say("none", "", "", 5)},
	})
	named := func() (found []string) {
		for _, m := range messages(t, e, group) {
			if m.Named {
				found = append(found, m.ID)
			}
		}
		return
	}
	if got := named(); len(got) != 1 || got[0] != "me" {
		t.Error(got)
	}
	muted := time.Now().Add(time.Hour).UnixMilli()
	e.take(&table.LSTable{LSUpdateOrInsertThread: []*table.LSUpdateOrInsertThread{{ThreadKey: group, ThreadType: table.GROUP_THREAD, FolderName: "inbox", LastActivityTimestampMs: 1, MuteExpireTimeMs: -1, MuteMentionExpireTimeMs: muted}}})
	if got := named(); len(got) != 0 {
		t.Error("they don't want to hear even that", got)
	}
}

func TestMentionsInEncryptedChats(t *testing.T) {
	e := open(t)
	group := waTypes.JID{User: "900", Server: waTypes.GroupServer}
	say := func(id, text string, jids ...string) {
		e.takeSecret(encrypted(id, mai, group, 1, &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_MessageText{
			MessageText: &waCommon.MessageText{Text: proto.String(text), MentionedJID: jids},
		}}))
	}
	say("5", "@100@msgr look", "100@msgr")
	say("6", "@300@msgr look", "300@msgr")
	got := messages(t, e, 900)
	if len(got) != 2 || !got[0].Named || got[1].Named {
		t.Errorf("%+v", got)
	}
}
