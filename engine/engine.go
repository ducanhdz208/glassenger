// Package engine is Glassenger's connection to Messenger. It keeps everything in a database of its own and
// tells the app when something changed; the app then reads what it wants to show.
//
// Copyright (C) 2026 Duc Anh Truong. Licensed under the GNU AGPL, version 3 or later.
// It is built on mautrix-meta and whatsmeow by Tulir Asokan and contributors.
package engine

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"math/rand/v2"
	"os"
	"path/filepath"
	"runtime/debug"
	"strconv"
	"strings"
	"sync"
	"sync/atomic"
	"time"

	"github.com/coder/websocket"
	"github.com/rs/zerolog"
	"go.mau.fi/util/exhttp"
	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/store/sqlstore"
	waTypes "go.mau.fi/whatsmeow/types"
	waLog "go.mau.fi/whatsmeow/util/log"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/cookies"
	"go.mau.fi/mautrix-meta/pkg/messagix/dgw"
	"go.mau.fi/mautrix-meta/pkg/messagix/httpclient"
	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
	"go.mau.fi/mautrix-meta/pkg/messagix/types"
)

// Listener hears that something changed: "chats", "messages" (with the chat), "typing" and "quiet" (with the chat and the person), "progress"
// (with the chat, the message and how much of a hundred is done), "people", "themes", "knocks" or "state".
// It is called from many threads and has to return quickly.
type Listener interface {
	Changed(what string, chat string)
}

// The states of the connection.
const (
	StateOff        = "off"
	StateConnecting = "connecting"
	StateOnline     = "online"
	StateOffline    = "offline" // no network; it goes on trying for a while
	StateLogin      = "login"   // Facebook wants a new login
	StateCheck      = "check"   // Facebook wants the person to pass a check on its website
	StateError      = "error"
)

type status struct {
	State     string `json:"state"`
	Detail    string `json:"detail"`
	URL       string `json:"url"`
	Encrypted bool   `json:"encrypted"` // whether the encrypted chats are connected as well
	Trouble   string `json:"trouble"`   // why they are not
	History   string `json:"history"`   // whether old encrypted messages can be read, see history.go
}

type Engine struct {
	listener Listener
	store    *archive
	devices  *sqlstore.Container
	log      zerolog.Logger
	lines    *journal

	lock      sync.Mutex // guards what follows
	stop      context.CancelFunc
	client    *messagix.Client
	secret    *whatsmeow.Client
	jar       *cookies.Cookies
	now       status
	newDevice bool // registering twice in one go would only annoy Facebook

	// See lines.go and secret.go.
	joining     sync.Mutex // one encrypted line at a time: with two, Facebook ends the first
	barred      bool       // Facebook has closed the encrypted line for good
	secretSince time.Time  // when the encrypted line came up, and how often it was closed since it last held for long
	calls       []rung     // that were heard of lately, so that none rings twice
	secretTries int
	nudged      time.Time
	redialed    time.Time
	lineKept    time.Time
	settings    pageSettings
	settingsFor *messagix.Client
	hurry       chan struct{} // whoever waits for the next try need not wait any longer
	fetching    atomic.Bool
	fetchFailed atomic.Int32
	fetchedAt   atomic.Int64
	bringing    map[int64]bool // the chats whose missing messages are being fetched, and whether something came in meanwhile, see bringUp
	warmed      sync.Map       // the encrypted chats whose first message need not wait, by the line that knows it
	pace        pace           // see pace.go

	// See ahead.go.
	liftsSecret, liftsOpen chan struct{} // the places for uploads
	lift                   lifting       // for tests
	patience               time.Duration // for tests
	uploadWarm             time.Time
	saidAt                 int64 // the time of the latest message that was written here
	roomy                  atomic.Bool

	hidden     bool            // the person does not want to be seen as active, and then does not see others
	away       bool            // connected, but nobody is looking at the app, see here.go
	live       context.Context // of the connection that is online
	reads      int64           // the chat that was looked at last, and when
	readsSince time.Time
	unwatch    context.CancelFunc // ends the listening for who is there
	present    map[int64]bool     // who was there at the last look, and when that was, see here.go
	presentAt  time.Time
	lookedAt   time.Time                  // when it was last tried
	unwelcome  bool                       // Facebook refused to tell who is there
	typists    map[int64]map[int64]writer // chat -> who is typing there

	saying    sync.Mutex              // whether somebody looks at the app, see appState
	greeting  sync.Mutex              // the same on the encrypted line
	unlocking sync.Mutex              // one PIN at a time: Messenger counts the tries
	meeting   sync.Mutex              // see kindOf
	turns     map[int64]chan struct{} // of the last text that is on its way in each chat, see inTurn
	asking    sync.Mutex              // for the people above the chats, one round at a time
	themes    themeDesk               // see themes.go
	reading   sync.Mutex              // one page of the history at a time

	pictures  string   // the folder of opened pictures
	visited   sync.Map // when a community chat was last asked for
	caughtUp  sync.Map // when a chat was last checked for missed messages
	seenAgain sync.Map // the chats whose empty cards were looked at again
	lost      sync.Map // whose picture did not load
	cards     sync.Map // what the journal knows about the makings of cards
	opening   sync.Map // one lock for each of them
	askedFor  sync.Map // the messages that were read once more for a new address, and when
	pinAsked  sync.Map // the pinned messages that were fetched on their own, and when
	under     sync.Map // what is being sent or fetched, and how to stop it

	writing sync.Mutex // news are stored in the order in which they come

	cardsNoted atomic.Int32 // how many are in cards

	discreet atomic.Bool // others do not learn what was read, see SetReceipts
	indexed  atomic.Bool // the search has the words of every message, see search.go
	knocks   atomic.Int32
	toGo     *time.Timer // for the next message that disappears, see vanish
	finds    sync.Map    // stickers and GIFs that were found lately

	lookedInto sync.Map                                          // the encrypted groups whose people were asked for
	reached    sync.Map                                          // how far the lists beside the chats were read, see requests.go
	pretend    func(tasks []socket.Task) (*table.LSTable, error) // answers for Facebook in tests

	pretendGroups groupLine                // answers about encrypted groups in tests
	makeLine      func() *whatsmeow.Client // makes the encrypted line in tests

	askNow  chan struct{} // for who is there, before it is time again
	session int64         // the number by which Facebook knows the line for that
}

// Open prepares the database in dir. Nothing goes over the network before Start.
func Open(dir string, listener Listener) (*Engine, error) {
	s, err := openStore(dir)
	if err != nil {
		return nil, err
	}
	self, _ := strconv.ParseInt(s.note("self"), 10, 64)
	s.self.Store(self)
	lines := &journal{}
	log := zerolog.New(lines).Level(zerolog.InfoLevel)
	devices := keys(s.db, log)
	if err = devices.Upgrade(context.Background()); err != nil {
		s.shut()
		return nil, fmt.Errorf("could not prepare the keys: %w", err)
	}
	if err = s.tidyOnce(); err == nil {
		err = s.interrupted()
	}
	if err != nil {
		s.shut()
		return nil, err
	}
	e := &Engine{listener: listener, store: s, devices: devices, log: log, lines: lines, now: status{State: StateOff}, askNow: make(chan struct{}, 1), hurry: make(chan struct{}, 1), session: rand.Int64N(1 << 52)}
	e.now.History = e.historyState()
	e.pictures = filepath.Join(dir, "pictures")
	e.vanish()
	go e.tidyPictures()
	e.indexed.Store(s.note(indexNote) == "all")
	if !e.indexed.Load() {
		go e.guard("search index", func() { e.indexOld(context.Background(), 30*time.Millisecond) })
	}
	return e, nil
}

// keys is where the encrypted connection keeps its own.
func keys(db *sql.DB, log zerolog.Logger) *sqlstore.Container {
	return sqlstore.NewWithDB(db, "sqlite3", waLog.Zerolog(log))
}

// Start connects with the cookies of a login. It returns at once; State tells how it goes.
func (e *Engine) Start(cookieJSON string) error {
	jar := &cookies.Cookies{Platform: types.Facebook}
	var values map[cookies.MetaCookieName]string
	if err := json.Unmarshal([]byte(cookieJSON), &values); err != nil {
		return errors.New("unreadable cookies")
	}
	jar.UpdateValues(values)
	if missing := jar.GetMissingCookieNames(); len(missing) > 0 {
		return fmt.Errorf("the login is incomplete: %v", missing)
	}
	e.Stop()
	ctx, cancel := context.WithCancel(e.log.WithContext(context.Background()))
	e.lock.Lock()
	e.stop, e.jar, e.newDevice, e.unwelcome, e.barred, e.secretTries, e.secretSince = cancel, jar, false, false, false, 0, time.Time{}
	e.lock.Unlock()
	e.setState(func(s *status) { *s = status{State: StateConnecting, History: s.History} })
	go e.guard("connect", func() { e.connect(ctx, jar) })
	return nil
}

// Stop hangs up. What is stored stays.
func (e *Engine) Stop() {
	e.lock.Lock()
	stop, client, secret, live := e.stop, e.client, e.secret, e.live
	e.stop, e.client, e.secret, e.live, e.unwatch, e.typists = nil, nil, nil, nil, nil, nil
	if stop != nil {
		stop() // under the lock: whoever wants to begin a line looks there whether it was ended
	}
	e.lock.Unlock()
	if stop == nil {
		return
	}
	if client != nil {
		client.SetEventHandler(nil)
		client.Disconnect()
		if live != nil {
			e.keepLine(client, true)
		}
	}
	secret.Disconnect()
	e.warmed.Clear()
	e.setState(func(s *status) { *s = status{State: StateOff, History: s.History} })
}

// tries is how often an unreachable network is asked again. Answers from Facebook are never
// questioned: asking again and again after a refusal is what gets accounts locked.
const tries = 6

func (e *Engine) connect(ctx context.Context, jar *cookies.Cookies) {
	select {
	case <-e.hurry: // it was meant for the connection before this one
	default:
	}
	for attempt := 0; ; attempt++ {
		state, again := status{State: StateOffline}, true
		done, err := e.resume(ctx, jar)
		if done {
			return
		} else if err == nil {
			client := e.newClient(jar)
			me, first, wrong := client.LoadMessagesPage(ctx)
			if ctx.Err() != nil {
				return
			}
			if wrong == nil {
				e.online(ctx, client, me, first)
				return
			}
			e.log.Err(wrong).Msg("Could not load the inbox")
			state, again = verdict(wrong)
		}
		e.setState(func(s *status) { state.History = s.History; *s = state })
		if !again || attempt >= tries {
			return
		}
		select {
		case <-ctx.Done():
			return
		case <-e.hurry:
		case <-time.After(time.Duration(2<<attempt) * time.Second):
		}
	}
}

func (e *Engine) newClient(jar *cookies.Cookies) *messagix.Client {
	client := messagix.NewClient(jar, e.log.With().Str("part", "messenger").Logger(), &messagix.Config{ClientSettings: exhttp.SensibleClientSettings})
	client.GetHTTP().HTTP.CheckRedirect = wrapFacebookRedirect(client.GetHTTP().HTTP.CheckRedirect, jar)
	return client
}

// verdict tells what an error means for the person, and whether it makes sense to try again.
func verdict(err error) (result status, again bool) {
	var refused *types.ErrorResponse
	switch {
	case errors.Is(err, httpclient.ErrCheckpointRequired), errors.Is(err, httpclient.ErrChallengeRequired),
		errors.Is(err, httpclient.ErrConsentRequired), errors.Is(err, httpclient.ErrAccountSuspended):
		return status{State: StateCheck, URL: checkPage(httpclient.GetErrorRedirectURL(err))}, false
	case errors.Is(err, httpclient.ErrTokenInvalidated):
		return status{State: StateLogin}, false
	case errors.As(err, &refused):
		return status{State: StateError, Detail: fmt.Sprintf("Facebook said %d", refused.ErrorCode)}, false
	case exhttp.IsNetworkError(err), errors.Is(err, httpclient.ErrRequestFailed), errors.Is(err, httpclient.ErrResponseReadFailed),
		errors.Is(err, httpclient.ErrMaxRetriesReached):
		return status{State: StateOffline}, true
	}
	return status{State: StateError, Detail: plain(err)}, false
}

func (e *Engine) online(ctx context.Context, client *messagix.Client, me types.UserInfo, first *table.LSTable) {
	id := me.GetFBID()
	if known := e.store.note("self"); known != "" && known != strconv.FormatInt(id, 10) {
		e.setState(func(s *status) {
			*s = status{State: StateError, Detail: "This is another account. Log out of the first one before."}
		})
		return
	}
	e.store.self.Store(id)
	if err := e.store.setNote("self", strconv.FormatInt(id, 10)); err != nil {
		e.log.Err(err).Msg("Could not store the account")
	}
	picture, detour := sorted(me.GetAvatarURL())
	if _, err := e.store.db.Exec(`INSERT INTO glassenger_people (id, name, picture, detour) VALUES (?, ?, ?, ?) ON CONFLICT (id) DO UPDATE SET
		name = CASE WHEN excluded.name = '' THEN name ELSE excluded.name END,
		detour = CASE WHEN excluded.detour = '' THEN detour ELSE excluded.detour END,
		picture = CASE WHEN picture = '' THEN excluded.picture ELSE picture END`, id, me.GetName(), picture, detour); err != nil {
		e.log.Err(err).Msg("Could not store the name of the account")
	}
	if first != nil {
		e.take(first)
	}
	client.SetEventHandler(func(_ context.Context, event any) {
		e.guard("event", func() { e.handle(ctx, client, event) })
	})
	e.lock.Lock()
	if ctx.Err() != nil {
		e.lock.Unlock()
		return
	}
	e.client = client
	e.lock.Unlock()
	go e.guard("encryption", func() { e.connectSecret(ctx, client) }) // it needs only what the page has said
	if err := client.Connect(ctx); err != nil {
		e.setState(func(s *status) { *s = status{State: StateError, Detail: plain(err)} })
	}
}

func (e *Engine) handle(ctx context.Context, client *messagix.Client, event any) {
	switch news := event.(type) {
	case *table.LSTable:
		changed := e.take(news)
		e.typing(news)
		e.notePresence(news)
		e.keepRanges(news)
		client.PostHandlePublishResponse(news)
		e.keepLine(client, false)
		e.announced(ctx, client, news, len(changed))
	case *messagix.ConnectedEvent, *messagix.ReconnectedEvent:
		e.lock.Lock()
		first := e.live != ctx // later on it only comes back after a break
		if first {
			e.live, e.unwatch = ctx, nil
		}
		e.lock.Unlock()
		e.setState(func(s *status) { s.State, s.Detail = StateOnline, "" })
		e.ensureSecret(ctx, client)
		e.showUp()
		if !first {
			if e.settingsOf(client).announced { // whatever was announced during the break was announced to nobody
				e.fetchAnnounced(ctx, client.GetCursor(1))
			}
			return
		}
		go e.guard("line", func() {
			pause(ctx, 5*time.Second) // the first news are read by then
			if ctx.Err() == nil {
				e.keepLine(client, true)
				e.settingsOf(client)
			}
		})
		go e.guard("pictures", func() { e.fetchPictures(ctx, client) })
		go e.guard("more chats", func() { e.moreAtOnce(ctx) })
		go e.guard("themes", func() { e.themesAtOnce(ctx, client) })
	case *messagix.TransientDisconnectEvent:
		if ctx.Err() == nil {
			e.setState(func(s *status) { s.State = StateOffline })
		}
	case *messagix.PermanentErrorEvent:
		if websocket.CloseStatus(news.Err) == dgw.CloseStatusUnauthorized {
			e.forgetLine()
			e.setState(func(s *status) { s.State = StateLogin })
		} else {
			e.setState(func(s *status) { s.State, s.Detail = StateError, plain(news.Err) })
		}
	}
}

// take stores a table and spreads the word. It gives back the chats in which something changed.
func (e *Engine) take(news *table.LSTable) map[int64]bool {
	e.writing.Lock()
	changed, gone, themed, written, err := e.store.apply(news)
	e.writing.Unlock()
	if err != nil {
		e.log.Err(err).Msg("Could not store news")
		return nil
	} else if !written { // most answers only confirm something
		return nil
	}
	e.forgetFiles(gone)
	e.haveSpoken(news)
	for chat := range changed {
		e.listener.Changed("messages", strconv.FormatInt(chat, 10))
	}
	e.listener.Changed("chats", "")
	e.themeNews(themed)
	e.knock()
	// If the currently open chat bumped its activity (e.g. sent from another device) without delivering the message body yet, catch up automatically.
	e.lock.Lock()
	reading := e.reads
	e.lock.Unlock()
	if reading != 0 && changed[reading] {
		go e.guard("live catch up", func() {
			if !e.hasHole(reading) {
				time.Sleep(1500 * time.Millisecond)
			}
			e.bringUp(context.Background(), reading)
		})
	}
	return changed
}

// ensureSecret makes sure that there is an encrypted line, and that it is not dead.
func (e *Engine) ensureSecret(ctx context.Context, client *messagix.Client) {
	_, secret := e.clients()
	if secret == nil {
		go e.guard("encryption", func() { e.connectSecret(ctx, client) })
	} else {
		go e.guard("secret reconnect", func() { e.probe(ctx, secret) })
	}
}

// ---- What the app asks for ----

// State is the connection as JSON.
func (e *Engine) State() string {
	e.lock.Lock()
	defer e.lock.Unlock()
	return toJSON(e.now)
}

// Cookies are the login as it is now. Facebook renews parts of it from time to time.
func (e *Engine) Cookies() string {
	e.lock.Lock()
	defer e.lock.Unlock()
	if e.jar == nil {
		return ""
	}
	return toJSON(e.jar)
}

// Me tells as JSON whose account this is. The fields are empty before the first login.
func (e *Engine) Me() string {
	me := struct {
		ID      string `json:"id"`
		Name    string `json:"name"`
		Picture string `json:"picture"`
	}{ID: e.store.note("self")}
	_ = e.store.db.QueryRow(`SELECT name, picture FROM glassenger_people WHERE id = ?`, number(me.ID)).Scan(&me.Name, &me.Picture)
	return toJSON(me)
}

// Chats is the chat list as JSON, the latest first.
func (e *Engine) Chats() (string, error) {
	e.wearOff(time.Now())
	e.overdue()
	list, err := e.store.chats()
	if err == nil {
		err = e.showHere(list)
	}
	if err == nil {
		err = e.store.adorn(list)
	}
	return toJSON(list), err
}

// Messages is the end of a chat as JSON, the latest last.
func (e *Engine) Messages(chat string, limit int) (string, error) {
	list, err := e.store.messages(number(chat), limit)
	return toJSON(list), err
}

// SetZone tells how far the clock of the phone is from UTC, in seconds. Go can't find that out on Android, and the journal should
// show the same time as the phone.
func SetZone(seconds int) { time.Local = time.FixedZone("phone", seconds) }

// Log is a short technical journal without names or messages.
func (e *Engine) Log() string {
	var lines []string
	for _, name := range results { // these may have happened long before the oldest line
		if text := e.store.note(name); text != "" {
			lines = append(lines, "last "+name+": "+text)
		}
	}
	return strings.Join(append(lines, e.census(), e.pace.String(), e.lines.String()), "\n")
}

// results are kept over a restart, because each is only asked for now and then.
var results = []string{"row of people", "active status", "encrypted groups", "search for chats", "themes"}

func (e *Engine) result(name, text string) {
	e.log.Info().Msg(name + ": " + text)
	e.remember(name, text)
}

func (e *Engine) remember(name, text string) {
	_ = e.store.setNote(name, time.Now().Format("02.01. 15:04 ")+tidy(text))
}

// Forget logs out: this device at Facebook's encrypted chats, and everything stored on the phone.
func (e *Engine) Forget() error {
	e.lock.Lock()
	client, secret := e.client, e.secret
	e.lock.Unlock()
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 20*time.Second)
	defer cancel()
	if secret != nil && secret.IsConnected() {
		secret.RemoveEventHandlers()
		if err := secret.Logout(ctx); err != nil {
			e.log.Err(err).Msg("Could not sign off the encrypted device")
		}
	}
	if client != nil {
		if err := client.Facebook.Logout(ctx); err != nil {
			e.log.Err(err).Msg("Could not log out at Facebook")
		}
	}
	e.Stop()
	e.joining.Lock() // a line that was being made is done with it, and writes no more keys
	defer e.joining.Unlock()
	e.store.self.Store(0)
	_ = os.RemoveAll(e.pictures)
	e.writing.Lock()
	err := e.store.wipe()
	if err == nil {
		if left := e.store.scrub(); left != nil {
			e.log.Warn().Err(left).Msg("What was deleted may still be in the database file")
		}
	}
	e.writing.Unlock()
	e.devices = keys(e.store.db, e.log) // the old one remembers some of what it had read
	e.unremember()
	e.listener.Changed("chats", "")
	e.knock()
	return err
}

// unremember drops what is known of the account beside the database. What was asked for already would not be asked for again by the next login.
func (e *Engine) unremember() {
	e.under.Range(func(_, stop any) bool {
		stop.(context.CancelFunc)()
		return true
	})
	for _, known := range []*sync.Map{&e.visited, &e.caughtUp, &e.seenAgain, &e.lost, &e.askedFor, &e.pinAsked, &e.finds, &e.lookedInto, &e.reached,
		&e.warmed, &e.cards, &e.opening, &e.under} {
		known.Clear()
	}
	e.cardsNoted.Store(0)
	e.store.closeLock.Lock()
	e.store.close = closeness{}
	e.store.closeLock.Unlock()
	e.themes.lock.Lock()
	e.themes.changes = nil
	e.themes.lock.Unlock()
	e.lock.Lock()
	defer e.lock.Unlock()
	e.jar, e.present, e.typists, e.calls, e.turns, e.reads, e.readsSince = nil, nil, nil, nil, nil, 0, time.Time{}
	e.presentAt, e.lookedAt, e.settings, e.settingsFor = time.Time{}, time.Time{}, pageSettings{}, nil
	e.now.History = HistoryUnknown
}

// ---- Small parts ----

func (e *Engine) setState(change func(s *status)) {
	e.lock.Lock()
	change(&e.now)
	e.lock.Unlock()
	e.listener.Changed("state", "")
}

// guard keeps a mistake in one place from closing the whole app.
func (e *Engine) guard(what string, do func()) {
	defer func() {
		if problem := recover(); problem != nil {
			e.log.Error().Str("error", fmt.Sprint(problem)).Msg("Crash in " + what)
			e.lines.add(string(debug.Stack()))
			e.setState(func(s *status) { s.Detail = "Something went wrong in " + what })
		}
	}()
	do()
}

func (e *Engine) clients() (*messagix.Client, *whatsmeow.Client) {
	e.lock.Lock()
	defer e.lock.Unlock()
	return e.client, e.secret
}

func toJSON(value any) string {
	text, err := json.Marshal(value)
	if err != nil {
		return "null"
	}
	return string(text)
}

func number(text string) int64 {
	value, _ := strconv.ParseInt(text, 10, 64)
	return value
}

// address is where the messages of an encrypted chat go.
func address(chat int64, kind table.ThreadType) waTypes.JID {
	server := waTypes.MessengerServer
	if kind == table.ENCRYPTED_OVER_WA_GROUP {
		server = waTypes.GroupServer
	}
	return waTypes.JID{User: strconv.FormatInt(chat, 10), Server: server}
}
