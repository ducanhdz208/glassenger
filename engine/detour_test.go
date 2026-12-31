package engine

import (
	"net/http"
	"strings"
	"testing"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func TestADetourIsNoPicture(t *testing.T) {
	const path = detourPath + "?entity_id=200"
	e := open(t)
	contact := func(urls ...string) {
		e.take(&table.LSTable{LSVerifyContactRowExists: []*table.LSVerifyContactRowExists{{ContactId: mai, Name: "Mai", ProfilePictureUrl: urls[0], ProfilePictureFallbackUrl: urls[1]}}})
	}
	contact("", path)
	_ = e.store.putMessage(message{Chat: mai, ID: "1", Sender: mai, TS: 50, Kind: kindPhoto, URL: path}, table.ONE_TO_ONE)
	if c := chats(t, e)[0]; c.Picture != "" {
		t.Error("the app can't load this", c.Picture)
	}
	if ids, _ := e.store.withoutPicture(1, 9); len(ids) != 1 {
		t.Error("she has no picture yet", ids)
	}
	if m := messages(t, e, mai)[0]; m.URL != secretURL+"1" || m.Face != "" {
		t.Error("the engine has to fetch the photo", m)
	}
	contact("https://x.fbcdn.net/real", path)
	contact("", path) // must not take the real one away again
	if c := chats(t, e)[0]; c.Picture != "https://x.fbcdn.net/real" {
		t.Error(c.Picture)
	}
}

func TestOldDetoursAreMoved(t *testing.T) {
	e := open(t)
	_, _ = e.store.db.Exec(`INSERT INTO glassenger_people (id, picture, asked) VALUES (200, '/messaging/lightspeed/media_fallback/?a=1', 77)`)
	if _, err := e.store.db.Exec(askAgain); err != nil {
		t.Fatal(err)
	}
	var picture, detour string
	var asked int64
	_ = e.store.db.QueryRow(`SELECT picture, detour, asked FROM glassenger_people WHERE id = 200`).Scan(&picture, &detour, &asked)
	if picture != "" || !strings.HasPrefix(detour, detourPath) || asked != 0 {
		t.Error(picture, detour, asked)
	}
}

func TestADetourOnlyLeadsToPictures(t *testing.T) {
	answer := func(status int, name, value string) *http.Response {
		return &http.Response{StatusCode: status, Header: http.Header{name: {value}}}
	}
	if to, _, err := whereTo(answer(302, "Location", "https://scontent.xx.fbcdn.net/a.jpg?b=c"), nil); err != nil || to != "https://scontent.xx.fbcdn.net/a.jpg?b=c" {
		t.Error(to, err)
	}
	if _, picture, err := whereTo(answer(200, "Content-Type", "image/jpeg"), []byte("x")); err != nil || len(picture) != 1 {
		t.Error(err)
	}
	for _, wrong := range []*http.Response{
		answer(302, "Location", "https://www.facebook.com/login"), answer(302, "Location", "http://scontent.fbcdn.net/a"), answer(302, "Location", "https://evilfbcdn.net/a"),
		answer(200, "Content-Type", "text/html"), answer(404, "A", "b"),
	} {
		if _, _, err := whereTo(wrong, []byte("x")); err == nil {
			t.Error("took this for a picture", wrong)
		}
	}
}

func TestAGroupKeepsItsLatestDetour(t *testing.T) {
	e := open(t)
	for _, path := range []string{"?a=old", "?a=new"} {
		e.take(inbox(&table.LSDeleteThenInsertThread{ThreadKey: 900, ThreadType: table.GROUP_THREAD, FolderName: "inbox", LastActivityTimestampMs: 5, ThreadPictureUrl: detourPath + path}))
	}
	var detour string
	_ = e.store.db.QueryRow(`SELECT detour FROM glassenger_chats WHERE id = 900`).Scan(&detour)
	if detour != detourPath+"?a=new" {
		t.Error(detour)
	}
}
