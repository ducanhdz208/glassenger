package engine

import (
	"context"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"slices"
	"strconv"
	"strings"
	"sync"
	"syscall"
	"time"

	"go.mau.fi/whatsmeow"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/useragent"
)

// Voice messages, videos and files are fetched when somebody taps them. They go straight to the storage of the phone, because they may be
// larger than the memory that an app gets.

// mostToFetch is where a download ends that would never do so. Tests make it less.
var mostToFetch int64 = 1 << 30

// wholeFile is where the voice message, video or file of a message lies, whether it was fetched or is one's own.
func (e *Engine) wholeFile(chat, id string) string { return e.pictureFile(chat, id) + ".whole" }

// Kept is the whole file of a message if it is on the phone, or nothing.
func (e *Engine) Kept(chat, id string) string {
	if e.store.once(chat, id) > 0 {
		return ""
	}
	file := e.wholeFile(chat, id)
	if !lies(file) {
		if m, _ := e.known(chat, id); m != nil && !m.isPicture() {
			return ""
		}
		var kind string
		_ = e.store.db.QueryRow(`SELECT kind FROM glassenger_messages WHERE chat = ? AND id = ?`, number(chat), id).Scan(&kind)
		if file = e.pictureFile(chat, id); kind != kindPhoto && kind != kindGIF && kind != kindSticker || !lies(file) {
			return ""
		}
	}
	return file
}

// lies tells whether there is a file with something in it. It was looked at, so it is kept longer.
func lies(file string) bool {
	info, err := os.Stat(file)
	if err != nil || info.Size() == 0 {
		return false
	}
	now := time.Now()
	_ = os.Chtimes(file, now, now)
	return true
}

// File fetches the voice message, the video, the file or the whole picture of a message and tells the name of the file with it.
// How far it has come is told as "progress".
func (e *Engine) File(chat, id string) (string, error) {
	if e.store.once(chat, id) > 0 {
		return "", errOnce
	}
	file := e.wholeFile(chat, id)
	lock, _ := e.opening.LoadOrStore(file, &sync.Mutex{})
	lock.(*sync.Mutex).Lock()
	defer lock.(*sync.Mutex).Unlock()
	if kept := e.Kept(chat, id); kept != "" {
		return kept, nil
	}
	m, err := e.known(chat, id)
	if err != nil {
		return "", err
	}
	if m != nil && m.isPicture() {
		return e.Media(chat, id)
	}
	ctx, done := e.working(chat, id, 20*time.Minute)
	defer done()
	if err = os.MkdirAll(e.pictures, 0o700); err != nil {
		return "", err
	}
	// Under another name first, or a file that was cut off would pass for a whole one.
	part, err := os.OpenFile(file+".part", os.O_RDWR|os.O_CREATE|os.O_TRUNC, 0o600)
	if err != nil {
		return "", err
	}
	about, _ := e.store.detailsOf(number(chat), id)
	counted := &counted{File: part, total: about.Size, tell: func(share int) { e.tellProgress(chat, id, share) }}
	if m != nil {
		err = e.fetchSecret(ctx, chat, id, m, counted)
	} else {
		err = e.fetchOpen(ctx, chat, id, about, counted)
	}
	if closeErr := part.Close(); err == nil {
		err = closeErr
	}
	if err == nil {
		err = os.Rename(file+".part", file)
	}
	if err != nil {
		_ = os.Remove(file + ".part")
		if errors.Is(ctx.Err(), context.Canceled) {
			return "", errors.New(Stopped)
		}
		e.log.Err(err).Msg("Could not fetch a file")
		return "", errors.New(whyNot(err))
	}
	return file, nil
}

var (
	errNotConnected = errors.New("not connected")
	errNoSecretLine = errors.New("encrypted chats are not connected")
	errNoAddress    = errors.New("Facebook gave no new address for it")
)

// whyNot tells the person why something could not be fetched. The log has the exact reason.
func whyNot(err error) string {
	var refused statusError
	switch {
	case errors.Is(err, errTooLarge):
		return "It is too large for Glassenger"
	case errors.Is(err, syscall.ENOSPC):
		return "There is no room left on this phone"
	case errors.Is(err, errNotConnected):
		return "Not connected"
	case errors.Is(err, errNoAddress), errors.As(err, &refused), errors.Is(err, whatsmeow.ErrMediaDownloadFailedWith403),
		errors.Is(err, whatsmeow.ErrMediaDownloadFailedWith404), errors.Is(err, whatsmeow.ErrMediaDownloadFailedWith410):
		return "Messenger doesn't give this out any more"
	}
	return "Could not load it. Try again."
}

func (e *Engine) fetchSecret(ctx context.Context, chat, id string, m *media, to *counted) error {
	client, secret := e.clients()
	if client == nil || secret == nil || !secret.WaitForConnection(15*time.Second) {
		return errNotConnected
	}
	err := unsealInto(ctx, secret, m, to)
	again, err := e.resign(ctx, client, chat, id, m, err)
	if !again {
		return err
	}
	if err = to.anew(); err != nil {
		return err
	}
	return unsealInto(ctx, secret, m, to)
}

// fetchOpen loads something out of a chat that is not encrypted. Its address may have expired, or may never have been stored.
func (e *Engine) fetchOpen(ctx context.Context, chat, id string, about details, to *counted) error {
	client := e.waitClient(ctx, 12*time.Second)
	if client == nil {
		return errNotConnected
	}
	address, renewed := about.Play, false
	if address == "" {
		// Try renewing full-res PlayableUrl / PreviewUrlLarge once for older stored photos; fall back to stored preview URL if unavailable.
		if fresh, err := e.renewed(ctx, client, chat, id, "play"); err == nil && fresh != "" {
			address, renewed = fresh, true
		} else {
			_ = e.store.db.QueryRow(`SELECT url FROM glassenger_messages WHERE chat = ? AND id = ? AND kind IN ('Photo', 'GIF', 'Sticker')`, number(chat), id).Scan(&address)
		}
	}
	if address == "" || expired(address, time.Now()) {
		var err error
		if address, err = e.renewed(ctx, client, chat, id, "play"); err != nil {
			return err
		}
		renewed = true
	}
	err := e.fetchFrom(ctx, client, address, about.Mime, to)
	var refused statusError
	if renewed || !errors.As(err, &refused) || refused != http.StatusForbidden && refused != http.StatusNotFound && refused != http.StatusGone {
		return err
	}
	if address, err = e.renewed(ctx, client, chat, id, "play"); err != nil {
		return err
	}
	if err = to.anew(); err != nil {
		return err
	}
	return e.fetchFrom(ctx, client, address, about.Mime, to)
}

func (e *Engine) fetchFrom(ctx context.Context, client *messagix.Client, address, mime string, to *counted) error {
	if strings.HasPrefix(address, detourPath) {
		real, whole, err := e.followDetour(ctx, client, address)
		if err != nil {
			return err
		}
		if whole != nil {
			_, err = to.Write(whole)
			return err
		}
		address = real
	}
	return stream(ctx, address, mime, to)
}

// expired tells whether an address of Facebook is too old. It says itself until when it can be used.
func expired(address string, now time.Time) bool {
	_, query, ok := strings.Cut(address, "?")
	if !ok || !strings.HasPrefix(address, "https://") {
		return false
	}
	values, err := url.ParseQuery(query)
	if err != nil {
		return false
	}
	until, err := strconv.ParseInt(values.Get("oe"), 16, 64)
	return err == nil && until > 0 && now.Unix() > until
}

// renewed reads a message once more, as mautrix-meta does it, because that gives new addresses. what is the column that is wanted. It brings
// the messages around it as well, so that a whole page of old pictures takes one request. What did not help is not asked for again soon.
func (e *Engine) renewed(ctx context.Context, client *messagix.Client, chat, id, what string) (string, error) {
	base, _, _ := strings.Cut(id, "#")
	chatID := number(chat)
	lock, _ := e.opening.LoadOrStore("renew "+chat, &sync.Mutex{})
	lock.(*sync.Mutex).Lock()
	defer lock.(*sync.Mutex).Unlock()
	var address string
	var ts int64
	look := func() error {
		return e.store.db.QueryRow(`SELECT `+what+`, ts FROM glassenger_messages WHERE chat = ? AND id = ?`, chatID, id).Scan(&address, &ts)
	}
	if err := look(); err != nil {
		return "", err
	}
	if address != "" && !expired(address, time.Now()) {
		if _, asked := e.askedFor.Load(chat + "/" + base); !asked {
			return address, nil // the message beside it has brought it
		}
	}
	if !strings.HasPrefix(base, "mid.") {
		return "", errNoAddress
	}
	if last, asked := e.askedFor.Load(chat + "/" + base); asked && time.Since(last.(time.Time)) < 10*time.Minute {
		return "", errNoAddress
	}
	e.askedFor.Store(chat+"/"+base, time.Now())
	kind, _ := e.store.chatType(chatID)
	thread, group := chatID, int64(1)
	if kind.IsWhatsApp() {
		if _ = e.store.db.QueryRow(`SELECT open_id FROM glassenger_chats WHERE id = ?`, chatID).Scan(&thread); thread == 0 {
			return "", errNoAddress
		}
	} else if inCommunity(kind) {
		group = 104
	}
	before := address
	news, err := client.ExecuteTasks(ctx, &socket.FetchMessagesTask{ThreadKey: thread, ReferenceTimestampMs: ts + 1, ReferenceMessageId: base, SyncGroup: group, Cursor: client.GetCursor(group)})
	if err != nil {
		return "", err
	}
	e.take(news)
	if err = look(); err != nil {
		return "", err
	}
	if address == "" || address == before || expired(address, time.Now()) {
		return "", errNoAddress
	}
	e.askedFor.Delete(chat + "/" + base)
	return address, nil
}

type statusError int

func (e statusError) Error() string { return "the server of the file said " + strconv.Itoa(int(e)) }

// piecesFrom is a server that only hands out videos in pieces, says mautrix-meta.
const piecesFrom = "video.xx.fbcdn.net"

const onePiece = 1 << 20

var loader = &http.Client{CheckRedirect: func(request *http.Request, before []*http.Request) error {
	if err := staysSealed(request, before); err != nil {
		return err
	}
	if request.URL.Hostname() == piecesFrom {
		return http.ErrUseLastResponse
	}
	return nil
}}

// stream loads a file that needs no login, without ever having the whole of it in memory.
func stream(ctx context.Context, address, mime string, to *counted) error {
	answer, err := reach(ctx, address, mime, "")
	if err != nil {
		return err
	}
	if answer.StatusCode >= 300 && answer.StatusCode < 400 {
		_ = answer.Body.Close()
		if next, err := answer.Location(); err == nil && next.Hostname() == piecesFrom {
			return inPieces(ctx, next.String(), mime, to)
		}
	}
	defer answer.Body.Close()
	if answer.StatusCode != http.StatusOK {
		return statusError(answer.StatusCode)
	}
	return to.take(answer.Body, answer.ContentLength)
}

func inPieces(ctx context.Context, address, mime string, to *counted) error {
	for at := int64(0); ; {
		answer, err := reach(ctx, address, mime, fmt.Sprintf("bytes=%d-%d", at, at+onePiece-1))
		if err != nil {
			return err
		}
		if answer.StatusCode == http.StatusOK && at == 0 { // it does give out the whole
			defer answer.Body.Close()
			return to.take(answer.Body, answer.ContentLength)
		}
		if answer.StatusCode != http.StatusPartialContent {
			_ = answer.Body.Close()
			return statusError(answer.StatusCode)
		}
		_, end, _ := strings.Cut(answer.Header.Get("Content-Range"), "/")
		total, _ := strconv.ParseInt(end, 10, 64)
		if total > 0 {
			to.total = total
		}
		got, err := io.Copy(to, io.LimitReader(answer.Body, onePiece))
		_ = answer.Body.Close()
		if err != nil {
			return err
		}
		if at += got; got == 0 || at >= mostToFetch || total <= 0 && got < onePiece {
			return errors.New("the video ended too early")
		} else if total > 0 && at >= total {
			return nil
		}
	}
}

func reach(ctx context.Context, address, mime, part string) (*http.Response, error) {
	if !strings.HasPrefix(address, "https://") {
		return nil, errors.New("there is no address for it")
	}
	request, err := http.NewRequestWithContext(ctx, http.MethodGet, address, nil)
	if err != nil {
		return nil, err
	}
	kind, _, _ := strings.Cut(mime, "/")
	if kind != "image" && kind != "video" && kind != "audio" {
		kind = "empty"
	}
	for name, value := range map[string]string{
		"Accept": "*/*", "Sec-Fetch-Dest": kind, "Sec-Fetch-Mode": "no-cors", "Sec-Fetch-Site": "cross-site", "User-Agent": useragent.UserAgent, "Range": part,
	} {
		if value != "" {
			request.Header.Set(name, value)
		}
	}
	return loader.Do(request)
}

// ---- How far it has come ----

// Stopped is what File and a sending say when somebody has stopped them.
const Stopped = "Stopped"

// working begins something long that Cancel can end.
func (e *Engine) working(chat, id string, limit time.Duration) (context.Context, func()) {
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), limit)
	e.under.Store(chat+"/"+id, cancel)
	e.tellProgress(chat, id, -1)
	return ctx, func() {
		cancel()
		e.under.Delete(chat + "/" + id)
		e.tellProgress(chat, id, 100)
	}
}

// Cancel stops what is being sent or fetched.
func (e *Engine) Cancel(chat, id string) {
	if cancel, ok := e.under.Load(chat + "/" + id); ok {
		cancel.(context.CancelFunc)()
	}
}

// tellProgress says how much of a hundred is done. -1 is for something that has begun and whose end nobody knows, 100 for its end.
func (e *Engine) tellProgress(chat, id string, share int) {
	e.listener.Changed("progress", chat+"/"+id+" "+strconv.Itoa(share))
}

// counted is a file that tells how much of it was written, or read once it is sent.
type counted struct {
	*os.File
	total   int64 // 0 if nobody knows
	reading int   // counts what is read, from the time on when it was wound back so many times; 0 counts what is written
	wound   int
	done    int64
	last    int
	tell    func(share int)
}

func (c *counted) Write(data []byte) (int, error) {
	n, err := c.File.Write(data)
	if c.reading == 0 {
		c.count(n)
	}
	return n, err
}

func (c *counted) Read(data []byte) (int, error) {
	n, err := c.File.Read(data)
	if c.reading > 0 && c.wound >= c.reading {
		c.count(n)
	}
	return n, err
}

func (c *counted) Seek(to int64, from int) (int64, error) {
	if to == 0 && from == io.SeekStart {
		c.wound++
		c.done = 0
	}
	return c.File.Seek(to, from)
}

// ReadFrom and WriteTo of the file itself would go past the counting.
func (c *counted) ReadFrom(from io.Reader) (int64, error) {
	return io.Copy(struct{ io.Writer }{c}, from)
}

func (c *counted) WriteTo(to io.Writer) (int64, error) {
	return io.Copy(to, struct{ io.Reader }{c})
}

func (c *counted) count(n int) {
	c.done += int64(n)
	if c.total <= 0 || c.tell == nil {
		return
	}
	if share := int(min(c.done*100/c.total, 99)); share > c.last {
		c.last = share
		c.tell(share)
	}
}

func (c *counted) take(from io.Reader, size int64) error {
	if size > 0 {
		c.total = size
	}
	got, err := io.Copy(c, io.LimitReader(from, mostToFetch+1))
	if err == nil && got > mostToFetch {
		return errTooLarge // and not a file that was cut off
	}
	if err == nil && size > 0 && got < size {
		err = io.ErrUnexpectedEOF
	}
	return err
}

// anew forgets what was written.
func (c *counted) anew() error {
	c.done, c.last = 0, 0
	if err := c.File.Truncate(0); err != nil {
		return err
	}
	_, err := c.File.Seek(0, io.SeekStart)
	return err
}

// ---- Keeping ----

// keepCopy puts a file of the app among those of the engine. It is copied, because the app deletes its own.
func (e *Engine) keepCopy(from, to string) (int64, error) {
	if err := os.MkdirAll(e.pictures, 0o700); err != nil {
		return 0, err
	}
	source, err := os.Open(from)
	if err != nil {
		return 0, err
	}
	defer source.Close()
	copied, err := os.OpenFile(to+".part", os.O_WRONLY|os.O_CREATE|os.O_TRUNC, 0o600)
	if err != nil {
		return 0, err
	}
	size, err := io.Copy(copied, source)
	if closeErr := copied.Close(); err == nil {
		err = closeErr
	}
	if err == nil {
		err = os.Rename(to+".part", to)
	}
	if err != nil {
		_ = os.Remove(to + ".part")
	}
	return size, err
}

// keepGift takes over a file that the app has made for this. Where it can't be moved it is copied, and the app deletes its own as always.
func (e *Engine) keepGift(from, to string) (int64, error) {
	info, err := os.Stat(from)
	if err == nil {
		err = os.MkdirAll(e.pictures, 0o700)
	}
	if err != nil || os.Rename(from, to) != nil {
		return e.keepCopy(from, to)
	}
	return info.Size(), nil
}

const (
	keptFor  = 21 * 24 * time.Hour
	keptMost = 1500 << 20
)

// tidyPictures deletes what was fetched and not looked at for a while, and the oldest when it is too much. It can be fetched again.
// What was not sent yet exists nowhere else, and stays.
func (e *Engine) tidyPictures() {
	_ = os.RemoveAll(e.onceDir()) // left over where the app was closed while somebody looked
	files, _ := os.ReadDir(e.pictures)
	if len(files) == 0 {
		return
	}
	waiting := make(map[string]bool)
	if rows, err := e.store.db.Query(`SELECT chat, id FROM glassenger_messages WHERE state <> ?`, stateSent); err == nil {
		for rows.Next() {
			var chat, id string
			if rows.Scan(&chat, &id) == nil {
				waiting[filepath.Base(e.pictureFile(chat, id))] = true
			}
		}
		_ = rows.Close()
	}
	type kept struct {
		path string
		at   time.Time
		size int64
	}
	var all []kept
	var sum int64
	for _, file := range files {
		info, err := file.Info()
		name, _, _ := strings.Cut(file.Name(), ".")
		if err != nil || waiting[name] {
			continue
		}
		path := filepath.Join(e.pictures, file.Name())
		if age := time.Since(info.ModTime()); age > keptFor || age > 24*time.Hour && strings.HasSuffix(path, ".part") {
			_ = os.Remove(path)
			continue
		}
		all, sum = append(all, kept{path, info.ModTime(), info.Size()}), sum+info.Size()
	}
	slices.SortFunc(all, func(a, b kept) int { return a.at.Compare(b.at) })
	for _, one := range all {
		if sum <= keptMost {
			break
		}
		if os.Remove(one.path) == nil {
			sum -= one.size
		}
	}
}
