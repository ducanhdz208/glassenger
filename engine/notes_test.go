package engine

import (
	"encoding/json"
	"fmt"
	"strings"
	"testing"
	"time"
)

func friends(t *testing.T, e *Engine) (list []Friend) {
	t.Helper()
	text, err := e.People()
	if err != nil || json.Unmarshal([]byte(text), &list) != nil {
		t.Fatal(text, err)
	}
	return
}

func TestTheRowOfPeople(t *testing.T) {
	var tray trayAnswer
	contact := func(id, bucket int, first string) string {
		return fmt.Sprintf(`{"contact":{"id":"%d","name":"N%d","profile_picture":{"uri":"https://x/%d"},"story_bucket":{"nodes":[{"id":"%d","first_story_to_show":%s}]}}}`, id, id, id, bucket, first)
	}
	body := `for (;;);{"data":{"viewer":{"actor":{"contacts_home_renderer":{"viewer":{"messenger_inbox_tray_contacts":[` +
		contact(tuan, 13, `{"id":"a"}`) + `,{"contact":null},` + contact(mai, 12, `{"id":"b"}`) + `,` + contact(400, 14, "null") + `]}}}}}}` + "\n" + `{"label":"later"}`
	if err := answerOf([]byte(body), &tray); err != nil {
		t.Fatal(err)
	}
	row, err := tray.people()
	if err != nil || len(row) != 3 || !row[0].up || row[2].up || row[1].bucket != 12 {
		t.Fatalf("%+v %v", row, err)
	}
	now := time.Now().Unix()
	var buckets bucketsAnswer
	card := func(at int64, status string) string {
		return fmt.Sprintf(`{"node":{"id":"c3Rvcnk=","story_card_info":{"can_viewer_text_reply":true,"reply_thread_expiration_time":"1900000000"},"creation_time":%d,"story_overlays":[{"__typename":"X"},%s]}}`, at, status)
	}
	body = `{"data":{"nodes":[null,{"id":"12","unified_stories_with_notes":{"edges":[` + card(now-90, `{"msgr_user_rich_status":{"id":"7","description":"older"}}`) + `,` +
		card(now-60, `{"msgr_user_rich_status":{"id":"8","description":"hello","music_metadata":{"license_music":[{"title":{"text":"Song"}}]}}}`) + `,` + card(now, `{}`) +
		`]}},{"id":"13","unified_stories_with_notes":{"edges":[` + card(now-25*60*60, `{"msgr_user_rich_status":{"id":"9","description":"from yesterday"}}`) + `]}}]}}`
	if err = answerOf([]byte(body), &buckets); err != nil {
		t.Fatal(err)
	}
	e := open(t)
	e.take(people())
	if err = e.keepPeople(row, buckets.notes(), true); err != nil {
		t.Fatal(err)
	}
	e.keepOwnNote(&richStatus{Description: "mine", Expires: now + 100}, "PUBLIC")
	e.keepOwnNote(&richStatus{Description: "mine", Expires: now + 100}, "") // read again, without saying for whom
	e.present, e.presentAt = map[int64]bool{tuan: true}, time.Now()
	list := friends(t, e)
	if len(list) != 4 || !list[0].Me || list[0].Note != "mine" || list[0].Audience != "PUBLIC" || !list[2].Answers || list[1].ID != "300" || list[1].Note != "" || list[1].Seen <= now*1000 || list[2].Note != "🎵 Song\nhello" {
		t.Errorf("%+v", list)
	}
	// When Facebook stops answering half way, the notes that are known stay.
	if err = e.keepPeople(row[1:], nil, false); err != nil {
		t.Fatal(err)
	}
	if list = friends(t, e); len(list) != 3 || list[1].Note == "" || list[0].Note != "mine" {
		t.Errorf("%+v", list)
	}
	e.keepOwnNote(nil, "")
	if list = friends(t, e); list[0].Note != "" {
		t.Error("the note was taken down")
	}
}

func TestRefusalsAreNotAnswers(t *testing.T) {
	for _, body := range []string{"", "<html>", `{"errors":[{"message":"no"}]}`, `{"data":null}`, `{"error":1357004,"errorSummary":"Sorry"}`} {
		var tray trayAnswer
		if answerOf([]byte(body), &tray) == nil {
			t.Error("took this for an answer:", body)
		}
	}
	if _, err := (&trayAnswer{}).people(); err == nil {
		t.Error("nobody is not the same as no answer")
	}
}

func TestANoteGoesToNoMorePeopleThanChosen(t *testing.T) {
	for chosen, used := range map[string]string{"": "FRIENDS", "SOMETHING": "FRIENDS", "FRIENDS": "FRIENDS", "CONTACTS": "CONTACTS", "CUSTOM": "CUSTOM", "PUBLIC": "PUBLIC"} {
		if got := newNote("hi", chosen)["privacy"]; got != used {
			t.Error(chosen, got)
		}
	}
	e := open(t)
	if e.SetNote(strings.Repeat("😀", 31), "") == nil || e.SetNote("fine", "") == nil {
		t.Error("one is too long, and for the other there is no connection")
	}
}
