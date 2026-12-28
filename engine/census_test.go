package engine

import (
	"strings"
	"testing"

	waTypes "go.mau.fi/whatsmeow/types"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func inbox(threads ...*table.LSDeleteThenInsertThread) *table.LSTable {
	return &table.LSTable{LSDeleteThenInsertThread: threads}
}

func shown(t *testing.T, e *Engine) map[string]Chat {
	t.Helper()
	found := make(map[string]Chat)
	for _, c := range chats(t, e) {
		found[c.ID] = c
	}
	return found
}

func TestAChatThatWasMovedToEncryptionStaysInTheList(t *testing.T) {
	e := open(t)
	e.take(people())
	e.take(inbox(&table.LSDeleteThenInsertThread{ThreadKey: mai, ThreadType: table.ONE_TO_ONE, FolderName: "e2ee_cutover", LastActivityTimestampMs: 50}))
	if c, ok := shown(t, e)["200"]; !ok || !c.Encrypted {
		t.Fatal("the phone shows it, so it must be here", c, ok)
	}
	if kind, _ := e.store.chatType(mai); kind != table.ENCRYPTED_OVER_WA_ONE_TO_ONE {
		t.Error("what is sent there has to be encrypted", kind)
	}
	e.take(&table.LSTable{LSMoveThreadToE2EECutoverFolder: []*table.LSMoveThreadToE2EECutoverFolder{{ThreadKey: mai}}})
	if _, ok := shown(t, e)["200"]; !ok {
		t.Error("gone")
	}
}

func TestAnEncryptedMessageBringsAHiddenChatBack(t *testing.T) {
	e := open(t)
	e.take(inbox(&table.LSDeleteThenInsertThread{ThreadKey: tuan, ThreadType: table.ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 50}))
	e.takeSecret(encrypted("1", tuan, waTypes.JID{User: "300", Server: waTypes.MessengerServer}, 60, words("hi")))
	if c := shown(t, e)["300"]; !c.Encrypted || c.Snippet != "hi" {
		t.Errorf("%+v", c)
	}
}

func TestAnOldGroupIsShownUntilTheNewOneIsThere(t *testing.T) {
	e := open(t)
	e.take(inbox(&table.LSDeleteThenInsertThread{ThreadKey: 900, ThreadType: table.GROUP_THREAD, ThreadName: "Class", FolderName: "e2ee_cutover", LastActivityTimestampMs: 50}))
	if _, ok := shown(t, e)["900"]; !ok {
		t.Fatal("the group is missing")
	}
	e.take(inbox(&table.LSDeleteThenInsertThread{ThreadKey: 901, ThreadType: table.ENCRYPTED_OVER_WA_GROUP, ThreadName: "Class", FolderName: "inbox", LastActivityTimestampMs: 60}))
	e.take(&table.LSTable{LSCreateOpenToE2EEThreadLink: []*table.LSCreateOpenToE2EEThreadLink{{OpenThreadID: 900, ArmadilloThreadID: 901, ShowOpenMessageHistory: true}}})
	if list := shown(t, e); len(list) != 1 || list["901"].Name != "Class" {
		t.Errorf("now it is there twice, or not at all: %+v", list)
	}
}

func TestTheCensusNamesNobody(t *testing.T) {
	e := open(t)
	e.take(people())
	e.take(inbox(
		&table.LSDeleteThenInsertThread{ThreadKey: mai, ThreadType: table.ONE_TO_ONE, FolderName: "archived", ThreadName: "Secret", LastActivityTimestampMs: 50},
		&table.LSDeleteThenInsertThread{ThreadKey: tuan, ThreadType: table.ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 50},
	))
	if text := e.census(); !strings.Contains(text, "shown: 1") || !strings.Contains(text, "archived type 1: 1") || strings.Contains(text, "Secret") || strings.Contains(text, "200") {
		t.Error(text)
	}
}
