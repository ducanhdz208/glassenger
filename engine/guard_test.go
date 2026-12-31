package engine

import (
	"bytes"
	"crypto/hmac"
	"crypto/sha256"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"reflect"
	"strings"
	"sync/atomic"
	"testing"
	"time"
	"unsafe"

	"github.com/rs/zerolog"
	"go.mau.fi/util/exhttp"
	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waAdv"
	"go.mau.fi/whatsmeow/proto/waArmadilloApplication"
	"go.mau.fi/whatsmeow/proto/waArmadilloXMA"
	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"go.mau.fi/whatsmeow/proto/waMediaTransport"
	"go.mau.fi/whatsmeow/proto/waMsgTransport"
	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	"go.mau.fi/whatsmeow/util/cbcutil"
	"go.mau.fi/whatsmeow/util/hkdfutil"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/cookies"
	"go.mau.fi/mautrix-meta/pkg/messagix/securehistory"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
	"go.mau.fi/mautrix-meta/pkg/messagix/types"
)

// What a stranger, a server or a file may try.

// trusting lets the connection for files believe a test server until the test is over. It stays as strict in all else.
func trusting(t *testing.T, server *httptest.Server) {
	t.Helper()
	real := carrier
	carrier = newCarrier(server.Client().Transport.(*http.Transport).Clone())
	t.Cleanup(func() { carrier = real })
}

// naming makes a message say that it was sent to another chat, as those of one's other devices do.
func naming(news *events.FBMessage, chat waTypes.JID) *events.FBMessage {
	news.Transport = &waMsgTransport.MessageTransport{Protocol: &waMsgTransport.MessageTransport_Protocol{
		Integral: &waMsgTransport.MessageTransport_Protocol_Integral{DSM: &waMsgTransport.MessageTransport_Protocol_Integral_DeviceSentMessage{
			DestinationJID: proto.String(chat.String()),
		}},
	}}
	return news
}

// ---- Where a message goes ----

func TestAStrangerCannotPutWordsIntoAnotherChat(t *testing.T) {
	e := open(t)
	fill(e)
	for i, chat := range []waTypes.JID{withMai, trip} {
		id := fmt.Sprint(i + 1)
		news := naming(lasting(id, "not said there", time.Now(), 3600, time.Now().UnixMilli()), chat)
		if !e.takeSecret(news) {
			t.Fatal("not taken")
		}
	}
	for _, chat := range []int64{mai, 900} {
		if list := messages(t, e, chat); len(list) != 0 {
			t.Errorf("%d: %+v", chat, list)
		}
		var timer int64
		_ = e.store.db.QueryRow(`SELECT timer FROM glassenger_chats WHERE id = ?`, chat).Scan(&timer)
		if timer != 0 {
			t.Error("the stranger has set the timer of", chat)
		}
	}
	if list := messages(t, e, tuan); len(list) != 2 {
		t.Errorf("what he says stands in his own chat: %+v", list)
	}
}

func TestWhatAnotherOwnDeviceSentStandsWhereItWasSent(t *testing.T) {
	e := open(t)
	fill(e)
	own := waTypes.JID{User: fmt.Sprint(me), Device: 3, Server: waTypes.MessengerServer}
	for i, chat := range []waTypes.JID{withMai, trip} {
		news := encrypted(fmt.Sprint(i+1), me, own.ToNonAD(), 10, words("from my computer"))
		news.Info.Sender, news.Info.IsFromMe = own, true
		e.takeSecret(naming(news, chat))
	}
	for _, chat := range []int64{mai, 900} {
		if list := messages(t, e, chat); len(list) != 1 || !list[0].Mine || list[0].Text != "from my computer" {
			t.Errorf("%d: %+v", chat, list)
		}
	}
}

// ---- Whose a message is ----

// normalChat is what stands in the chat with Mai before the encrypted messages come.
func normalChat(t *testing.T) *Engine {
	e := open(t)
	e.take(people())
	e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{
		{ThreadKey: mai, MessageId: "mid.$mine", SenderId: me, TimestampMs: 5000, Text: "I never said that"},
		{ThreadKey: mai, MessageId: "mid.$hers", SenderId: mai, TimestampMs: 6000, Text: "nor did I"},
	}})
	return e
}

func unchanged(t *testing.T, e *Engine) {
	t.Helper()
	list := messages(t, e, mai)
	if len(list) != 2 || list[0].Text != "I never said that" || !list[0].Mine || list[0].Kind != kindText || list[1].Text != "nor did I" || list[1].Kind != kindText {
		t.Errorf("%+v", list)
	}
}

func TestAnEncryptedMessageTakesNoOtherOnesPlace(t *testing.T) {
	e := normalChat(t)
	for _, id := range []string{"mid.$mine", "mid.$hers", "mid.$unknown"} {
		if !e.takeSecret(encrypted(id, mai, withMai, 10, words("forged"))) {
			t.Fatal("it would come again and again")
		}
		e.handleSecret(t.Context(), nil, nil, &events.UndecryptableMessage{Info: encrypted(id, mai, withMai, 10, nil).Info})
	}
	unchanged(t, e)
	// Out of the backup the same, and one such must not cost the others of the page.
	var list []message
	for _, id := range []string{"mid.$mine", "7"} {
		m, ok := fromArchive(&securehistory.DecryptedMessage{Message: packed(t, id, mai, 7000, content(words("out of the backup")))}, mai)
		if !ok {
			t.Fatal("not read")
		}
		list = append(list, m)
	}
	if stored, err := e.store.putAll(list, table.ENCRYPTED_OVER_WA_ONE_TO_ONE); err != nil || stored != 1 {
		t.Fatal(stored, err)
	}
	if all := messages(t, e, mai); len(all) != 3 || all[0].Text != "I never said that" || all[2].Text != "out of the backup" {
		t.Errorf("%+v", all)
	}
	// The normal chat brings its own again, as it does when a chat is opened.
	e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{{ThreadKey: mai, MessageId: "mid.$hers", SenderId: mai, TimestampMs: 6000, Text: "nor did I, really"}}})
	if all := messages(t, e, mai); all[1].Text != "nor did I, really" {
		t.Errorf("%+v", all)
	}
}

func TestAnEncryptedMessageCannotClaimWhatIsGlassengers(t *testing.T) {
	e := open(t)
	fill(e)
	// Before the call is written down, somebody takes its place.
	e.takeSecret(encrypted("call:p", tuan, withTuan, 10, words("no call")))
	e.takeSecret(encrypted("local:9", tuan, withTuan, 11, words("on its way")))
	if list := messages(t, e, tuan); len(list) != 0 {
		t.Errorf("%+v", list)
	}
	e.takeCall(&events.FBCallEvent{ID: "x", ParentID: "p", Chat: withTuan, Actor: withTuan, EventType: "missed", CallType: "voice", Timestamp: time.Unix(20, 0)})
	if list := messages(t, e, tuan); len(list) != 1 || list[0].Kind != kindCall {
		t.Errorf("%+v", list)
	}
	// The picture of a story lies beside the answer to it, under its ID.
	_, _ = e.store.db.Exec(`INSERT INTO glassenger_media VALUES (?, '5#story', '{"kind":"image","path":"/theirs"}')`, tuan)
	picture := encrypted("5#story", tuan, withTuan, 30, nil)
	image := &waConsumerApplication.ConsumerApplication_ImageMessage{}
	_ = image.Set(&waMediaTransport.ImageTransport{Integral: &waMediaTransport.ImageTransport_Integral{Transport: &waMediaTransport.WAMediaTransport{
		Integral: &waMediaTransport.WAMediaTransport_Integral{DirectPath: proto.String("/forged"), MediaKey: []byte{1}},
	}}})
	picture.Message = content(&waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_ImageMessage{ImageMessage: image}})
	e.takeSecret(picture)
	if m, _ := e.known("300", "5#story"); m == nil || m.Path != "/theirs" {
		t.Errorf("%+v", m)
	}
}

func TestAMentionIsNotedOnlyWithItsMessage(t *testing.T) {
	e := normalChat(t)
	named := encrypted("mid.$hers", tuan, withTuan, 10, words("@100@msgr"))
	named.Info.Chat = withMai
	named.Message = content(&waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_MessageText{
		MessageText: &waCommon.MessageText{Text: proto.String("@100@msgr"), MentionedJID: []string{"100@msgr"}},
	}})
	e.takeSecret(named)
	if list := messages(t, e, mai); list[1].Named {
		t.Errorf("%+v", list[1])
	}
	named.Info.ID = "8"
	e.takeSecret(named)
	if list := messages(t, e, mai); len(list) != 3 || !list[2].Named {
		t.Errorf("%+v", list)
	}
}

func poll(question string, options ...string) *waConsumerApplication.ConsumerApplication_Content {
	asked := &waConsumerApplication.ConsumerApplication_PollCreationMessage{Name: proto.String(question)}
	for _, one := range options {
		asked.Options = append(asked.Options, &waConsumerApplication.ConsumerApplication_Option{OptionName: proto.String(one)})
	}
	return &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_PollCreationMessage{PollCreationMessage: asked}}
}

func TestOnePollDoesNotChangeTheAnswersOfAnother(t *testing.T) {
	e := open(t)
	fill(e)
	answers := func(chat int64) string {
		var told []string
		for _, m := range messages(t, e, chat) {
			if m.Ballot != nil {
				for _, o := range m.Ballot.Options {
					told = append(told, o.Text)
				}
			}
		}
		return strings.Join(told, " ")
	}
	e.takeSecret(encrypted("50", tuan, trip, 10, poll("where?", "sea", "hills")))
	e.takeSecret(encrypted("50", mai, withMai, 11, poll("where?", "nowhere", "home")))
	if answers(900) != "sea hills" || answers(mai) != "nowhere home" {
		t.Error(answers(900), "/", answers(mai))
	}
	// One that is not stored, because the message is somebody else's, leaves nothing behind, out of the backup as well.
	e.takeSecret(encrypted("60", tuan, trip, 12, words("mine")))
	m, _ := fromArchive(&securehistory.DecryptedMessage{Message: packed(t, "60", mai, 13000, content(poll("?", "a", "b")))}, 900)
	if _, err := e.store.putAll([]message{m}, table.ENCRYPTED_OVER_WA_GROUP); err != nil {
		t.Fatal(err)
	}
	var options int
	_ = e.store.db.QueryRow(`SELECT count(*) FROM glassenger_options`).Scan(&options)
	if options != 4 {
		t.Error("answers of nothing:", options)
	}
}

// ---- How much comes ----

// sealedFile encrypts something as the apps of Messenger do, and tells how to open it.
func sealedFile(t *testing.T, plain []byte, lock whatsmeow.MediaType) (*media, []byte) {
	t.Helper()
	key := bytes.Repeat([]byte{7}, 32)
	keys := hkdfutil.SHA256(key, nil, []byte(lock), 112)
	locked, err := cbcutil.Encrypt(keys[16:48], keys[:16], bytes.Clone(plain))
	if err != nil {
		t.Fatal(err)
	}
	sum := hmac.New(sha256.New, keys[48:80])
	sum.Write(keys[:16])
	sum.Write(locked)
	sent := append(locked, sum.Sum(nil)[:10]...)
	whole, outside := sha256.Sum256(plain), sha256.Sum256(sent)
	return &media{Kind: mediaImage, Path: "/file?a=1", Key: key, SHA: whole[:], Enc: outside[:], details: details{Size: 10}}, sent
}

// lyingServer hands out what it is told to, and does not say before how long that is. It serves the encrypted connection as Facebook's do.
func lyingServer(t *testing.T, body *[]byte) (*whatsmeow.Client, *atomic.Int32) {
	t.Helper()
	var asked atomic.Int32
	server := httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		asked.Add(1)
		for from := 0; from < len(*body); from += 1 << 16 {
			if _, err := w.Write((*body)[from:min(from+1<<16, len(*body))]); err != nil {
				return
			}
			w.(http.Flusher).Flush()
		}
	}))
	t.Cleanup(server.Close)
	trusting(t, server)
	secret := whatsmeow.NewClient(open(t).devices.NewDevice(), nil)
	secret.SetMediaHTTPClient(carrier)
	host := strings.TrimPrefix(server.URL, "https://")
	// Where files lie is asked over the encrypted line, which a test does not have.
	field := reflect.ValueOf(secret).Elem().FieldByName("mediaConnCache")
	reflect.NewAt(field.Type(), unsafe.Pointer(field.UnsafeAddr())).Elem().Set(reflect.ValueOf(&whatsmeow.MediaConn{
		TTL: 3600, FetchedAt: time.Now(), Hosts: []whatsmeow.MediaConnHost{{Hostname: host}, {Hostname: host}},
	}))
	return secret, &asked
}

func TestNoMoreOfAPictureComesIntoTheMemoryThanAPictureHas(t *testing.T) {
	var body []byte
	secret, asked := lyingServer(t, &body)
	for _, size := range []int{1000, largestPicture} {
		m, sent := sealedFile(t, bytes.Repeat([]byte{1}, size), whatsmeow.MediaImage)
		body = sent
		if data, err := unseal(t.Context(), secret, m); err != nil || len(data) != size {
			t.Fatal(size, len(data), err)
		}
	}
	m, sent := sealedFile(t, make([]byte, largestPicture+1000), whatsmeow.MediaImage) // it says 10 bytes
	body = sent
	asked.Store(0)
	if data, err := unseal(t.Context(), secret, m); !errors.Is(err, errTooLarge) || len(data) > 0 {
		t.Error(len(data), err)
	}
	if asked.Load() != 1 {
		t.Error("asked again for the same:", asked.Load())
	}
}

func TestNoMoreOfAFileGoesToTheStorageThanIsAllowed(t *testing.T) {
	var body []byte
	secret, _ := lyingServer(t, &body)
	old := mostToFetch
	mostToFetch = 1 << 20
	defer func() { mostToFetch = old }()
	load := func(size int) (int64, error) {
		m, sent := sealedFile(t, make([]byte, size), whatsmeow.MediaImage)
		body = sent
		to, _ := os.Create(filepath.Join(t.TempDir(), "x"))
		defer to.Close()
		err := unsealInto(t.Context(), secret, m, &counted{File: to})
		info, _ := to.Stat()
		return info.Size(), err
	}
	if size, err := load(1 << 20); err != nil || size != 1<<20 {
		t.Fatal(size, err)
	}
	if size, err := load(8 << 20); !errors.Is(err, errTooLarge) || size > 2<<20 || whyNot(err) != "It is too large for Glassenger" {
		t.Error(size, err)
	}
	to, _ := os.Create(filepath.Join(t.TempDir(), "y"))
	defer to.Close()
	if err := (&counted{File: to}).take(bytes.NewReader(make([]byte, 2<<20)), -1); !errors.Is(err, errTooLarge) {
		t.Error("cut off, and taken for a whole one", err)
	}
}

func TestALargeGIFStaysAFile(t *testing.T) {
	document := func(size uint64) *media {
		sent := &waConsumerApplication.ConsumerApplication_DocumentMessage{FileName: proto.String("gif-1.gif")}
		_ = sent.Set(&waMediaTransport.DocumentTransport{Integral: &waMediaTransport.DocumentTransport_Integral{Transport: &waMediaTransport.WAMediaTransport{
			Integral:  &waMediaTransport.WAMediaTransport_Integral{DirectPath: proto.String("/a"), MediaKey: []byte{1}},
			Ancillary: &waMediaTransport.WAMediaTransport_Ancillary{Mimetype: proto.String("image/gif"), FileLength: proto.Uint64(size)},
		}}})
		return openMedia(&waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_DocumentMessage{DocumentMessage: sent}}, nil)
	}
	if m := document(1000); m.Kind != mediaGIF || !m.isPicture() {
		t.Errorf("%+v", m)
	}
	if m := document(largestPicture + 1); m.Kind != mediaFile || m.isPicture() {
		t.Errorf("%+v", m)
	}
}

// ---- Where an address may lead ----

func TestNoFileOfThePhoneIsNamedFromOutside(t *testing.T) {
	const own = "file:///data/data/glassenger/accounts.json"
	e := open(t)
	e.take(&table.LSTable{
		LSVerifyContactRowExists: []*table.LSVerifyContactRowExists{{ContactId: mai, Name: "Mai", ProfilePictureUrl: own}},
		LSInsertMessage:          []*table.LSInsertMessage{{ThreadKey: mai, MessageId: "mid.1", SenderId: mai, TimestampMs: 5, StickerId: 4}},
		LSInsertStickerAttachment: []*table.LSInsertStickerAttachment{{ThreadKey: mai, MessageId: "mid.1", PreviewUrl: own, ImageUrl: own,
			PlayableUrl: own, PlayableUrlMimeType: "image/webp"}},
		LSDeleteThenInsertThread: []*table.LSDeleteThenInsertThread{{ThreadKey: 900, ThreadType: table.GROUP_THREAD, FolderName: "inbox",
			LastActivityTimestampMs: 5, ThreadPictureUrl: own, ThreadInviteLink: own}},
	})
	var stored int
	_ = e.store.db.QueryRow(`SELECT (SELECT count(*) FROM glassenger_messages WHERE url LIKE 'file:%') + (SELECT count(*) FROM glassenger_people WHERE picture LIKE 'file:%') +
		(SELECT count(*) FROM glassenger_chats WHERE picture LIKE 'file:%' OR invite LIKE 'file:%')`).Scan(&stored)
	if stored != 0 || len(messages(t, e, mai)) != 1 {
		t.Error("stored:", stored)
	}
	for _, address := range []string{own, "http://scontent.fbcdn.net/a", "content://x"} {
		if _, err := fetchPlain(t.Context(), address); err == nil || !strings.Contains(err.Error(), "no address") {
			t.Error(address, err)
		}
	}
}

func TestAStickerOnlyComesFromFacebook(t *testing.T) {
	e := open(t)
	err := e.SendSticker("200", `{"id":"1","url":"https://evilfbcdn.net/a.png"}`, "")
	if err == nil || err.Error() != "This can't be sent" {
		t.Error(err)
	}
}

func TestFilesAreNotFetchedInTheOpen(t *testing.T) {
	var reached atomic.Bool
	open := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		reached.Store(true)
		_, _ = io.WriteString(w, "changed on the way")
	}))
	defer open.Close()
	server := httptest.NewTLSServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		switch r.URL.Path {
		case "/open":
			http.Redirect(w, r, open.URL, http.StatusFound)
		case "/on":
			http.Redirect(w, r, "/there", http.StatusFound)
		default:
			_, _ = io.WriteString(w, "a picture")
		}
	}))
	defer server.Close()
	trusting(t, server)
	if data, err := fetchPlain(t.Context(), server.URL+"/on"); err != nil || string(data) != "a picture" {
		t.Error(string(data), err)
	}
	if data, err := fetchPlain(t.Context(), server.URL+"/open"); err == nil || reached.Load() {
		t.Error(string(data), err)
	}
}

type faked func(*http.Request) *http.Response

func (a faked) RoundTrip(request *http.Request) (*http.Response, error) {
	answer := a(request)
	answer.Request = request
	if answer.Body == nil {
		answer.Body = http.NoBody
	}
	if answer.Header == nil {
		answer.Header = http.Header{}
	}
	return answer, nil
}

func sentOn(to string, set ...string) *http.Response {
	return &http.Response{StatusCode: http.StatusFound, Header: http.Header{"Location": {to}, "Set-Cookie": set}}
}

func login() *cookies.Cookies {
	jar := &cookies.Cookies{Platform: types.Facebook}
	jar.UpdateValues(map[cookies.MetaCookieName]string{cookies.FBCookieCUser: "100", cookies.FBCookieXS: "secret", cookies.MetaCookieDatr: "datr"})
	return jar
}

func TestALoginIsNotFollowedThroughAThirdParty(t *testing.T) {
	for name, way := range map[string]map[string]*http.Response{
		"a stranger in between": {
			"https://www.facebook.com/a":  sentOn("https://elsewhere.example/b"),
			"https://elsewhere.example/b": sentOn("https://www.facebook.com/c", "xs=theirs; Domain=.facebook.com; Path=/"),
		},
		"into the open": {"https://www.facebook.com/a": sentOn("http://www.facebook.com/c")},
	} {
		jar := login()
		var asked []string
		client := &http.Client{CheckRedirect: wrapFacebookRedirect(nil, jar), Transport: faked(func(r *http.Request) *http.Response {
			asked = append(asked, r.URL.String())
			if answer := way[r.URL.String()]; answer != nil {
				return answer
			}
			return &http.Response{StatusCode: http.StatusOK}
		})}
		request, _ := http.NewRequest(http.MethodGet, "https://www.facebook.com/a", nil)
		request.Header.Set("Cookie", jar.String())
		answer, err := client.Do(request)
		if err != nil || answer.StatusCode != http.StatusFound || len(asked) != 1 || jar.Get(cookies.FBCookieXS) != "secret" {
			t.Error(name, err, asked, jar.Get(cookies.FBCookieXS))
		}
	}
	// Had one been in between all the same, what they answered would not be taken.
	jar := login()
	first, _ := http.NewRequest(http.MethodGet, "https://www.facebook.com/a", nil)
	first.Header.Set("Cookie", jar.String())
	between, _ := http.NewRequest(http.MethodGet, "https://elsewhere.example/b", nil)
	next, _ := http.NewRequest(http.MethodGet, "https://www.facebook.com/c", nil)
	next.Response = sentOn("", "xs=theirs; Domain=.facebook.com; Path=/")
	if err := wrapFacebookRedirect(nil, jar)(next, []*http.Request{first, between}); err != nil || next.Header.Get("Cookie") != "" || jar.Get(cookies.FBCookieXS) != "secret" {
		t.Error(err, next.Header.Get("Cookie"), jar.Get(cookies.FBCookieXS))
	}
	// Facebook's own hosts send on to each other.
	for _, to := range []string{"https://web.facebook.com/x", "https://www.messenger.com/x", "https://scontent.xx.fbcdn.net/x", "https://lookaside.fbsbx.com/x"} {
		next, _ = http.NewRequest(http.MethodGet, to, nil)
		if err := wrapFacebookRedirect(nil, jar)(next, []*http.Request{first}); err != nil {
			t.Error(to, err)
		}
	}
}

func TestTheCheckThatFacebookWantsIsOnItsOwnSite(t *testing.T) {
	for address, kept := range map[string]bool{
		"https://www.facebook.com/checkpoint/1": true, "https://www.messenger.com/checkpoint/": true,
		"http://www.facebook.com/checkpoint/": false, "https://evilfacebook.com/checkpoint/": false, "intent://x": false, "": false,
	} {
		if got := checkPage(address); (got == address && got != "") != kept || got != "" && got != address {
			t.Error(address, got)
		}
	}
}

func TestADetourStaysOnItsPath(t *testing.T) {
	e := open(t)
	client := messagix.NewClient(login(), zerolog.Nop(), &messagix.Config{ClientSettings: exhttp.SensibleClientSettings})
	var asked []string
	size := 10
	client.GetHTTP().HTTP.Transport = faked(func(r *http.Request) *http.Response {
		asked = append(asked, r.URL.Path)
		return &http.Response{StatusCode: http.StatusOK, Header: http.Header{"Content-Type": {"image/png"}}, Body: io.NopCloser(bytes.NewReader(make([]byte, size)))}
	})
	for _, detour := range []string{detourPath + "../../../logout.php", detourPath + "%2e%2e/%2E%2E/settings", detourPath + `..\..\x`, "//elsewhere.example" + detourPath} {
		if _, _, err := e.followDetour(t.Context(), client, detour); !errors.Is(err, errElsewhere) || len(asked) != 0 {
			t.Error(detour, err, asked)
		}
	}
	to, _ := url.Parse("https://web.facebook.com" + detourPath + "../../login.php")
	if isFacebookDetourRedirect(to) {
		t.Error("followed", to)
	}
	if _, picture, err := e.followDetour(t.Context(), client, detourPath+"?entity_id=1&x=.."); err != nil || len(picture) != size {
		t.Fatal(len(picture), err)
	}
	size = largestPicture + 1
	if _, picture, err := e.followDetour(t.Context(), client, detourPath+"?entity_id=1"); err == nil || len(picture) != 0 {
		t.Error(len(picture), err)
	}
}

// ---- What lies on the phone ----

func rights(t *testing.T, path string) os.FileMode {
	t.Helper()
	info, err := os.Stat(path)
	if err != nil {
		t.Fatal(err)
	}
	return info.Mode().Perm()
}

func TestOnlyGlassengerReadsTheDatabase(t *testing.T) {
	dir := t.TempDir()
	files := []string{filepath.Join(dir, "glassenger.db"), filepath.Join(dir, "glassenger.db-wal"), filepath.Join(dir, "glassenger.db-shm")}
	start := func() *Engine {
		e, err := Open(dir, &quiet{})
		if err != nil {
			t.Fatal(err)
		}
		return e
	}
	check := func(when string) {
		if got := rights(t, dir); got != 0o700 {
			t.Error(when, "folder", got)
		}
		for _, file := range files {
			if got := rights(t, file); got != 0o600 {
				t.Error(when, filepath.Base(file), got)
			}
		}
	}
	e := start()
	_ = e.store.setNote("kept", "yes")
	check("new")
	// As an earlier version left it, also when it was closed without tidying up.
	_ = os.Chmod(dir, 0o755)
	for _, file := range files {
		_ = os.Chmod(file, 0o644)
	}
	again := start()
	defer again.store.shut()
	defer e.store.shut()
	check("from before")
	if again.store.note("kept") != "yes" {
		t.Error("what was there is gone")
	}
}

// onDisk tells whether some words stand anywhere in the database or beside it.
func onDisk(e *Engine, words string) bool {
	for _, ending := range []string{"", "-wal"} {
		data, _ := os.ReadFile(filepath.Join(filepath.Dir(e.pictures), "glassenger.db"+ending))
		if bytes.Contains(data, []byte(words)) {
			return true
		}
	}
	return false
}

func TestWhatIsDeletedIsWrittenOver(t *testing.T) {
	e := open(t)
	const secret = "the-words-that-were-taken-back"
	_ = e.store.putMessage(message{Chat: mai, ID: "1", Sender: mai, TS: 1, Kind: kindText, Text: secret}, table.ONE_TO_ONE)
	tidy := func() {
		var a, b, c int
		if err := e.store.db.QueryRow("PRAGMA wal_checkpoint(TRUNCATE)").Scan(&a, &b, &c); err != nil {
			t.Fatal(err)
		}
	}
	tidy()
	if !onDisk(e, secret) {
		t.Fatal("the test looks in the wrong place")
	}
	if err := e.DeleteForMe("200", "1"); err != nil {
		t.Fatal(err)
	}
	tidy()
	if onDisk(e, secret) {
		t.Error("it is still there")
	}
}

func TestForgetTakesTheKeysAlongWhoeverOneWas(t *testing.T) {
	e := open(t)
	ctx := t.Context()
	device := e.devices.NewDevice()
	device.ID = &waTypes.JID{User: "100", Device: 4, Server: waTypes.MessengerServer}
	device.Account = &waAdv.ADVSignedDeviceIdentity{Details: []byte{1}, AccountSignature: make([]byte, 64), AccountSignatureKey: make([]byte, 32), DeviceSignature: make([]byte, 64)}
	if err := device.Save(ctx); err != nil {
		t.Fatal(err)
	}
	if err := device.Sessions.PutSession(ctx, "200:1", []byte("a-session-with-somebody")); err != nil {
		t.Fatal(err)
	}
	const secret = "words-of-somebody-who-logs-out"
	_ = e.store.putMessage(message{Chat: mai, ID: "1", Sender: mai, TS: 1, Kind: kindText, Text: secret}, table.ONE_TO_ONE)
	e.cards.Store("a card", true)
	e.warmed.Store(int64(mai), nil)
	e.store.self.Store(0) // as after a login that never got that far
	if err := e.Forget(); err != nil {
		t.Fatal(err)
	}
	names, _ := e.store.tables()
	keys := 0
	for _, name := range names {
		var count int
		_ = e.store.db.QueryRow("SELECT count(*) FROM " + name).Scan(&count)
		if count != 0 {
			t.Error(name, "still holds", count)
		}
		if strings.HasPrefix(name, "whatsmeow_") {
			keys++
		}
	}
	if keys < 5 || onDisk(e, secret) || onDisk(e, "a-session-with-somebody") {
		t.Error(keys, onDisk(e, secret), onDisk(e, "a-session-with-somebody"))
	}
	if info, err := os.Stat(filepath.Join(filepath.Dir(e.pictures), "glassenger.db-wal")); err == nil && info.Size() != 0 {
		t.Error("the log beside the database holds", info.Size())
	}
	remembered := 0
	e.cards.Range(func(any, any) bool { remembered++; return true })
	e.warmed.Range(func(any, any) bool { remembered++; return true })
	if remembered != 0 {
		t.Error("still remembered:", remembered)
	}
	// The database still opens, and the next login begins in it.
	again, err := Open(filepath.Dir(e.pictures), &quiet{})
	if err != nil {
		t.Fatal(err)
	}
	again.store.shut()
}

// ---- Smaller things ----

func TestATimerFromTheFutureDoesNotHoldForGood(t *testing.T) {
	e := open(t)
	fill(e)
	now := time.Now()
	timer := func() (seconds, since int64) {
		_ = e.store.db.QueryRow(`SELECT timer, timer_at FROM glassenger_chats WHERE id = ?`, tuan).Scan(&seconds, &since)
		return
	}
	e.takeSecret(lasting("1", "a", now.Add(-time.Minute), 3600, now.AddDate(80, 0, 0).UnixMilli()))
	e.takeSecret(lasting("2", "b", now, 86400, now.UnixMilli()))
	if seconds, since := timer(); seconds != 86400 || since > now.UnixMilli() {
		t.Error(seconds, since)
	}
	// Nor one that is only a little ahead: what somebody else chooses a moment later counts.
	e.takeSecret(lasting("4", "d", now.Add(2*time.Second), 7200, now.Add(5*time.Hour).UnixMilli()))
	e.takeSecret(lasting("5", "e", now.Add(3*time.Second), 300, now.Add(3*time.Second).UnixMilli()))
	if seconds, _ := timer(); seconds != 300 {
		t.Error("it holds", seconds)
	}
	// One that was taken at its word before does not hold either.
	_, _ = e.store.db.Exec(`UPDATE glassenger_chats SET timer_at = ? WHERE id = ?`, now.AddDate(80, 0, 0).UnixMilli(), tuan)
	e.takeSecret(lasting("3", "c", now.Add(4*time.Second), 60, now.Add(4*time.Second).UnixMilli()))
	if seconds, since := timer(); seconds != 60 || since > now.Add(4*time.Second).UnixMilli() {
		t.Error(seconds, since)
	}
}

func TestOnlyFacebooksDetourIsTakenOffALink(t *testing.T) {
	wrapped := func(address string, times int) string {
		for range times {
			address = "https://l.facebook.com/l.php?u=" + url.QueryEscape(address)
		}
		return address
	}
	const there = "https://example.com/a"
	evil := "https://evilfacebook.com/l.php?u=" + url.QueryEscape(there)
	for address, want := range map[string]string{wrapped(there, 1): there, wrapped(there, mostDetours): there, wrapped(there, mostDetours+1): "", wrapped(there, 40): "", evil: evil} {
		if got := cleanLink(address); got != want {
			t.Errorf("%.80s: %q", address, got)
		}
	}
}

func TestANegativeNumberOfMessagesIsNone(t *testing.T) {
	e := open(t)
	_ = e.store.putMessage(message{Chat: mai, ID: "1", Sender: mai, TS: 1, Kind: kindText, Text: "http://a.b"}, table.ONE_TO_ONE)
	text, err := e.Messages("200", -1)
	shared, other := e.Shared("200", "links", -1)
	if err != nil || other != nil || text != "[]" || shared != "[]" {
		t.Error(text, err, shared, other)
	}
}

// Only the race detector sees this one.
func TestWhoseAccountItIsCanBeReadWhileItChanges(t *testing.T) {
	e := open(t)
	stop, done := make(chan struct{}), make(chan struct{})
	go func() {
		defer close(done)
		stranger := waTypes.MessageInfo{MessageSource: waTypes.MessageSource{Sender: withMai}}
		for {
			select {
			case <-stop:
				return
			default:
				e.readElsewhere(stranger, nil) // asks only whose account this is, and takes no lock for it
			}
		}
	}()
	if err := e.Forget(); err != nil {
		t.Error(err)
	}
	close(stop)
	<-done
}

func TestCardsCannotFillTheMemory(t *testing.T) {
	e := open(t)
	for i := range 3 * mostCards {
		card := &waArmadilloXMA.ExtendedContentMessage{TargetType: waArmadilloXMA.ExtendedContentMessage_ExtendedContentType(100_000 + i).Enum()}
		e.noteAnatomy(&events.FBMessage{Message: &waArmadilloApplication.Armadillo{Payload: &waArmadilloApplication.Armadillo_Payload{
			Payload: &waArmadilloApplication.Armadillo_Payload_Content{Content: &waArmadilloApplication.Armadillo_Content{
				Content: &waArmadilloApplication.Armadillo_Content_ExtendedContentMessage{ExtendedContentMessage: card},
			}},
		}}})
	}
	count := 0
	e.cards.Range(func(any, any) bool { count++; return true })
	if count != mostCards {
		t.Error(count)
	}
}

func TestAHugeFileIsNotReadAsAPicture(t *testing.T) {
	e := open(t)
	huge := file(t, "huge.jpg", largestPicture+1)
	if err := e.GroupPicture("900", huge); err == nil || err.Error() != "The picture is too large" {
		t.Error(err)
	}
	video := piece{Kind: kindVideo, File: file(t, "a.mp4", 10), Poster: huge}
	if err := video.check(mostOpen); err != nil || video.Poster != "" {
		t.Error(err, video.Poster)
	}
}
