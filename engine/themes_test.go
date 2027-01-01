package engine

import (
	"context"
	"encoding/json"
	"errors"
	"os"
	"strings"
	"testing"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// Written by hand after the shape that the sources named in themes.go agree on. The names, numbers and addresses are made up, but for
// the usual theme, which every chat begins with.
const madeUpThemes = `for (;;);{"data":{"messenger_thread_themes":[
	{"id":"196241301102133","accessibility_label":"Classic","app_color_mode":"LIGHT","fallback_color":"FF0099FF","gradient_colors":null,"background_asset":null,"alternative_themes":[]},
	{"id":"7001","accessibility_label":"Harbour theme","app_color_mode":"LIGHT","fallback_color":"FF205080","gradient_colors":["FF205080","FF30A0B0","FFF0B060"],
		"message_text_color":"FFFFFFFF","inbound_message_gradient_colors":["E6FFFFFF"],"inbound_message_text_color":"FF102030","background_gradient_colors":["FFEAF4FA"],
		"background_asset":{"id":"1","image":{"uri":"https://scontent.xx.fbcdn.net/v/harbour.jpg?oh=1&oe=2"}},"icon_asset":{"id":"2","image":{"uri":"https://scontent.xx.fbcdn.net/v/icon.png"}},
		"title_bar_background_color":"FFF4FAFD","composer_background_color":"FFF0F0F0","composer_input_background_color":null,"composer_tint_color":"FF205080","reaction_pill_background_color":"FFFFFFFF",
		"alternative_themes":[{"id":"7002","app_color_mode":"DARK","fallback_color":"FF90C0F0","gradient_colors":["FF305070","FF205060"],"inbound_message_gradient_colors":["FF182838"],
			"background_asset":{"id":"3","image":{"uri":"https://scontent.xx.fbcdn.net/v/harbour-night.jpg?oh=1"}}}]},
	null,
	{"id":"7003","accessibility_label":"Plum","fallback_color":"FF8040A0","gradient_colors":[],"background_asset":{"image":{"uri":"http://elsewhere.example/plum.jpg"}}},
	{"id":"","accessibility_label":"Nothing"},
	{"id":"7004","accessibility_label":"Broken","fallback_color":"pink"},
	{"id":"7005","accessibility_label":"New kind","fallback_color":{"color":"FF000000"}}
],"other":1}}`

func readThemes(t *testing.T) []Theme {
	t.Helper()
	var answer themesAnswer
	if err := answerOf([]byte(madeUpThemes), &answer); err != nil {
		t.Fatal(err)
	}
	list, err := answer.list()
	if err != nil {
		t.Fatal(err)
	}
	return list
}

func known(t *testing.T, e *Engine) map[string]Theme {
	t.Helper()
	text, err := e.Themes()
	var list []Theme
	if err != nil || json.Unmarshal([]byte(text), &list) != nil {
		t.Fatal(text, err)
	}
	found := make(map[string]Theme)
	for _, one := range list {
		found[one.ID] = one
	}
	return found
}

func TestReadingThemes(t *testing.T) {
	list := readThemes(t)
	if len(list) != 3 {
		t.Fatalf("what has neither a number nor a colour is no theme: %+v", list)
	}
	if !list[0].Usual || list[1].Usual || list[2].Usual {
		t.Error("only the first is the usual one")
	}
	harbour := list[1]
	if harbour.Name != "Harbour" || len(harbour.Light.Own) != 3 || harbour.Light.Own[2] != 0xFFF0B060 || harbour.Light.OwnWords != 0xFFFFFFFF || harbour.Light.Theirs[0] != 0xE6FFFFFF ||
		harbour.Light.TheirWords != 0xFF102030 || harbour.Light.Field != 0xFFF0F0F0 || harbour.Light.Bar != 0xFFF4FAFD || harbour.Light.Pill != 0xFFFFFFFF || !strings.Contains(harbour.Light.Picture, "harbour.jpg") {
		t.Errorf("by day: %+v", harbour)
	}
	if harbour.Dark == nil || len(harbour.Dark.Own) != 2 || harbour.Dark.Theirs[0] != 0xFF182838 || !strings.Contains(harbour.Dark.Picture, "night") {
		t.Errorf("by night: %+v", harbour.Dark)
	}
	if plum := list[2]; len(plum.Light.Own) != 1 || plum.Light.Own[0] != 0xFF8040A0 || plum.Light.Picture != "" || plum.Dark != nil {
		t.Errorf("a plain colour, and no picture from a stranger: %+v", plum)
	}
	for text, want := range map[string]int64{"FF0099FF": 0xFF0099FF, "#0099ff": 0xFF0099FF, "0099FF": 0xFF0099FF, "000099FF": 0, "": 0, "12": 0, "FF0099FF00": 0} {
		if got := colour(text); got != want {
			t.Errorf("%q: %x", text, got)
		}
	}
	for _, body := range []string{`{"data":{"messenger_thread_themes":[]}}`, `{"data":{"messenger_thread_themes":null}}`, `{"data":{}}`} {
		var answer themesAnswer
		if err := answerOf([]byte(body), &answer); err != nil {
			t.Fatal(err)
		} else if _, err = answer.list(); err == nil {
			t.Error("took this for an answer:", body)
		}
	}
	var one themeAnswer
	if err := answerOf([]byte(`{"data":{"messenger_thread_theme":{"id":7002,"app_color_mode":"DARK","gradient_colors":["FF305070"],"alternative_themes":[{"id":"7001","app_color_mode":"LIGHT","gradient_colors":["FF205080"]}]}}}`), &one); err != nil {
		t.Fatal(err)
	}
	if found, ok := one.Theme.read(); !ok || found.Dark.Own[0] != 0xFF305070 || found.Light.Own[0] != 0xFF205080 {
		t.Errorf("asked for by its dark half: %+v", found)
	}
}

func TestThemesStayWhenTheyAreNoLongerOffered(t *testing.T) {
	e := open(t)
	list := readThemes(t)
	if err := e.noteThemes(list, true); err != nil {
		t.Fatal(err)
	}
	if err := e.noteThemes([]Theme{{ID: "8000", Name: "Old", Light: ThemeSide{Own: []int64{1}}}}, false); err != nil {
		t.Fatal(err)
	}
	if all := known(t, e); len(all) != 4 || !all["7001"].Offered || all["8000"].Offered || !all["196241301102133"].Usual {
		t.Errorf("%+v", all)
	}
	list[2].Name = "Plum again"
	if err := e.noteThemes(list[1:], true); err != nil {
		t.Fatal(err)
	}
	text, _ := e.Themes()
	if all := known(t, e); len(all) != 4 || all["196241301102133"].Offered || all["7003"].Name != "Plum again" || strings.Index(text, "7001") > strings.Index(text, "7003") {
		t.Errorf("%+v", all)
	}
}

func TestEveryChatHasItsOwnTheme(t *testing.T) {
	e := open(t)
	e.take(people())
	row := func(key, theme int64, kind table.ThreadType) *table.LSTable {
		return inbox(&table.LSDeleteThenInsertThread{ThreadKey: key, ThreadType: kind, FolderName: "inbox", LastActivityTimestampMs: 50, ThemeFbid: theme})
	}
	wears := func(what, chat, theme string) {
		t.Helper()
		if c, ok := shown(t, e)[chat]; !ok || c.Theme != theme {
			t.Errorf("%s: %q instead of %q", what, c.Theme, theme)
		}
	}
	e.take(row(mai, 7001, table.ONE_TO_ONE))
	wears("told with the chat", "200", "7001")
	e.take(&table.LSTable{LSUpdateOrInsertThread: []*table.LSUpdateOrInsertThread{{ThreadKey: mai, ThreadType: table.ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 60}}})
	wears("half a description takes nothing away", "200", "7001")
	e.take(row(mai, 0, table.ONE_TO_ONE))
	wears("a whole one does", "200", "")
	e.take(&table.LSTable{LSUpdateThreadTheme: []*table.LSUpdateThreadTheme{{ThreadKey: mai, Unknown1: 7003, Unknown2: 0xFF8040A0}}})
	wears("somebody chose another one", "200", "7003")

	// From now on it is encrypted. The old chat goes on telling its theme until the new one has told its own.
	e.take(inbox(&table.LSDeleteThenInsertThread{ThreadKey: mai, ThreadType: table.ONE_TO_ONE, FolderName: "e2ee_cutover", LastActivityTimestampMs: 50, ThemeFbid: 7003}))
	wears("it keeps what it had", "200", "7003")
	if q := e.themeQuestion(mai); q != nil {
		t.Errorf("there is no key to ask with, and the old chat has told: %+v", q)
	}
	e.take(&table.LSTable{LSVerifyHybridThreadExists: []*table.LSVerifyHybridThreadExists{{ThreadKey: 555, ThreadJID: mai}}})
	if q := e.themeQuestion(mai); q == nil || q.ThreadFBID != 555 || q.SyncGroup != 95 {
		t.Errorf("the encrypted chat has to be asked for by its key: %+v", q)
	}
	e.take(row(555, 0, table.ENCRYPTED_OVER_WA_ONE_TO_ONE))
	wears("said nothing about it", "200", "7003")
	e.take(row(555, 7001, table.ENCRYPTED_OVER_WA_ONE_TO_ONE))
	wears("told by the encrypted chat", "200", "7001")
	e.take(row(mai, 7003, table.ONE_TO_ONE))
	wears("the old chat has nothing to say any more", "200", "7001")
	if q := e.themeQuestion(mai); q == nil {
		t.Error("somebody may have chosen another one since")
	}
	e.take(&table.LSTable{LSUpdateThreadTheme: []*table.LSUpdateThreadTheme{{ThreadKey: 555, Unknown1: 7002}}})
	wears("changed under its key", "200", "7002")
	if list := shown(t, e); len(list) != 1 {
		t.Errorf("the key must not become a chat of its own: %+v", list)
	}
}

func TestAThemeMovesAlongWithItsGroup(t *testing.T) {
	e := open(t)
	old := &table.LSDeleteThenInsertThread{ThreadKey: 900, ThreadType: table.GROUP_THREAD, ThreadName: "Class", FolderName: "e2ee_cutover", LastActivityTimestampMs: 50, ThemeFbid: 7001}
	e.take(inbox(old))
	e.take(inbox(&table.LSDeleteThenInsertThread{ThreadKey: 901, ThreadType: table.ENCRYPTED_OVER_WA_GROUP, ThreadName: "Class", FolderName: "inbox", LastActivityTimestampMs: 60}))
	e.take(&table.LSTable{LSCreateOpenToE2EEThreadLink: []*table.LSCreateOpenToE2EEThreadLink{{OpenThreadID: 900, ArmadilloThreadID: 901, ShowOpenMessageHistory: true}}})
	if c := shown(t, e)["901"]; c.Theme != "7001" {
		t.Errorf("%+v", c)
	}
	e.take(inbox(&table.LSDeleteThenInsertThread{ThreadKey: 901, ThreadType: table.ENCRYPTED_OVER_WA_GROUP, ThreadName: "Class", FolderName: "inbox", LastActivityTimestampMs: 60, ThemeFbid: 7003}))
	e.take(inbox(old))
	if c := shown(t, e)["901"]; c.Theme != "7003" {
		t.Errorf("%+v", c)
	}
}

func TestChoosingATheme(t *testing.T) {
	e := open(t)
	e.take(people())
	e.take(inbox(&table.LSDeleteThenInsertThread{ThreadKey: mai, ThreadType: table.ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 50, ThemeFbid: 1}))
	theme := func() string { return shown(t, e)["200"].Theme }
	first, err := e.tryOn(mai, 2)
	if err != nil || theme() != "2" {
		t.Fatal("it is shown at once", err)
	}
	second, _ := e.tryOn(mai, 3)
	first(false)
	if theme() != "3" {
		t.Error("the refusal of the first must not take away the second")
	}
	second(false)
	if theme() != "1" {
		t.Error("back to what counted, and not to what was refused:", theme())
	}
	first, _ = e.tryOn(mai, 2)
	second, _ = e.tryOn(mai, 3)
	first(true)
	second(false)
	if theme() != "2" || len(e.themes.changes) != 0 {
		t.Error("back to the one that Messenger took", theme())
	}
	if _, err = e.tryOn(4711, 2); err == nil {
		t.Error("there is no such chat")
	}
	if err = e.SetTheme("200", "3"); err == nil || theme() != "2" {
		t.Error("nothing changes without a connection")
	}
	if err = e.SetTheme("200", ""); err == nil {
		t.Error("no theme")
	}
}

func TestAskingForAnotherTheme(t *testing.T) {
	e := open(t)
	e.take(inbox(
		&table.LSDeleteThenInsertThread{ThreadKey: 900, ThreadType: table.GROUP_THREAD, FolderName: "inbox", LastActivityTimestampMs: 50},
		&table.LSDeleteThenInsertThread{ThreadKey: 700, ThreadType: table.COMMUNITY_GROUP, FolderName: "community", LastActivityTimestampMs: 50},
	))
	e.takeSecret(encrypted("1", tuan, address(tuan, table.ENCRYPTED_OVER_WA_ONE_TO_ONE), 60, words("hi")))
	task, err := e.themeTaskFor(900, 7001)
	if err != nil {
		t.Fatal(err)
	}
	if payload, queue := task.Create(); toJSON(payload) != `{"thread_key":900,"theme_fbid":7001,"source":null,"sync_group":1,"payload":null}` || queue != "thread_theme" || task.GetLabel() != "43" {
		t.Error(toJSON(payload), queue)
	}
	if task, err = e.themeTaskFor(700, 7001); err != nil || task.SyncGroup != 104 {
		t.Error("community", task, err)
	}
	answering(e) // Facebook lists no such chat
	if _, err = e.themeTaskFor(tuan, 7001); err == nil {
		t.Error("an encrypted chat without its key can't be addressed")
	}
	e.take(&table.LSTable{LSVerifyHybridThreadExists: []*table.LSVerifyHybridThreadExists{{ThreadKey: 555, ThreadJID: tuan}}})
	if task, err = e.themeTaskFor(tuan, 7001); err != nil || task.ThreadKey != 555 || task.SyncGroup != 95 {
		t.Error("encrypted", task, err)
	}
}

func TestThePictureOfAThemeIsKept(t *testing.T) {
	e := open(t)
	defer func() { themePicture = fetchPlain }()
	asked, answer := 0, error(nil)
	themePicture = func(_ context.Context, address string) ([]byte, error) {
		asked++
		return []byte(address), answer
	}
	if err := e.noteThemes(readThemes(t), true); err != nil {
		t.Fatal(err)
	}
	day, err := e.ThemePicture("7001", false)
	night, err2 := e.ThemePicture("7001", true)
	if err != nil || err2 != nil || day == night || asked != 2 {
		t.Fatal(day, night, asked, err, err2)
	}
	if _, err = e.ThemePicture("7003", true); err == nil || asked != 2 {
		t.Error("it has none")
	}
	change := func(address string) {
		list := readThemes(t)
		list[1].Light.Picture = address
		if err := e.noteThemes(list, true); err != nil {
			t.Fatal(err)
		}
	}
	change("https://scontent.yy.fbcdn.net/v/harbour.jpg?oh=9") // signed anew, on another server
	if again, err := e.ThemePicture("7001", false); err != nil || again != day || asked != 2 {
		t.Error("the same picture must not be fetched twice", asked, err)
	}
	change("https://scontent.xx.fbcdn.net/v/harbour-new.jpg?oh=9")
	answer = errors.New("the picture's server said 403")
	if again, err := e.ThemePicture("7001", false); err != nil || again != day {
		t.Error("better the old one than none", again, err)
	}
	answer = nil
	fresh, err := e.ThemePicture("7001", false)
	if _, gone := os.Stat(day); err != nil || fresh == day || gone == nil {
		t.Error("the new one takes its place", fresh, err)
	}
	e.take(inbox(&table.LSDeleteThenInsertThread{ThreadKey: mai, ThreadType: table.ONE_TO_ONE, FolderName: "inbox", LastActivityTimestampMs: 50, ThemeFbid: 7001}))
	e.tidyThemes()
	if _, err = os.Stat(night); err != nil {
		t.Error("a chat still wears it")
	}
	e.take(&table.LSTable{LSUpdateThreadTheme: []*table.LSUpdateThreadTheme{{ThreadKey: mai, Unknown1: classicTheme}}})
	e.tidyThemes()
	if _, err = os.Stat(night); err == nil {
		t.Error("nobody wears it any more")
	}
}

func TestTheJournalTellsAboutThemes(t *testing.T) {
	e := open(t)
	e.take(inbox(
		&table.LSDeleteThenInsertThread{ThreadKey: 900, ThreadType: table.GROUP_THREAD, FolderName: "inbox", LastActivityTimestampMs: 50, ThemeFbid: 7001},
		&table.LSDeleteThenInsertThread{ThreadKey: 901, ThreadType: table.GROUP_THREAD, FolderName: "inbox", LastActivityTimestampMs: 50, ThemeFbid: classicTheme},
	))
	if text := e.themeCensus(); text != "themes: told for 2 of 2 chats and by an older chat for 0, 1 are not the usual one, 0 of these known" {
		t.Error(text)
	}
}
