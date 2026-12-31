package engine

import (
	"encoding/json"
	"errors"
	"fmt"
	"image"
	"image/png"
	"os"
	"path/filepath"
	"strings"
	"testing"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

const holiday = 900 // the group of fill

func pollNews() *table.LSTable {
	return &table.LSTable{
		LSInsertMessage:    []*table.LSInsertMessage{{ThreadKey: holiday, MessageId: "mid.p", SenderId: mai, TimestampMs: 6000, Text: "Mai created a poll", IsAdminMessage: true}},
		LSAddPollForThread: []*table.LSAddPollForThread{{PollID: 70, ThreadKey: holiday, LastUpdateMessageID: "mid.p", LastUpdateMessageEventType: table.PollEventCreate}},
		LSInsertXmaAttachment: []*table.LSInsertXmaAttachment{{
			ThreadKey: holiday, MessageId: "mid.p", AttachmentFbid: "70", ListItemsDescriptionText: "Where to?", ListItemId1: 1, ListItemTitleText1: "Hue", ListItemId2: 2, ListItemTitleText2: "Da Lat",
		}},
		LSInsertAttachmentCta:       []*table.LSInsertAttachmentCta{{AttachmentFbid: "70", Type_: "xma_poll_creation"}},
		LSHandlePlaceholderPollData: []*table.LSHandlePlaceholderPollData{{PollID: 70}},
		LSAddPollOption: []*table.LSAddPollOption{
			{PollID: 70, OptionID: 3, OptionText: "Sa Pa", SortKeyCreationTimestamp: 30}, {PollID: 70, OptionID: 1, OptionText: "Hue", SortKeyCreationTimestamp: 10}, {PollID: 70, OptionID: 2, OptionText: "Da Lat", SortKeyCreationTimestamp: 20},
		},
		LSAddPollVote: []*table.LSAddPollVote{{PollID: 70, OptionID: 1, ContactID: mai, TimestampMS: 6001}},
	}
}

// counts puts the votes of a poll into one line: "Hue 1, Da Lat 2*", with a star where one's own is.
func counts(m Message) (line string) {
	if m.Ballot == nil {
		return "none"
	}
	for _, o := range m.Ballot.Options {
		line += fmt.Sprintf("%s %d", o.Text, o.Count)
		if o.Mine {
			line += "*"
		}
		line += ", "
	}
	return strings.TrimSuffix(line, ", ")
}

func TestAPollIsAskedAndAnswered(t *testing.T) {
	e := open(t)
	fill(e)
	e.take(pollNews())
	poll := func() Message { return messages(t, e, holiday)[0] }
	if m := poll(); m.Kind != kindPoll || m.Text != "Where to?" || m.Poll != "70" || counts(m) != "Hue 1, Da Lat 0, Sa Pa 0" || m.Ballot.Options[0].Who[0] != "Mai" || m.Ballot.Sealed {
		t.Fatalf("%+v %s", m, counts(m))
	}
	asked, _ := answering(e)
	if err := e.Vote("900", "70", "3,1"); err != nil {
		t.Fatal(err)
	}
	if got := fmt.Sprint(*asked); got != `[164 poll_update {"thread_key":900,"poll_id":70,"added_options":[],"selected_options":[1,3],"sync_group":1}]` {
		t.Error(got)
	}
	if got := counts(poll()); got != "Hue 2*, Da Lat 0, Sa Pa 1*" {
		t.Error(got)
	}
	*asked = nil
	if err := e.AddOption("900", "70", " Hoi An "); err != nil {
		t.Fatal(err)
	}
	if got := fmt.Sprint(*asked); !strings.Contains(got, `"added_options":["Hoi An"],"selected_options":[1,3]`) {
		t.Error("a new answer must not take the votes away", got)
	}
	// What others do comes in piece by piece.
	e.take(&table.LSTable{
		LSAddPollOptionV2:  []*table.LSAddPollOptionV2{{PollID: 70, OptionID: 4, OptionText: "Hoi An", SortKeyCreationTimestamp: 40, ThreadKey: holiday}},
		LSAddPollVoteV2:    []*table.LSAddPollVote{{PollID: 70, OptionID: 2, ContactID: tuan, ThreadKey: holiday}},
		LSRemovePollVoteV2: []*table.LSAddPollVote{{PollID: 70, OptionID: 1, ContactID: mai, ThreadKey: holiday}},
	})
	if got := counts(poll()); got != "Hue 1*, Da Lat 1, Sa Pa 1*, Hoi An 0" {
		t.Error(got)
	}
	// All of it at once says who has voted, and who has not any more.
	e.take(pollNews())
	if got := counts(poll()); got != "Hue 1, Da Lat 0, Sa Pa 0, Hoi An 0" {
		t.Error(got)
	}
	e.pretend = func([]socket.Task) (*table.LSTable, error) { return nil, errors.New("no") }
	if err := e.Vote("900", "70", "2"); err == nil || counts(poll()) != "Hue 1, Da Lat 0, Sa Pa 0, Hoi An 0" {
		t.Error("a vote that Messenger did not take must not stay", err, counts(poll()))
	}
}

func TestNewPolls(t *testing.T) {
	e := open(t)
	fill(e)
	asked, _ := answering(e)
	for _, bad := range []struct{ chat, question, options string }{
		{"200", "Where?", `["a","b"]`}, {"300", "Where?", `["a","b"]`}, {"900", " ", `["a","b"]`}, {"900", "Where?", `["a"," "]`},
		{"900", "Where?", `["a","a "]`}, {"900", strings.Repeat("x", 141), `["a","b"]`}, {"900", "Where?", `["` + strings.Repeat("x", 141) + `","b"]`},
	} {
		if err := e.NewPoll(bad.chat, bad.question, bad.options); err == nil || len(*asked) > 0 {
			t.Errorf("%+v was sent", bad)
		}
	}
	if err := e.NewPoll("900", " Where? ", `["Hue"," Da Lat ",""]`); err != nil {
		t.Fatal(err)
	}
	if got := fmt.Sprint(*asked); got != `[163 poll_creation {"question_text":"Where?","thread_key":900,"options":["Hue","Da Lat"],"sync_group":1}]` {
		t.Error(got)
	}
}

func TestAPollInAnEncryptedChatIsOnlyShown(t *testing.T) {
	e := open(t)
	fill(e)
	option := func(name string) *waConsumerApplication.ConsumerApplication_Option {
		return &waConsumerApplication.ConsumerApplication_Option{OptionName: proto.String(name)}
	}
	e.takeSecret(encrypted("1", tuan, withTuan, 5, &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_PollCreationMessage{
		PollCreationMessage: &waConsumerApplication.ConsumerApplication_PollCreationMessage{Name: proto.String("When?"), Options: []*waConsumerApplication.ConsumerApplication_Option{option("Monday"), option("Friday")}},
	}}))
	m := messages(t, e, tuan)[0]
	if m.Kind != kindPoll || m.Text != "When?" || counts(m) != "Monday 0, Friday 0" || !m.Ballot.Sealed {
		t.Fatalf("%+v", m)
	}
	if err := e.Vote(fmt.Sprint(tuan), m.Poll, "1"); err != errSealed {
		t.Error(err)
	}
}

func TestPinnedMessages(t *testing.T) {
	const away = "This message is not on this phone " // for the pinned one that was never loaded
	e := open(t)
	fill(e)
	pinned := func(chat int64) (line string) {
		text, err := e.Pinned(fmt.Sprint(chat))
		var list []Message
		if err != nil || json.Unmarshal([]byte(text), &list) != nil {
			t.Fatal(text, err)
		}
		for _, m := range list {
			line += m.Text + " "
		}
		return
	}
	e.take(&table.LSTable{
		LSInsertMessage: []*table.LSInsertMessage{
			{ThreadKey: holiday, MessageId: "mid.1", SenderId: mai, TimestampMs: 6000, Text: "tickets"}, {ThreadKey: holiday, MessageId: "mid.2", SenderId: mai, TimestampMs: 7000, Text: "hotel"},
		},
		LSSetPinnedMessage: []*table.LSSetPinnedMessage{{ThreadKey: holiday, MessageId: "mid.2", PinnedTimestampMs: 10}, {ThreadKey: holiday, MessageId: "mid.1", PinnedTimestampMs: 20}, {ThreadKey: holiday, MessageId: "mid.gone", PinnedTimestampMs: 30}},
	})
	if got := pinned(holiday); got != away+"tickets hotel " {
		t.Error(got)
	}
	asked, _ := answering(e)
	if err := e.PinMessage("900", "mid.1", false); err != nil || pinned(holiday) != away+"hotel " {
		t.Error(err, pinned(holiday))
	}
	if err := e.PinMessage("900", "mid.1", true); err != nil || pinned(holiday) != "tickets "+away+"hotel " {
		t.Error(err, pinned(holiday))
	}
	if got := fmt.Sprint(*asked); !strings.HasPrefix(got, `[431 unpin_msg_v2_900 {"thread_key":900,"message_id":"mid.1","timestamp_ms":`) || !strings.Contains(got, ` 430 pin_msg_v2_900 {`) {
		t.Error(got)
	}
	*asked = nil
	e.takeSecret(encrypted("55", tuan, withTuan, 5, words("our address")))
	if err := e.PinMessage(fmt.Sprint(tuan), "55", true); err != nil || pinned(tuan) != "our address " {
		t.Error(err, pinned(tuan))
	}
	if got := fmt.Sprint(*asked); !strings.HasPrefix(got, `[1010 e2ee_pin_msg_`) || !strings.Contains(got, `{"armadillo_thread_key":777,"offline_threading_id":55,`) || !strings.Contains(got, `"sync_group":95}`) {
		t.Error(got)
	}
	e.pretend = func([]socket.Task) (*table.LSTable, error) { return nil, errors.New("no") }
	if err := e.PinMessage("900", "mid.2", false); err == nil || pinned(holiday) != "tickets "+away+"hotel " {
		t.Error("a refusal has to be taken back", err, pinned(holiday))
	}
	e.take(&table.LSTable{LSClearPinnedMessages: []*table.LSClearPinnedMessages{{ThreadKey: holiday}}})
	if got := pinned(holiday); got != "" {
		t.Error(got)
	}
}

func TestFetchMissingPinnedMessage(t *testing.T) {
	e := open(t)
	fill(e)
	e.take(&table.LSTable{
		LSSetPinnedMessage: []*table.LSSetPinnedMessage{{ThreadKey: holiday, MessageId: "mid.old", PinnedTimestampMs: 5000}},
	})
	e.pretend = func(tasks []socket.Task) (*table.LSTable, error) {
		return &table.LSTable{
			LSInsertNewMessageRange: []*table.LSInsertNewMessageRange{{ThreadKey: holiday, MinTimestampMs: 4000, MaxTimestampMs: 5000, MinMessageId: "mid.old", HasMoreBefore: false}},
			LSInsertMessage:         []*table.LSInsertMessage{{ThreadKey: holiday, MessageId: "mid.old", SenderId: mai, TimestampMs: 4500, Text: "wifi password: 123"}},
		}, nil
	}
	e.fetchMissingPins(holiday)
	text, err := e.Pinned(fmt.Sprint(holiday))
	if err != nil {
		t.Fatal(err)
	}
	var list []Message
	if err = json.Unmarshal([]byte(text), &list); err != nil {
		t.Fatal(err, text)
	}
	if len(list) != 1 || list[0].Text != "wifi password: 123" || list[0].Sender != "Mai" || list[0].TS != 4500 {
		t.Fatalf("unexpected resolved pin: %+v", list)
	}
	var stored int
	if err = e.store.db.QueryRow(`SELECT count(*) FROM glassenger_messages WHERE chat = ? AND id = 'mid.old'`, holiday).Scan(&stored); err != nil || stored != 0 {
		t.Fatalf("expected mid.old not inserted into glassenger_messages, got %d (%v)", stored, err)
	}
}

func TestReadingGIFs(t *testing.T) {
	group := `{"results":[
		{"result_id":"7","source":{"title":"Hello","mime_type":"image/gif","width":480,"height":"270","size_bytes":900000,"url":"https://media.example/large.gif"},
		 "media":[{"format":"GIF","width":200,"height":112,"size_bytes":90000,"url":"https://media.example/small.gif"},{"format":"MP4","size_bytes":5,"url":"https://media.example/film.mp4"}]},
		{"app_fbid":8,"media":[{"format":"GIF","size_bytes":99000000,"url":"https://media.example/huge.gif"}]},
		{"app_fbid":9,"media":[{"format":"GIF","width":10,"height":10,"size_bytes":10,"url":"http://media.example/open.gif"}]},
		{"result_id":"7","media":[{"format":"GIF","size_bytes":1,"url":"https://media.example/again.gif"}]}]}`
	for _, groups := range []string{group, "[" + group + "]"} {
		var answer gifAnswer
		if err := json.Unmarshal([]byte(`{"comet_external_media":{"result_group":`+groups+`}}`), &answer); err != nil {
			t.Fatal(err)
		}
		if got := toJSON(answer.list()); got != `[{"id":"7","title":"Hello","url":"https://media.example/large.gif","small":"https://media.example/small.gif","width":480,"height":270}]` {
			t.Error(got)
		}
	}
	var nothing gifAnswer
	if got := toJSON(nothing.list()); got != "[]" {
		t.Error(got)
	}
}

func TestReadingStickers(t *testing.T) {
	answer := `{"picker":{"results":{"edges":[{"node":{"id":"12","label":"Cat","image":{"uri":"https://scontent.fbcdn.net/a.png","width":256,"height":256},"animated_image":{"uri":"https://scontent.fbcdn.net/a.webp","width":256,"height":250}}},
		{"node":{"id":"5","label":"Dog","image":{"uri":"https://scontent.fbcdn.net/b.png","width":256,"height":256}}},{"node":{"id":"12","image":{"uri":"https://scontent.fbcdn.net/a.png"}}},{"node":{"id":"6","image":{"uri":"https://elsewhere.example/c.png"}}}]}}}`
	if got := toJSON(readStickers(json.RawMessage(answer))); got != `[{"id":"12","title":"Cat","url":"https://scontent.fbcdn.net/a.webp","width":256,"height":250},{"id":"5","title":"Dog","url":"https://scontent.fbcdn.net/b.png","width":256,"height":256}]` {
		t.Error(got)
	}
}

func TestAStickerStandsInTheChatBeforeItIsSent(t *testing.T) {
	e := open(t)
	fill(e)
	if err := os.MkdirAll(e.pictures, 0o700); err != nil {
		t.Fatal(err)
	}
	picture := filepath.Join(t.TempDir(), "sticker.png")
	made, _ := os.Create(picture)
	if err := errors.Join(png.Encode(made, image.NewGray(image.Rect(0, 0, 8, 8))), made.Close()); err != nil {
		t.Fatal(err)
	}
	for _, chat := range []int64{mai, tuan} {
		if err := e.send(fmt.Sprint(chat), []piece{{Kind: kindSticker, File: picture, Name: "12"}}, "", "", ""); err != nil {
			t.Fatal(err)
		}
		list := settledDown(t, e, chat)
		last := list[len(list)-1]
		if last.Kind != kindSticker || last.Name != "12" || !strings.HasPrefix(last.URL, secretURL) || last.State != stateFailed {
			t.Errorf("%+v", last)
		}
		if file, err := e.Media(fmt.Sprint(chat), last.ID); err != nil || !lies(file) {
			t.Error("its picture is missing", err)
		}
	}
	if stickerNumber(message{Kind: kindSticker, details: details{Name: "12"}}) != 12 || stickerNumber(message{Kind: kindFile, details: details{Name: "12"}}) != 0 {
		t.Error("the number of a sticker")
	}
}

// Moving stickers are WebP. Without their size Messenger said "message unavailable" on the other side.
func TestAMovingStickerGoesOutWithItsSize(t *testing.T) {
	webp := func(kind, rest string) []byte {
		return []byte("RIFF\x40\x00\x00\x00WEBP" + kind + "\x0a\x00\x00\x00" + rest + strings.Repeat("\x00", 32))
	}
	moving := webp("VP8X", "\x12\x00\x00\x00\xdf\x01\x00\xd3\x01\x00")
	for what, one := range map[string][]byte{
		"moving": moving, "lossless": webp("VP8L", "\x2f\xdf\xc1\x74\x00"), "plain": webp("VP8 ", "\x00\x00\x00\x9d\x01\x2a\xe0\x01\xd4\x01"),
	} {
		if width, height := webpSize(one); width != 480 || height != 468 {
			t.Errorf("%s: %d x %d", what, width, height)
		}
	}
	for _, bad := range [][]byte{nil, moving[:29], []byte(strings.Repeat("x", 64)), webp("VP8 ", "")} {
		if width, height := webpSize(bad); width != 0 || height != 0 {
			t.Errorf("%q has no size", bad)
		}
	}
	path := filepath.Join(t.TempDir(), "sticker")
	for _, c := range []struct {
		data                       []byte
		width, height, most, least int64
	}{{moving, 480, 468, 400, 390}, {webp("VP8 ", ""), 512, 512, 400, 400}} {
		if err := os.WriteFile(path, c.data, 0o600); err != nil {
			t.Fatal(err)
		}
		one := piece{Kind: kindSticker, File: path, Name: "12"}
		if err := one.check(mostSecret); err != nil {
			t.Fatal(err)
		}
		content, err := secretContent(message{Kind: one.Kind, Width: one.Width, Height: one.Height, details: details{Mime: one.Mime}}, whatsmeow.UploadResponse{}, whatsmeow.UploadResponse{}, 0, 0)
		if err != nil {
			t.Fatal(err)
		}
		sent, _ := content.GetStickerMessage().Decode()
		about, small := sent.GetAncillary(), sent.GetIntegral().GetTransport().GetAncillary()
		if small.GetMimetype() != "image/webp" || int64(about.GetWidth()) != c.width || int64(about.GetHeight()) != c.height ||
			int64(small.GetThumbnail().GetThumbnailWidth()) != c.most || int64(small.GetThumbnail().GetThumbnailHeight()) != c.least {
			t.Errorf("%+v", sent)
		}
	}
}

func TestWhatWasSharedAndWhoIsBlocked(t *testing.T) {
	e := open(t)
	fill(e)
	e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{
		{ThreadKey: mai, MessageId: "mid.1", SenderId: mai, TimestampMs: 6000, Text: "see https://example.com"}, {ThreadKey: mai, MessageId: "mid.2", SenderId: mai, TimestampMs: 7000, Text: "no link"},
		{ThreadKey: mai, MessageId: "mid.3", SenderId: mai, TimestampMs: 8000, Text: "http://example.com/2"},
	}})
	shared := func(what string) (line string) {
		text, err := e.Shared(fmt.Sprint(mai), what, 20)
		var list []Message
		if err != nil || json.Unmarshal([]byte(text), &list) != nil {
			t.Fatal(text, err)
		}
		for _, m := range list {
			line += m.ID + " "
		}
		return
	}
	if shared("links") != "mid.3 mid.1 " || shared("media") != "" || shared("files") != "" || shared("anything") != "" {
		t.Error(shared("links"), shared("media"))
	}
	if text, err := e.Together(fmt.Sprint(mai)); err != nil || !strings.Contains(text, `"name":"Trip"`) || strings.Contains(text, "Mai Pham") {
		t.Error(text, err)
	}
	if text, _ := e.Blocked(); text != "[]" {
		t.Error(text)
	}
	answering(e)
	if err := e.Block(fmt.Sprint(mai), true); err != nil {
		t.Fatal(err)
	}
	if text, _ := e.Blocked(); !strings.Contains(text, `"name":"Mai Pham"`) {
		t.Error(text)
	}
	e.take(&table.LSTable{LSUpdateThreadInviteLinksInfo: []*table.LSUpdateThreadInviteLinksInfo{{ThreadKey: holiday, ThreadInvitesEnabled: 1, ThreadInviteLink: "https://m.me/j/abc/"}}})
	if text, _ := e.Info("900"); !strings.Contains(text, `"invite":"https://m.me/j/abc/"`) {
		t.Error(text)
	}
	e.take(&table.LSTable{LSUpdateThreadInviteLinksInfo: []*table.LSUpdateThreadInviteLinksInfo{{ThreadKey: holiday, ThreadInviteLink: "https://m.me/j/abc/"}}})
	if text, _ := e.Info("900"); strings.Contains(text, "invite") {
		t.Error("the link was switched off", text)
	}
}
