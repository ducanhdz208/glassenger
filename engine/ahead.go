package engine

import (
	"context"
	"errors"
	"io"
	"net/http"
	"net/url"
	"strconv"
	"sync"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
	"go.mau.fi/mautrix-meta/pkg/messagix/useragent"
)

// Pictures, videos and files are uploaded beside each other, and only the messages that name them go out one after the other. Most of what a
// small file takes is waiting: for the connection, for Facebook to look at it, and for the message to be confirmed.

const (
	carryTakes = 30 * time.Minute // with all the pictures before, see inTurn

	// How many send beside each other. More would only share the same line, and the first would arrive later. In encrypted chats it is known when
	// the last byte has left, and the next one begins right then, while the one before still waits for its answer. In open chats it is not.
	atOnceSecret, atOnceOpen = 1, 2
)

// load is something on its way to Facebook, and then what Facebook calls it: a number in an open chat, and in an encrypted one what the
// message says about it.
type load struct {
	ctx     context.Context
	end     func()
	done    chan struct{}
	number  int64
	content *waConsumerApplication.ConsumerApplication_Content
	err     error
}

// lifting is a way to upload what a message carries.
type lifting func(ctx context.Context, m message) (int64, *waConsumerApplication.ConsumerApplication_Content, error)

// wait gives what became of it.
func (l *load) wait() error {
	select {
	case <-l.done:
		return l.err
	case <-l.ctx.Done():
		return l.ctx.Err()
	}
}

// carries tells whether there is something to upload for a message.
func carries(m message, kind table.ThreadType) bool {
	return m.Kind != kindText && m.Kind != kindPlace && (kind.IsWhatsApp() || m.source == "" && stickerNumber(m) == 0)
}

// allowed is how long something may take on a slow line, from when it is its turn.
func (e *Engine) allowed(m message) time.Duration {
	if e.patience > 0 {
		return e.patience
	}
	return 3*time.Minute + time.Duration(m.Size/40_000)*time.Second
}

// uploadAhead begins to upload what these messages carry. The first ones go first.
func (e *Engine) uploadAhead(all []message, kind table.ThreadType) {
	places := e.places(kind)
	var before chan struct{} // so that they take their places in order
	for i := range all {
		if !carries(all[i], kind) || all[i].load != nil {
			continue
		}
		m := all[i]
		one := &load{done: make(chan struct{})}
		one.ctx, one.end = e.working(strconv.FormatInt(m.Chat, 10), m.ID, carryTakes)
		all[i].load = one
		after, placed := before, make(chan struct{})
		before = placed
		go e.guard("uploading", func() {
			defer close(one.done)
			if after != nil {
				<-after
			}
			select {
			case places <- struct{}{}:
				close(placed)
			case <-one.ctx.Done():
				close(placed)
				one.err = one.ctx.Err()
				return
			}
			leave := sync.OnceFunc(func() { <-places })
			defer leave()
			one.err = context.Canceled // should it end halfway
			// Its own time begins here: on a slow line the last of many has waited long by now.
			ctx, cancel := context.WithTimeout(context.WithValue(one.ctx, allSent{}, leave), e.allowed(m))
			defer cancel()
			begun := time.Now()
			if one.number, one.content, one.err = e.upload(ctx, m, kind); one.err == nil {
				e.pace.lifted(m.Size, time.Since(begun))
			}
		})
	}
}

func (e *Engine) places(kind table.ThreadType) chan struct{} {
	e.lock.Lock()
	defer e.lock.Unlock()
	if e.liftsSecret == nil {
		e.liftsSecret, e.liftsOpen = make(chan struct{}, atOnceSecret), make(chan struct{}, atOnceOpen)
	}
	if kind.IsWhatsApp() {
		return e.liftsSecret
	}
	return e.liftsOpen
}

// upload gives what a message carries to Facebook, as soon as there is a connection.
func (e *Engine) upload(ctx context.Context, m message, kind table.ThreadType) (number int64, content *waConsumerApplication.ConsumerApplication_Content, err error) {
	if e.lift != nil {
		return e.lift(ctx, m)
	}
	if kind.IsWhatsApp() {
		secret := e.secretUp(ctx)
		if secret == nil {
			return 0, nil, errNoSecretLine
		}
		content, err = e.uploadSecret(ctx, secret, m)
		// The network went away under it. Nothing has been said yet, so it can go once more, and is not refused.
		if lost := (*url.Error)(nil); errors.As(err, &lost) && ctx.Err() == nil {
			carrier.CloseIdleConnections()
			pause(ctx, time.Second)
			if secret = e.secretUp(ctx); secret != nil {
				content, err = e.uploadSecret(ctx, secret, m)
			}
		}
		return
	}
	client := e.clientUp(ctx)
	if client == nil {
		return 0, nil, errNotConnected
	}
	number, err = e.uploadOpen(ctx, client, m)
	return
}

// ---- The connection for files ----

// carrier fetches and uploads files. A phone changes its network all the time, and what then hangs on the old one is noticed after seconds
// and not after minutes.
var carrier = newCarrier(http.DefaultTransport.(*http.Transport).Clone())

func newCarrier(transport *http.Transport) *http.Client {
	return &http.Client{Transport: watching{sturdy(transport)}, CheckRedirect: staysSealed}
}

// staysSealed follows a server that sends on to another address, but never to one where others could read along or change what comes.
func staysSealed(request *http.Request, before []*http.Request) error {
	if request.URL.Scheme != "https" || len(before) > 4 {
		return errors.New("sent on to a wrong place")
	}
	return nil
}

// allSent marks in a context what is to be done when the last byte of an upload has left.
type allSent struct{}

type watching struct{ *http.Transport }

func (w watching) RoundTrip(request *http.Request) (*http.Response, error) {
	if done, ok := request.Context().Value(allSent{}).(func()); ok && request.Body != nil {
		request = request.Clone(request.Context())
		request.Body = &lastByte{request.Body, done}
	}
	answer, err := w.Transport.RoundTrip(request)
	if most, ok := request.Context().Value(atMost{}).(int64); ok && err == nil {
		body := &capped{answer.Body, most}
		if answer.ContentLength > most { // it says itself that it is too much
			body.left = -1
		}
		answer.Body = body
	}
	return answer, err
}

// atMost marks in a context how many bytes an answer may bring. The library reads a whole answer into the memory, whatever its size.
type atMost struct{}

// capped counts what really comes, and ends with errTooLarge where that is more than allowed.
type capped struct {
	io.ReadCloser
	left int64
}

func (c *capped) Read(data []byte) (int, error) {
	if c.left < 0 {
		return 0, errTooLarge
	}
	if int64(len(data))-1 > c.left {
		data = data[:c.left+1] // one more tells that it does not end there
	}
	n, err := c.ReadCloser.Read(data)
	if c.left -= int64(n); c.left < 0 {
		return 0, errTooLarge
	}
	return n, err
}

var errTooLarge = tooLarge{}

type tooLarge struct{}

func (tooLarge) Error() string { return "the file is too large" }

// Is lets the library give up at once, as for what was called off. It would ask the next server for the same otherwise.
func (tooLarge) Is(target error) bool { return target == context.Canceled }

type lastByte struct {
	io.ReadCloser
	done func()
}

func (l *lastByte) Read(data []byte) (int, error) {
	n, err := l.ReadCloser.Read(data)
	if err != nil {
		l.done()
	}
	return n, err
}

func sturdy(transport *http.Transport) *http.Transport {
	transport.HTTP2 = &http.HTTP2Config{SendPingTimeout: 6 * time.Second, PingTimeout: 5 * time.Second}
	transport.MaxIdleConnsPerHost = 6
	return transport
}

const warmFor = 50 * time.Second // the server closes a line on which nothing happens

// WarmUpload is called when somebody chooses pictures: by the time they are sent, the connection for them stands. Nothing of them goes out.
func (e *Engine) WarmUpload(chat string) {
	go e.guard("warm upload", func() {
		kind, _ := e.store.chatType(number(chat))
		_, secret := e.clients()
		if !kind.IsWhatsApp() || secret == nil || !secret.IsLoggedIn() {
			return
		}
		e.lock.Lock()
		soon := time.Since(e.uploadWarm) < warmFor
		if !soon {
			e.uploadWarm = time.Now()
		}
		e.lock.Unlock()
		if soon {
			return
		}
		ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 15*time.Second)
		defer cancel()
		if err := greetUpload(ctx, secret); err != nil {
			e.lock.Lock()
			e.uploadWarm = time.Time{}
			e.lock.Unlock()
		}
	})
}

// greetUpload asks where files go, which takes one question and is remembered, and opens the connection to there.
func greetUpload(ctx context.Context, secret *whatsmeow.Client) error {
	where, err := secret.DangerousInternals().RefreshMediaConn(ctx, false)
	if err != nil || len(where.Hosts) == 0 {
		return err
	}
	request, err := http.NewRequestWithContext(ctx, http.MethodGet, "https://"+where.Hosts[len(where.Hosts)-1].Hostname+"/", nil) // the one that the library takes
	if err != nil {
		return err
	}
	request.Header.Set("User-Agent", useragent.UserAgent)
	answer, err := carrier.Do(request)
	if err != nil {
		return err
	}
	defer answer.Body.Close()
	_, err = io.Copy(io.Discard, io.LimitReader(answer.Body, 1<<16))
	return err
}

// ---- Pictures that are there before the chat is opened ----

const mostAhead = 6_000_000 // larger ones are fetched when somebody looks

// SetRoomy says whether the network costs nothing. Only then pictures are fetched before anybody looks at them.
func (e *Engine) SetRoomy(yes bool) { e.roomy.Store(yes) }

// fetchAhead gets the picture of a message that has just come in. Never for people who still ask to be let in: they must not make the
// phone load anything.
func (e *Engine) fetchAhead(m message) {
	if !e.roomy.Load() || m.Media == nil || m.Past || m.Sender == e.store.self.Load() || !m.Media.isPicture() || m.Media.Size > mostAhead || e.store.isRequest(m.Chat) {
		return
	}
	go e.guard("picture ahead", func() { _, _ = e.Media(strconv.FormatInt(m.Chat, 10), m.ID) })
}

// sayAt gives every message that is written here a time of its own, so that they stand in the order in which they were made.
func (e *Engine) sayAt(count int) int64 {
	e.lock.Lock()
	defer e.lock.Unlock()
	at := max(time.Now().UnixMilli(), e.saidAt+1)
	e.saidAt = at + int64(max(count, 1)) - 1
	return at
}
