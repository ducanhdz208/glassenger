package engine

import (
	"fmt"
	"strings"
	"testing"
	"time"

	"go.mau.fi/mautrix-meta/pkg/messagix/securehistory"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
	"go.mau.fi/whatsmeow/proto/waArmadilloBackupCommon"
	"go.mau.fi/whatsmeow/proto/waArmadilloBackupMessage"
	"go.mau.fi/whatsmeow/proto/waArmadilloMiTransportAdminMessage"
	"google.golang.org/protobuf/proto"
)

func chosenInBackup(t *testing.T, id string, who, at int64, told *waArmadilloMiTransportAdminMessage.MiTransportAdminMessage) *securehistory.DecryptedMessage {
	t.Helper()
	inner, err := proto.Marshal(told)
	if err != nil {
		t.Fatal(err)
	}
	old := &securehistory.DecryptedMessage{Message: packed(t, id, who, at, content(words("")))}
	old.Message.Message.Payload = &waArmadilloBackupMessage.BackupMessage_MiTransportAdminMessage{MiTransportAdminMessage: &waArmadilloBackupCommon.Subprotocol{Payload: inner}}
	return old
}

func byNumber(theme int64) *waArmadilloMiTransportAdminMessage.MiTransportAdminMessage {
	return &waArmadilloMiTransportAdminMessage.MiTransportAdminMessage{Content: &waArmadilloMiTransportAdminMessage.MiTransportAdminMessage_XmatThemeColor_{
		XmatThemeColor: &waArmadilloMiTransportAdminMessage.MiTransportAdminMessage_XmatThemeColor{ThemeID: proto.String(fmt.Sprint(theme))}}}
}

func byName(theme string) *waArmadilloMiTransportAdminMessage.MiTransportAdminMessage {
	return &waArmadilloMiTransportAdminMessage.MiTransportAdminMessage{Content: &waArmadilloMiTransportAdminMessage.MiTransportAdminMessage_ChatThemeChanged_{
		ChatThemeChanged: &waArmadilloMiTransportAdminMessage.MiTransportAdminMessage_ChatThemeChanged{ThemeName: proto.String(theme)}}}
}

func TestAnotherThemeIsToldInTheChat(t *testing.T) {
	e := open(t)
	e.take(people())
	if err := e.noteThemes(readThemes(t), true); err != nil {
		t.Fatal(err)
	}
	e.takeSecret(encrypted("1", mai, address(mai, table.ENCRYPTED_OVER_WA_ONE_TO_ONE), 60, words("hi")))
	e.take(&table.LSTable{LSVerifyHybridThreadExists: []*table.LSVerifyHybridThreadExists{{ThreadKey: 555, ThreadJID: mai}}})
	describe := func(theme int64) {
		e.take(inbox(&table.LSDeleteThenInsertThread{ThreadKey: 555, ThreadType: table.ENCRYPTED_OVER_WA_ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 60000, ThemeFbid: theme}))
	}
	lines := func() (all []string) {
		for _, m := range messages(t, e, mai) {
			if m.Kind == kindInfo {
				all = append(all, m.Text)
			}
		}
		return
	}
	says := func(what string, want ...string) {
		t.Helper()
		if got := lines(); strings.Join(got, "|") != strings.Join(want, "|") {
			t.Errorf("%s: %q instead of %q", what, got, want)
		}
	}
	wears := func(what, theme string) {
		t.Helper()
		if c := shown(t, e)["200"]; c.Theme != theme || c.Unread {
			t.Errorf("%s: %+v", what, c)
		}
	}
	describe(7001)
	says("what it wore all along is no news")
	describe(7001)
	says("nor is the same once more")
	describe(7003)
	wears("the others have chosen", "7003")
	says("found out when asked", "The theme was changed to Plum")

	// The backup knows who it was, and its line takes the place of the other.
	archived := func(all ...*securehistory.DecryptedMessage) {
		if _, err := e.store.putAll(e.fromPage(all, mai), table.ENCRYPTED_OVER_WA_ONE_TO_ONE); err != nil {
			t.Fatal(err)
		}
	}
	now := time.Now().UnixMilli()
	archived(chosenInBackup(t, "a", mai, now-1000, byNumber(7003)), chosenInBackup(t, "b", me, now-3600000, byName("Harbour")))
	says("with names", "You changed the theme to Harbour", "Mai changed the theme to Plum")
	wears("an older choice changes nothing", "7003")

	// Only the backup tells this one.
	archived(chosenInBackup(t, "c", mai, now+5000, byName("Harbour")))
	wears("a later one does", "7001")
	archived(chosenInBackup(t, "c", mai, now+5000, byName("Harbour")))
	says("once", "You changed the theme to Harbour", "Mai changed the theme to Plum", "Mai changed the theme to Harbour")
	describe(7001)
	says("and the description that follows is no news", "You changed the theme to Harbour", "Mai changed the theme to Plum", "Mai changed the theme to Harbour")
}

func TestANormalChatLeavesTheWordsToFacebook(t *testing.T) {
	e := open(t)
	e.take(people())
	e.take(inbox(&table.LSDeleteThenInsertThread{ThreadKey: mai, ThreadType: table.ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 50, ThemeFbid: 7001}))
	e.take(&table.LSTable{LSUpdateThreadTheme: []*table.LSUpdateThreadTheme{{ThreadKey: mai, Unknown1: 7003}}})
	if list := messages(t, e, mai); len(list) != 0 || shown(t, e)["200"].Theme != "7003" {
		t.Errorf("%+v", list)
	}
}

func TestChoosingAThemeIsToldAsOnesOwn(t *testing.T) {
	e := open(t)
	e.take(people())
	_ = e.noteThemes(readThemes(t), true)
	e.takeSecret(encrypted("1", mai, address(mai, table.ENCRYPTED_OVER_WA_ONE_TO_ONE), 60, words("hi")))
	e.take(&table.LSTable{LSVerifyHybridThreadExists: []*table.LSVerifyHybridThreadExists{{ThreadKey: 555, ThreadJID: mai}}})
	answering(e)
	if err := e.SetTheme("200", "7003"); err != nil {
		t.Fatal(err)
	}
	list := messages(t, e, mai)
	if last := list[len(list)-1]; len(list) != 2 || last.Kind != kindInfo || last.Text != "You changed the theme to Plum" {
		t.Errorf("%+v", list)
	}
	e.take(&table.LSTable{LSUpdateThreadTheme: []*table.LSUpdateThreadTheme{{ThreadKey: 555, Unknown1: 7003}}})
	if again := messages(t, e, mai); len(again) != 2 {
		t.Error("its echo says nothing more")
	}
	if !reserved("theme:here:1") {
		t.Error("nobody else may write such a line")
	}
}

func TestAnOpenChatIsAskedForItsThemeUntilFacebookRefuses(t *testing.T) {
	e := open(t)
	e.take(people())
	e.take(inbox(&table.LSDeleteThenInsertThread{ThreadKey: mai, ThreadType: table.ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 50, ThemeFbid: 7001}))
	asked, say := answering(e)
	look := func(later bool) {
		if later {
			_, _ = e.store.db.Exec(`UPDATE glassenger_chats SET theme_asked = theme_asked - 30000`)
		}
		e.LookAtTheme("200")
	}
	say.LSDeleteThenInsertThread = []*table.LSDeleteThenInsertThread{{ThreadKey: mai, ThreadType: table.ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 50, ThemeFbid: 7003}}
	look(false)
	if len(*asked) != 1 || shown(t, e)["200"].Theme != "7003" {
		t.Error("what the others chose meanwhile", *asked)
	}
	look(false)
	if len(*asked) != 1 {
		t.Error("not twice at once")
	}
	look(true)
	if len(*asked) != 2 {
		t.Error("but again after a while")
	}
	say.LSHandleFailedTask = []*table.LSHandleFailedTask{{Message: "no"}}
	look(true)
	look(true)
	if len(*asked) != 3 {
		t.Error("asked on after a refusal", len(*asked))
	}
}
