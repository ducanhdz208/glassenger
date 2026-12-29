package engine

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"image"
	"image/color"
	"image/gif"
	encoder "image/jpeg"
	"io"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"

	"go.mau.fi/whatsmeow"
	waTypes "go.mau.fi/whatsmeow/types"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

func carrying(id string, blobs ...*table.LSInsertBlobAttachment) *table.LSTable {
	for _, blob := range blobs {
		blob.MessageId = id
	}
	return &table.LSTable{LSInsertMessage: []*table.LSInsertMessage{{ThreadKey: tuan, MessageId: id, SenderId: tuan, TimestampMs: 7}}, LSInsertBlobAttachment: blobs}
}

func TestWhatIsKnownOfVoicesVideosAndFiles(t *testing.T) {
	e := open(t)
	e.take(carrying("mid.v", &table.LSInsertBlobAttachment{
		AttachmentType: table.AttachmentTypeAudio, PlayableUrl: "https://x/a.mp4", PlayableUrlMimeType: "audio/mp4", PlayableDurationMs: 4200, Filesize: 900, WaveformData: `{"amplitudes":[0,0.25,0.5],"sampling_freq":9}`,
	}))
	m := messages(t, e, tuan)[0]
	if m.Kind != kindVoice || m.URL != "" || m.Duration != 4200 || m.Size != 900 || m.Mime != "audio/mp4" || m.Wave != "0gv" {
		t.Errorf("%+v", m)
	}
	if text, _ := e.Messages("300", 5); strings.Contains(text, "https://x/a.mp4") {
		t.Error("the app has no use for an address that expires")
	}
	e.take(carrying("mid.f",
		&table.LSInsertBlobAttachment{AttachmentType: table.AttachmentTypeVideo, PreviewUrl: "https://x/p.jpg", PlayableUrl: "https://x/v.mp4", PlayableUrlMimeType: "video/mp4", PreviewWidth: 40, PreviewHeight: 30, AttachmentFbid: "1"},
		&table.LSInsertBlobAttachment{AttachmentType: table.AttachmentTypeFile, Filename: "notes.pdf", PlayableUrlFallback: detourPath + "?a=1", AttachmentMimeType: "application/pdf", AttachmentFbid: "2"},
		&table.LSInsertBlobAttachment{AttachmentType: table.AttachmentTypeAnimatedImage, PreviewUrl: "https://x/still.jpg", PlayableUrl: "https://x/cat.gif", PlayableUrlMimeType: "image/gif", AttachmentFbid: "3"},
		&table.LSInsertBlobAttachment{AttachmentType: table.AttachmentTypeAnimatedImage, PreviewUrl: "https://x/film.jpg", PlayableUrl: "https://x/cat.mp4", PlayableUrlMimeType: "video/mp4", AttachmentFbid: "4"},
	))
	list := messages(t, e, tuan)
	if len(list) != 5 {
		t.Fatalf("%d: %+v", len(list), list)
	}
	video, file, moving, film := list[0], list[1], list[2], list[3]
	if video.Kind != kindVideo || video.URL != "https://x/p.jpg" || video.Width != 40 {
		t.Errorf("%+v", video)
	}
	if file.Kind != kindFile || file.Name != "notes.pdf" || file.Text != "notes.pdf" || file.Mime != "application/pdf" || file.ID != "mid.f#1" {
		t.Errorf("%+v", file)
	}
	if d, _ := e.store.detailsOf(tuan, file.ID); d.Play != detourPath+"?a=1" {
		t.Error(d)
	}
	if moving.Kind != kindGIF || moving.URL != "https://x/cat.gif" || film.Kind != kindGIF || film.URL != "https://x/film.jpg" {
		t.Errorf("a GIF is shown as it moves: %+v %+v", moving, film)
	}
	// Read again without its details, it keeps them, and unsent it loses everything.
	e.take(carrying("mid.v", &table.LSInsertBlobAttachment{AttachmentType: table.AttachmentTypeAudio}))
	if m = messages(t, e, tuan)[4]; m.Duration != 4200 || m.Wave == "" {
		t.Errorf("%+v", m)
	}
	e.take(&table.LSTable{LSDeleteMessage: []*table.LSDeleteMessage{{ThreadKey: tuan, MessageId: "mid.f"}}})
	if m = messages(t, e, tuan)[0]; m.Kind != kindUnsent || m.details != (details{}) {
		t.Errorf("%+v", m)
	}
}

func TestLoudness(t *testing.T) {
	for text, want := range map[string]string{
		`[1,2,4]`: "8gv", `{"amplitudes":[0.5,1]}`: "gv", `0.5, 1`: "gv", "": "", "nonsense": "", `{"a":1}`: "", `[0,0]`: "", `[-1,2]`: "", `[3]`: "",
	} {
		if wave := drawWave(readWave(text)); wave != want {
			t.Errorf("%s: %q instead of %q", text, wave, want)
		}
	}
	long := make([]float64, 5000)
	long[4999] = 7
	if wave := drawWave(long); len(wave) != mostSamples || !strings.HasSuffix(wave, "0v") {
		t.Error(len(wave), wave)
	}
	if perSecond(90, 10_000) != 9 || perSecond(3, 60_000) != 1 || perSecond(5, 0) != 9 {
		t.Error("wrong pace")
	}
}

// What goes into an encrypted chat has to be understood by those who read it as Orbit does.
func TestWhatIsSentEncryptedCanBeOpened(t *testing.T) {
	up := whatsmeow.UploadResponse{DirectPath: "/v/a", ObjectID: "9", MediaKey: []byte{1}, FileSHA256: []byte{2}, FileEncSHA256: []byte{3}, StreamingSidecar: []byte{4}}
	poster := whatsmeow.UploadResponse{DirectPath: "/v/p", ObjectID: "8", MediaKey: []byte{5}, FileSHA256: []byte{6}, FileEncSHA256: []byte{7}}
	send := func(m message) (*media, string) {
		content, err := secretContent(m, up, poster, 400, 300)
		if err != nil {
			t.Fatal(err)
		}
		kind, _, _ := describeEncrypted(content)
		return openMedia(content, nil), kind
	}
	video, kind := send(message{Kind: kindVideo, Width: 1280, Height: 960, details: details{Duration: 2500, Mime: "video/mp4", Size: 77}})
	if kind != kindVideo || video.Kind != mediaVideo || video.Duration != 3000 || video.Mime != "video/mp4" || video.lock() != whatsmeow.MediaVideo || video.Poster == nil || video.Poster.Path != "/v/p" || !video.pictured() || video.isPicture() {
		t.Errorf("%+v", video)
	}
	voice, kind := send(message{Kind: kindVoice, details: details{Duration: 4900, Mime: "audio/mp4", Size: 77, Wave: "0gv"}})
	if kind != kindVoice || voice.Kind != mediaAudio || voice.Duration != 4000 || voice.Wave != "0gv" || voice.lock() != whatsmeow.MediaAudio || voice.pictured() || voice.Size != 77 {
		t.Errorf("%+v", voice)
	}
	file, kind := send(message{Kind: kindFile, details: details{Mime: "application/pdf", Name: "notes.pdf", Size: 5}})
	if kind != kindFile || file.Kind != mediaFile || file.Name != "notes.pdf" || file.lock() != whatsmeow.MediaDocument || file.Size != 5 {
		t.Errorf("%+v", file)
	}
	moving, _ := send(message{Kind: kindGIF, Width: 10, Height: 10, details: details{Mime: "image/gif"}})
	if moving.Kind != mediaGIF || !moving.isPicture() || moving.lock() != whatsmeow.MediaVideo {
		t.Errorf("%+v", moving)
	}
	content, _ := secretContent(message{Kind: kindVoice, details: details{Duration: 200, Mime: "audio/mp4"}}, up, poster, 0, 0)
	if sound, _ := content.GetAudioMessage().Decode(); !content.GetAudioMessage().GetPTT() || sound.GetAncillary().GetSeconds() != 1 || sound.GetIntegral().GetTransport().GetAncillary().GetThumbnail() == nil {
		t.Error("Messenger would not show it as a voice message")
	}
	content, _ = secretContent(message{Kind: kindVideo, Width: 1280, Height: 960}, up, poster, 400, 300)
	film, _ := content.GetVideoMessage().Decode()
	if about := film.GetIntegral().GetTransport().GetAncillary(); about.FileLength != nil || about.GetThumbnail().GetThumbnailWidth() != 400 || len(film.GetAncillary().GetSidecar()) != 1 || film.GetAncillary().GetGifPlayback() {
		t.Errorf("%+v", film)
	}
}

func TestAnEncryptedVoiceMessageIsKeptWithItsKey(t *testing.T) {
	e := open(t)
	up := whatsmeow.UploadResponse{DirectPath: "/v/a", ObjectID: "9", MediaKey: []byte{1}, FileSHA256: []byte{2}, FileEncSHA256: []byte{3}}
	mia := waTypes.JID{User: "200", Server: waTypes.MessengerServer}
	for id, m := range map[string]message{"1": {Kind: kindVoice, details: details{Duration: 4000, Wave: "0v"}}, "2": {Kind: kindGIF, Width: 9, Height: 8, details: details{Mime: "image/gif"}}, "3": {Kind: kindFile, details: details{Name: "a.txt"}}} {
		content, _ := secretContent(m, up, whatsmeow.UploadResponse{}, 0, 0)
		if !e.takeSecret(encrypted(id, mai, mia, 10, content)) {
			t.Fatal("not stored")
		}
	}
	list := messages(t, e, mai)
	if m := list[0]; m.Kind != kindVoice || m.URL != "" || m.Duration != 4000 || m.Wave != "0v" {
		t.Errorf("%+v", m)
	}
	if m := list[1]; m.Kind != kindGIF || m.URL != secretURL+"2" || m.Width != 9 {
		t.Errorf("%+v", m)
	}
	if m := list[2]; m.Kind != kindFile || m.Name != "a.txt" || m.URL != "" {
		t.Errorf("%+v", m)
	}
	if _, err := e.File("200", "1"); err == nil || err.Error() != "Not connected" {
		t.Error("there is no connection in a test:", err)
	}
	if e.Kept("200", "1") != "" {
		t.Error("nothing was fetched")
	}
}

func file(t *testing.T, name string, size int64) string {
	t.Helper()
	path := filepath.Join(t.TempDir(), name)
	made, err := os.Create(path)
	if err == nil {
		_, _ = made.WriteString("x")
		err = made.Truncate(size)
	}
	if err != nil {
		t.Fatal(err)
	}
	_ = made.Close()
	return path
}

func settledDown(t *testing.T, e *Engine, chat int64) (list []Message) {
	t.Helper()
	for range 100 {
		list = messages(t, e, chat)
		busy := false
		for _, m := range list {
			busy = busy || m.State == stateSending
		}
		if !busy {
			return
		}
		time.Sleep(30 * time.Millisecond)
	}
	t.Fatalf("still on its way: %+v", list)
	return
}

func TestVoicesVideosAndFilesStandInTheChatBeforeTheyAreSent(t *testing.T) {
	e := open(t)
	for chat, kind := range map[int64]table.ThreadType{tuan: table.ONE_TO_ONE, mai: table.ENCRYPTED_OVER_WA_ONE_TO_ONE} {
		_ = e.store.putMessage(message{Chat: chat, ID: "first", Sender: chat, TS: 5, Kind: kindText, Text: "hi"}, kind)
	}
	var small bytes.Buffer
	_ = encoder.Encode(&small, image.NewRGBA(image.Rect(0, 0, 40, 30)), nil)
	poster := filepath.Join(t.TempDir(), "p.jpg")
	_ = os.WriteFile(poster, small.Bytes(), 0o600)
	list := func(pieces ...piece) string { return toJSON(pieces) }
	for _, chat := range []string{"300", "200"} {
		pause := func(err error) error { // nobody sends two things within one thousandth of a second
			time.Sleep(5 * time.Millisecond)
			return err
		}
		err := errors.Join(
			pause(e.SendMedia(chat, list(piece{Kind: kindVoice, File: file(t, "a.m4a", 50), Duration: 3000, Wave: "0gv"}), "", "first", "")),
			pause(e.SendMedia(chat, list(piece{Kind: kindVideo, File: file(t, "a.mp4", 60), Poster: poster, Width: 640, Height: 480, Duration: 9000}), "look at this", "", "")),
			e.SendMedia(chat, list(piece{Kind: kindFile, File: file(t, "b", 70), Name: "../my \"own\"\nlist.pdf", Mime: "application/pdf"}, piece{Kind: kindFile, File: file(t, "c", 80), Name: "c.txt"}), "both", "", ""),
		)
		if err != nil {
			t.Fatal(err)
		}
		all := settledDown(t, e, number(chat))[1:]
		text := func(m Message) string { return m.Kind + "/" + m.Text }
		var said []string
		for _, m := range all {
			said = append(said, text(m))
		}
		want := "Voice message/, Video/look at this, File/my 'own'list.pdf, File/c.txt, Text/both"
		if chat == "200" { // Messenger on the web would leave out words below an encrypted video
			want = "Voice message/, Video/, Text/look at this, File/my 'own'list.pdf, File/c.txt, Text/both"
		}
		if got := strings.Join(said, ", "); got != want {
			t.Errorf("%s: %s", chat, got)
		}
		voice, video := all[0], all[1]
		if voice.ReplyID != "first" || voice.Duration != 3000 || voice.Wave != "0gv" || voice.Mime != "audio/mp4" || voice.Size != 50 || voice.State != stateFailed {
			t.Errorf("%+v", voice)
		}
		if kept, _ := os.Stat(e.Kept(chat, voice.ID)); kept == nil || kept.Size() != 50 {
			t.Error("a voice message of one's own can be heard at once")
		}
		if video.URL != secretURL+video.ID || video.Width != 640 {
			t.Errorf("%+v", video)
		}
		if picture, err := e.Media(chat, video.ID); err != nil {
			t.Error(err)
		} else if data, _ := os.ReadFile(picture); !bytes.Equal(data, small.Bytes()) {
			t.Error("another picture")
		}
		if e.Again(chat, video.ID) != nil {
			t.Error("it can be sent again")
		}
		settledDown(t, e, number(chat))
	}
}

func TestWhatFacebookWouldNotTakeIsNotSent(t *testing.T) {
	e := open(t)
	_ = e.store.putMessage(message{Chat: tuan, ID: "first", Sender: tuan, TS: 5, Kind: kindText, Text: "hi"}, table.ONE_TO_ONE)
	_ = e.store.putMessage(message{Chat: mai, ID: "first", Sender: mai, TS: 5, Kind: kindText, Text: "hi"}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE)
	if e.MostBytes("300") != 25_000_000 || e.MostBytes("200") != 100_000_000 {
		t.Error("other limits than mautrix-meta")
	}
	try := func(chat string, one piece) string {
		if err := e.SendMedia(chat, toJSON([]piece{one}), "words", "", ""); err != nil {
			return err.Error()
		}
		return ""
	}
	if said := try("300", piece{Kind: kindFile, File: file(t, "a", mostOpen+1)}); !strings.Contains(said, "25 MB") {
		t.Error(said)
	}
	if said := try("200", piece{Kind: kindVideo, File: file(t, "a", mostSecret+1)}); !strings.Contains(said, "100 MB") {
		t.Error(said)
	}
	for _, wrong := range []piece{{Kind: kindFile, File: "/nowhere"}, {Kind: kindFile, File: file(t, "a", 0)}, {Kind: kindPhoto, File: file(t, "a", 9)}, {Kind: "Something", File: file(t, "a", 9)}, {Kind: kindFile, File: t.TempDir()}} {
		if try("300", wrong) == "" {
			t.Errorf("took %+v", wrong)
		}
	}
	if len(messages(t, e, tuan)) != 1 || len(messages(t, e, mai)) != 1 {
		t.Error("words without what belongs to them")
	}
}

func TestAGIFGoesOutAsOne(t *testing.T) {
	e := open(t)
	_ = e.store.putMessage(message{Chat: tuan, ID: "first", Sender: tuan, TS: 5, Kind: kindText, Text: "hi"}, table.ONE_TO_ONE)
	path := filepath.Join(t.TempDir(), "cat")
	made, _ := os.Create(path)
	one := image.NewPaletted(image.Rect(0, 0, 20, 10), color.Palette{color.Black, color.White})
	_ = gif.EncodeAll(made, &gif.GIF{Image: []*image.Paletted{one, one}, Delay: []int{5, 5}})
	_ = made.Close()
	if err := e.SendMedia("300", toJSON([]piece{{Kind: kindGIF, File: path}}), "", "", ""); err != nil {
		t.Fatal(err)
	}
	m := settledDown(t, e, tuan)[1]
	if m.Kind != kindGIF || m.Mime != "image/gif" || m.Width != 20 || m.URL != secretURL+m.ID {
		t.Errorf("%+v", m)
	}
	if _, name := e.sentFile(message{Kind: kindGIF, Chat: tuan, ID: m.ID}); name != "image.gif" {
		t.Error(name)
	}
	if e.Forward("300", m.ID, "200") != nil {
		t.Error("what is on the phone can be forwarded")
	}
	if f := messages(t, e, mai); len(f) != 1 || f[0].Kind != kindGIF || f[0].Mime != "image/gif" {
		t.Errorf("%+v", f)
	}
	settledDown(t, e, mai)
}

func TestTheEchoKeepsWhatWasKnown(t *testing.T) {
	e := open(t)
	_ = e.store.putMessage(message{Chat: tuan, ID: "local:5", OTID: "5", Sender: me, TS: 5, Kind: kindVoice, State: stateSending, details: details{Duration: 3000, Wave: "0gv", Mime: "audio/mp4"}}, table.ONE_TO_ONE)
	_, _ = e.keepCopy(file(t, "a", 9), e.wholeFile("300", "local:5"))
	news := carrying("mid.5", &table.LSInsertBlobAttachment{AttachmentType: table.AttachmentTypeAudio, PlayableUrl: "https://x/a", PlayableDurationMs: 3010})
	news.LSInsertMessage[0].OfflineThreadingId, news.LSInsertMessage[0].SenderId = "5", me
	e.take(news)
	e.settled(message{Chat: tuan, ID: "local:5", Kind: kindVoice}, "mid.5")
	if list := messages(t, e, tuan); len(list) != 1 || list[0].ID != "mid.5" || list[0].Wave != "0gv" || list[0].Duration != 3010 || list[0].Mime != "audio/mp4" {
		t.Errorf("%+v", list)
	}
	if e.Kept("300", "mid.5") == "" {
		t.Error("the file has lost its message")
	}
}

func TestAnAddressSaysHowLongItLasts(t *testing.T) {
	now := time.Unix(0x67000000, 0)
	for address, old := range map[string]bool{
		"https://x.fbcdn.net/a.jpg?oe=66FFFFFF&x=1": true, "https://x.fbcdn.net/a.jpg?x=1&oe=67000001": false, "https://x/a.jpg": false, "": false, "file:///a?oe=1": false, "https://x/a?oe=zz": false,
	} {
		if expired(address, now) != old {
			t.Error(address)
		}
	}
	e := open(t)
	_ = e.store.putMessage(message{Chat: tuan, ID: "mid.1", Sender: tuan, TS: 5, Kind: kindPhoto, URL: "https://x/a.jpg?oe=1"}, table.ONE_TO_ONE)
	if m := messages(t, e, tuan)[0]; m.URL != secretURL+"mid.1" {
		t.Error("the engine has to ask for a new address:", m.URL)
	}
}

func TestADownloadGoesToTheStorage(t *testing.T) {
	body := strings.Repeat("0123456789", 300_000)
	var asked []string
	server := httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		asked = append(asked, r.URL.Path+" "+r.Header.Get("Range"))
		switch r.URL.Path {
		case "/whole":
			w.Header().Set("Content-Length", fmt.Sprint(len(body)))
			_, _ = io.WriteString(w, body)
		case "/short":
			w.Header().Set("Content-Length", "10")
			_, _ = io.WriteString(w, "123")
		case "/pieces":
			http.ServeContent(w, r, "", time.Time{}, strings.NewReader(body))
		default:
			w.WriteHeader(http.StatusForbidden)
		}
	}))
	defer server.Close()
	old := loader.Transport
	loader.Transport = server.Client().Transport
	defer func() { loader.Transport = old }()
	load := func(get func(ctx context.Context, address, mime string, to *counted) error, path string) (string, []int, error) {
		to, _ := os.Create(filepath.Join(t.TempDir(), "x"))
		defer to.Close()
		var shares []int
		err := get(context.Background(), server.URL+path, "video/mp4", &counted{File: to, tell: func(share int) { shares = append(shares, share) }})
		data, _ := os.ReadFile(to.Name())
		return string(data), shares, err
	}
	if data, shares, err := load(stream, "/whole"); err != nil || data != body || len(shares) < 5 || shares[len(shares)-1] != 99 {
		t.Error(len(data), shares, err)
	}
	if data, shares, err := load(inPieces, "/pieces"); err != nil || data != body || len(shares) == 0 || len(asked) != 4 {
		t.Error(len(data), shares, err, asked)
	}
	if _, _, err := load(stream, "/short"); err == nil {
		t.Error("took half a file for a whole one")
	}
	var refused statusError
	if _, _, err := load(stream, "/gone"); !errors.As(err, &refused) || refused != 403 {
		t.Error(err)
	}
	if stream(context.Background(), "http://x/a", "", nil) == nil || stream(context.Background(), "file:///etc/hosts", "", nil) == nil {
		t.Error("only from the net, and only sealed")
	}
}

func TestSendingTellsHowFarItIs(t *testing.T) {
	path := file(t, "a", 100)
	source, _ := os.OpenFile(path, os.O_RDWR, 0)
	defer source.Close()
	var shares []int
	c := &counted{File: source, total: 100, reading: 2, tell: func(share int) { shares = append(shares, share) }}
	_, _ = c.Seek(0, io.SeekStart)
	_, _ = io.Copy(io.Discard, c) // it is only looked through
	if len(shares) != 0 {
		t.Error(shares)
	}
	_, _ = c.Seek(0, io.SeekStart)
	_, _ = io.Copy(io.Discard, struct{ io.Reader }{c})
	if len(shares) != 1 || shares[0] != 99 {
		t.Error(shares)
	}
}

func TestWhatWaitsToBeSentIsNotTidiedAway(t *testing.T) {
	e := open(t)
	long := time.Now().Add(-30 * 24 * time.Hour)
	for id, state := range map[string]int{"sent": stateSent, "failed": stateFailed} {
		_ = e.store.putMessage(message{Chat: tuan, ID: id, Sender: me, TS: 5, Kind: kindVideo, State: state}, table.ONE_TO_ONE)
		_, _ = e.keepCopy(file(t, "a", 9), e.wholeFile("300", id))
		_ = os.Chtimes(e.wholeFile("300", id), long, long)
	}
	e.tidyPictures()
	if _, err := os.Stat(e.wholeFile("300", "failed")); err != nil {
		t.Error("nobody else has this")
	}
	if _, err := os.Stat(e.wholeFile("300", "sent")); err == nil {
		t.Error("this can be fetched again")
	}
}

func TestStoppingASending(t *testing.T) {
	e := open(t)
	ctx, done := e.working("300", "x", time.Minute)
	e.Cancel("300", "y")
	if ctx.Err() != nil {
		t.Error("stopped another one")
	}
	e.Cancel("300", "x")
	if ctx.Err() == nil {
		t.Error("goes on")
	}
	done()
	e.Cancel("300", "x")
	heard := strings.Join(e.listener.(*quiet).heard, ",")
	if !strings.Contains(heard, "progress300/x -1") || !strings.Contains(heard, "progress300/x 100") {
		t.Error(heard)
	}
}

func TestOldVoicesAreLookedForInTheHistory(t *testing.T) {
	e := open(t)
	_ = e.store.putMessage(message{Chat: mai, ID: "1", Sender: mai, TS: 5, Kind: kindVoice}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE)
	_, _ = e.store.db.Exec(`UPDATE orbit_chats SET archive_to = 5, archive_end = 1; DELETE FROM orbit_notes WHERE name = 'voices again'`)
	again := func() (end int) {
		if _, err := e.store.db.Exec(askAgain); err != nil {
			t.Fatal(err)
		}
		_ = e.store.db.QueryRow(`SELECT archive_end FROM orbit_chats WHERE id = 200`).Scan(&end)
		return
	}
	if again() != 0 {
		t.Error("they stay without their keys")
	}
	_, _ = e.store.db.Exec(`UPDATE orbit_chats SET archive_end = 1`)
	if again() != 1 {
		t.Error("once is enough")
	}
	var probe map[string]any
	if json.Unmarshal([]byte(e.State()), &probe) != nil || !strings.Contains(e.Log(), "Voice message: 1 (can be fetched 0") {
		t.Error(e.Log())
	}
}
