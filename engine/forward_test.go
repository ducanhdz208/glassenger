package engine

import (
	"encoding/json"
	"fmt"
	"testing"
	"time"

	"go.mau.fi/whatsmeow"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func TestForwardingPassesOnWhatFacebookHas(t *testing.T) {
	e := open(t)
	e.take(people())
	sendWithin = 50 * time.Millisecond
	t.Cleanup(func() { sendWithin = time.Minute })
	for id, m := range map[string]message{
		"mid.$text":  {Kind: kindText, Text: "hello"},
		"mid.$place": {Kind: kindPlace, Text: "A cafe\nHue", Link: mapOf(16.4, 107.5)},
		"mid.$photo": {Kind: kindPhoto, URL: "https://p/1", Width: 40, Height: 30, details: details{Mime: "image/jpeg"}},
		"mid.$two":   {Kind: kindPhoto, URL: "https://p/2"},
		"mid.$two#1": {Kind: kindPhoto, URL: "https://p/3"},
		"mid.$story": {Kind: kindText, Text: "nice", aside: aside{about: aboutStory}},
	} {
		m.Chat, m.ID, m.Sender, m.TS = tuan, id, tuan, 5
		if err := e.store.putMessage(m, table.ONE_TO_ONE); err != nil {
			t.Fatal(err)
		}
	}
	_ = e.store.putMessage(message{Chat: mai, ID: "first", Sender: mai, TS: 1, Kind: kindText, Text: "hi"}, table.ONE_TO_ONE)
	passed := func(id string) (kind, text, source string, forwarded bool) {
		if err := e.Forward(fmt.Sprint(tuan), id, fmt.Sprint(mai)); err != nil {
			t.Fatal(id, err)
		}
		if err := e.store.db.QueryRow(`SELECT kind, text, source, forwarded > 0 FROM glassenger_messages WHERE chat = ? AND sender = ? ORDER BY ts DESC LIMIT 1`, mai, me).Scan(&kind, &text, &source, &forwarded); err != nil {
			t.Fatal(err)
		}
		return
	}
	for id, kind := range map[string]string{"mid.$text": kindText, "mid.$place": kindPlace, "mid.$photo": kindPhoto} {
		if got, _, source, forwarded := passed(id); got != kind || source != id || !forwarded {
			t.Errorf("%s: %s %q %v", id, got, source, forwarded)
		}
	}
	if _, text, source, _ := passed("mid.$story"); text != "nice" || source != "" {
		t.Error("an answer to a story goes as its words", text, source)
	}
	if e.knownToFacebook(fmt.Sprint(tuan), "mid.$two", fmt.Sprint(mai)) {
		t.Error("of several pictures only the chosen one goes")
	}
	settledDown(t, e, mai) // or what is still on its way would meet the next test
}

func TestAPlaceStaysOneInAnEncryptedChat(t *testing.T) {
	latitude, longitude, ok := coordinates(mapOf(16.463713, 107.590866))
	if !ok || latitude != 16.463713 || longitude != 107.590866 {
		t.Fatal(latitude, longitude, ok)
	}
	for _, wrong := range []string{"", "https://x", "https://x/?query=a,b", "https://x/?lat=91&long=0", "https://x/?lat=NaN&long=1"} {
		if _, _, ok = coordinates(wrong); ok {
			t.Error(wrong)
		}
	}
	card := placeCard("A cafe\nHue", latitude, longitude).GetPayload().GetContent()
	s, _ := describeArmadillo(card)
	if s.kind != kindPlace || s.text != "A cafe\nHue" || s.link != mapOf(latitude, longitude) {
		t.Errorf("%+v", s)
	}
	if carries(message{Kind: kindPlace}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE) {
		t.Error("there is nothing to upload")
	}
}

func TestTheFilmOfAGIF(t *testing.T) {
	var answer gifAnswer
	if err := json.Unmarshal([]byte(`{"comet_external_media":{"result_group":{"results":[
		{"result_id":"7","media":[{"format":"GIF","size_bytes":90,"url":"https://m.example/a.gif"},{"format":"MP4","size_bytes":5,"url":"https://m.example/a.mp4"}]},
		{"result_id":"8","media":[{"format":"GIF","size_bytes":90,"url":"https://m.example/b.gif"}]}]}}}`), &answer); err != nil {
		t.Fatal(err)
	}
	if films := answer.films(); len(films) != 1 || films["https://m.example/a.gif"] != "https://m.example/a.mp4" {
		t.Error(films)
	}
	one := piece{Kind: kindGIF, File: file(t, "a.mp4", 40), Mime: "video/mp4", Width: 4, Height: 3}
	if err := one.check(mostSecret); err != nil || one.isPicture() || one.Mime != "video/mp4" {
		t.Fatal(err, one)
	}
	content, err := secretContent(message{Kind: kindGIF, Width: 4, Height: 3, details: details{Mime: "video/mp4", Size: 40}}, whatsmeow.UploadResponse{DirectPath: "/v/a", MediaKey: []byte{1}, StreamingSidecar: []byte{2}}, whatsmeow.UploadResponse{}, 0, 0)
	if err != nil {
		t.Fatal(err)
	}
	sent, err := content.GetVideoMessage().Decode()
	if err != nil || !sent.GetAncillary().GetGifPlayback() || len(sent.GetAncillary().GetSidecar()) == 0 || sent.GetIntegral().GetTransport().GetAncillary().FileLength != nil {
		t.Error(err, sent)
	}
	if found := openMedia(content, nil); found == nil || found.Kind != mediaGIF || found.isPicture() || found.lock() != whatsmeow.MediaVideo {
		t.Errorf("%+v", found)
	}
}
