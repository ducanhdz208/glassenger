package engine

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"strings"
	"sync/atomic"
	"time"

	"go.mau.fi/util/exhttp"
	"go.mau.fi/whatsmeow"
	waTypes "go.mau.fi/whatsmeow/types"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/cookies"
	"go.mau.fi/mautrix-meta/pkg/messagix/dgw"
	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// The two lines to Facebook: one for the list and the normal chats, one for the encrypted chats. A phone changes its network and sleeps
// all day, and a line that was cut that way looks alive for minutes: nothing comes in and nothing goes out. So whoever has a reason to
// doubt a line asks it for a sign of life, and does not wait until the libraries notice.

func init() {
	// The library asks an encrypted line for a sign of life every half a minute, but forgives it three minutes of silence.
	whatsmeow.KeepAliveMaxFailTime = 15 * time.Second
	// After a long time without network it would look only every five minutes.
	messagix.MaxConnectBackoff = time.Minute
}

const (
	signOfLife  = 5 * time.Second  // for how long a line may keep silent when it is asked
	nudgeEvery  = 2 * time.Second  // a phone that finds a network says so several times
	resumeLimit = 15 * time.Second // for beginning where the last connection ended
)

// secretPauses lie between two tries to bring the encrypted line back after Facebook has closed it. The last one is for all that follow:
// whoever goes on knocking gets locked out. Opening the app or sending something is a try as well.
var secretPauses = []time.Duration{2 * time.Second, 10 * time.Second, 30 * time.Second, 2 * time.Minute, 10 * time.Minute, time.Hour}

// steady is how long an encrypted line has to hold until the next trouble counts as the first again.
const steady = 2 * time.Minute

// ForceReconnect replaces both lines at once, after Doze or when the phone has another network. What was missed comes over the new ones.
func (e *Engine) ForceReconnect() {
	e.lock.Lock()
	client, secret, live, state, soon := e.client, e.secret, e.live, e.now.State, time.Since(e.nudged) < nudgeEvery
	refused := state == StateLogin || state == StateCheck || state == StateOff
	if !refused && !soon {
		e.nudged = time.Now()
	}
	e.lock.Unlock()
	if refused || soon {
		return
	}
	carrier.CloseIdleConnections() // they belong to the network from before
	select {
	case e.hurry <- struct{}{}: // whoever waits for the next try
	default:
	}
	if client != nil && live != nil {
		go e.guard("reconnect", func() {
			if client.IsConnected() {
				client.ForceReconnect()
			} else { // it waits for its next try, which may be a minute away
				_ = client.Connect(live)
			}
		})
	}
	if secret != nil {
		go e.guard("secret reconnect", func() { e.redial(secret) })
	}
}

// Check asks both lines for a sign of life. The app does so now and then while the phone sleeps, when no clock of the engine runs.
func (e *Engine) Check() {
	e.lock.Lock()
	client, live := e.client, e.live
	e.lock.Unlock()
	if client == nil || live == nil {
		return
	}
	e.ensureSecret(live, client)
	go e.guard("presence", func() { e.sayPresent(live, client) })
}

// redial replaces the encrypted line, whether it is there or not.
func (e *Engine) redial(secret *whatsmeow.Client) {
	e.lock.Lock()
	ours := e.secret == secret && !e.barred && time.Since(e.redialed) > nudgeEvery
	if ours {
		e.redialed = time.Now()
	}
	e.lock.Unlock()
	if !ours {
		return
	}
	if secret.IsConnected() {
		secret.ResetConnection()
	} else if err := secret.Connect(); err != nil && !errors.Is(err, whatsmeow.ErrAlreadyConnected) {
		e.log.Err(err).Msg("Could not reconnect encrypted chats")
	}
}

// probe asks the encrypted line for a sign of life, and replaces it if there is none.
func (e *Engine) probe(ctx context.Context, secret *whatsmeow.Client) {
	if !secret.IsConnected() {
		e.redial(secret)
		return
	} else if !secret.IsLoggedIn() {
		return // it is just being made
	}
	short, cancel := context.WithTimeout(ctx, signOfLife)
	defer cancel()
	if alive, _ := secret.DangerousInternals().SendKeepAlive(short); !alive && ctx.Err() == nil {
		e.log.Warn().Msg("The encrypted line was dead")
		e.redial(secret)
	}
}

// silent is true for an error that says that nothing came back, which is no refusal.
func silent(err error) bool {
	return errors.Is(err, dgw.ErrAckTimeout) || errors.Is(err, dgw.ErrReceiveTimeout) || errors.Is(err, dgw.ErrSocketNotOpen) || errors.Is(err, dgw.ErrClosedBeforeTimeout) ||
		errors.Is(err, whatsmeow.ErrMessageTimedOut) || errors.Is(err, whatsmeow.ErrIQTimedOut) || errors.Is(err, whatsmeow.ErrNotConnected) ||
		errors.Is(err, context.DeadlineExceeded) || exhttp.IsNetworkError(err)
}

// clientUp waits until the first line can carry something, for as long as ctx allows. It is nil when that is not going to happen.
func (e *Engine) clientUp(ctx context.Context) *messagix.Client {
	for ctx.Err() == nil {
		e.lock.Lock()
		client, state := e.client, e.now.State
		e.lock.Unlock()
		if hopeless(state) {
			return nil
		}
		if client != nil && client.WaitUntilCanSendMessages(ctx, 2*time.Second) == nil {
			return client
		}
		pause(ctx, 100*time.Millisecond)
	}
	return nil
}

// secretUp does the same for the encrypted line.
func (e *Engine) secretUp(ctx context.Context) *whatsmeow.Client {
	e.lock.Lock()
	client, secret, live := e.client, e.secret, e.live
	e.lock.Unlock()
	if client != nil && secret == nil && live != nil {
		go e.guard("encryption", func() { e.connectSecret(live, client) })
	}
	for ctx.Err() == nil {
		e.lock.Lock()
		secret, state, barred := e.secret, e.now.State, e.barred
		e.lock.Unlock()
		if hopeless(state) || barred {
			return nil
		}
		if secret != nil && secret.WaitForConnection(2*time.Second) {
			return secret
		}
		pause(ctx, 100*time.Millisecond)
	}
	return nil
}

// waitClient and waitSecret are for what somebody waits for in front of the phone.
func (e *Engine) waitClient(ctx context.Context, limit time.Duration) *messagix.Client {
	short, cancel := context.WithTimeout(ctx, limit)
	defer cancel()
	return e.clientUp(short)
}

func (e *Engine) waitSecret(ctx context.Context, limit time.Duration) *whatsmeow.Client {
	short, cancel := context.WithTimeout(ctx, limit)
	defer cancel()
	return e.secretUp(short)
}

func hopeless(state string) bool {
	return state == StateLogin || state == StateCheck || state == StateError || state == StateOff
}

func pause(ctx context.Context, long time.Duration) {
	select {
	case <-ctx.Done():
	case <-time.After(long):
	}
}

// ---- Beginning where the last connection ended ----

// Loading Messenger's page takes some seconds, and only then the lines can be made. Everything they need stays good for a day, together
// with how far the news were read. So the page is only loaded when that is missing, too old or refused.
const lineNote = "line"

// errNoNetwork means that it can't be told whether what was kept is still good.
var errNoNetwork = errors.New("no network")

// loginMark tells one login from another, without giving it away.
func loginMark(jar *cookies.Cookies) string {
	sum := sha256.Sum256([]byte(jar.Get(cookies.FBCookieCUser) + " " + jar.Get(cookies.FBCookieXS)))
	return hex.EncodeToString(sum[:8])
}

// keepLine writes down where the connection is, at most once a minute unless it is the last chance.
func (e *Engine) keepLine(client *messagix.Client, last bool) {
	e.lock.Lock()
	jar, due := e.jar, last || time.Since(e.lineKept) > time.Minute
	if due {
		e.lineKept = time.Now()
	}
	e.lock.Unlock()
	if !due || jar == nil {
		return
	}
	if state, err := client.DumpState(); err == nil && state != nil {
		_ = e.store.setNote(lineNote, loginMark(jar)+" "+string(state))
	}
}

func (e *Engine) forgetLine() { _ = e.store.setNote(lineNote, "") }

// keptLine is what keepLine has written for this login, or nil.
func (e *Engine) keptLine(jar *cookies.Cookies) json.RawMessage {
	mark, state, _ := strings.Cut(e.store.note(lineNote), " ")
	if state == "" || mark != loginMark(jar) {
		return nil
	}
	return json.RawMessage(state)
}

// resume begins where the last connection ended. It is false when the page has to be loaded after all.
func (e *Engine) resume(ctx context.Context, jar *cookies.Cookies) (bool, error) {
	state := e.keptLine(jar)
	if state == nil {
		return false, nil
	}
	client := e.newClient(jar)
	if err := client.LoadState(state); err != nil {
		e.forgetLine()
		return false, nil
	}
	me, err := client.GetCurrentAccount()
	if err != nil || me.GetFBID() == 0 || me.GetFBID() != e.store.self.Load() {
		e.forgetLine()
		return false, nil
	}
	trial, cancel := context.WithCancel(ctx)
	went := make(chan error, 1)
	tell := func(err error) {
		select {
		case went <- err:
		default:
		}
	}
	var up atomic.Bool
	client.SetEventHandler(func(_ context.Context, event any) {
		switch news := event.(type) {
		case *messagix.ConnectedEvent, *messagix.ReconnectedEvent:
			up.Store(true)
			tell(nil)
		case *messagix.TransientDisconnectEvent:
			if !up.Load() {
				tell(news.Err)
				return
			}
		case *messagix.PermanentErrorEvent:
			if !up.Load() {
				tell(news.Err)
				return
			}
		}
		e.guard("event", func() { e.handle(trial, client, event) })
	})
	e.lock.Lock()
	if ctx.Err() != nil {
		e.lock.Unlock()
		cancel()
		return true, nil
	}
	e.client = client
	e.lock.Unlock()
	go e.guard("encryption", func() { e.connectSecret(trial, client) }) // most messages come there, so it does not wait for the other one
	err = client.Connect(trial)
	if err == nil {
		select {
		case err = <-went:
		case <-time.After(resumeLimit):
			err = errors.New("no answer")
		case <-ctx.Done():
			cancel()
			return true, nil
		}
	}
	if err == nil {
		context.AfterFunc(ctx, cancel)
		return true, nil
	}
	e.log.Warn().Err(err).Msg("Could not go on where the last connection ended")
	cancel()
	client.SetEventHandler(nil)
	e.lock.Lock()
	var secret *whatsmeow.Client
	if e.client == client { // and not the one of a later start
		secret = e.secret
		e.client, e.secret, e.live, e.unwatch, e.secretSince = nil, nil, nil, nil, time.Time{}
	}
	e.lock.Unlock()
	client.Disconnect()
	secret.Disconnect()
	if ctx.Err() != nil {
		return true, nil
	}
	if exhttp.IsNetworkError(err) {
		return false, errNoNetwork
	}
	e.forgetLine()
	return false, nil
}

// ---- What the page said ----

// pageSettings are what Messenger's page had to say about its connections.
type pageSettings struct {
	where, device string
	visible       bool
	// announced tells that Facebook only says that something is new in a normal chat, and not what.
	announced bool
}

// settingsOf reads them once for each connection: they are among several hundred others.
func (e *Engine) settingsOf(client *messagix.Client) pageSettings {
	e.lock.Lock()
	known, of := e.settings, e.settingsFor
	e.lock.Unlock()
	if of == client && client != nil {
		return known
	}
	var page struct {
		Configs struct {
			MessengerOpenWrite bool
			BrowserConfigTable struct {
				MqttWebConfig struct {
					Endpoint       string `json:"endpoint"`
					ChatVisibility bool   `json:"chatVisibility"`
				}
				MqttWebDeviceID struct {
					ClientID string `json:"clientID"`
				}
			}
		}
	}
	state, err := client.DumpState()
	if err != nil || state == nil || json.Unmarshal(state, &page) != nil {
		return pageSettings{visible: true}
	}
	table := page.Configs.BrowserConfigTable
	settings := pageSettings{
		where: table.MqttWebConfig.Endpoint, device: table.MqttWebDeviceID.ClientID, announced: page.Configs.MessengerOpenWrite,
		visible: table.MqttWebConfig.Endpoint == "" || table.MqttWebConfig.ChatVisibility,
	}
	e.lock.Lock()
	e.settings, e.settingsFor = settings, client
	e.lock.Unlock()
	if settings.announced {
		e.log.Info().Msg("Facebook only announces news of normal chats, they are fetched")
	}
	return settings
}

// ---- News that are only announced ----

const (
	fetchSoon  = 300 * time.Millisecond // several announcements come at once
	fetchEvery = 4 * time.Second
	fetchMost  = 5 // chats at a time
	fetchAgain = 2 // times, where the line broke
)

// announced fetches what Facebook has only announced. For some accounts it says that there is something new in the normal chats, but not
// what. The library then asks for everything after 3 to 30 seconds; this asks for the top of the list at once.
func (e *Engine) announced(ctx context.Context, client *messagix.Client, news *table.LSTable, changed int) {
	if changed > 0 || len(news.LSUpsertSequenceId) == 0 || !e.settingsOf(client).announced {
		return
	}
	e.fetchAnnounced(ctx, client.GetCursor(1))
}

func (e *Engine) fetchAnnounced(ctx context.Context, cursor string) {
	if !e.fetching.CompareAndSwap(false, true) {
		return
	}
	go e.guard("announced news", func() {
		pause(ctx, max(fetchSoon, fetchEvery-time.Since(time.UnixMilli(e.fetchedAt.Load()))))
		e.fetchedAt.Store(time.Now().UnixMilli())
		e.fetching.Store(false) // what is announced from now on may not be in the answer
		if ctx.Err() != nil {
			return
		}
		short, cancel := context.WithTimeout(ctx, 20*time.Second)
		defer cancel()
		answer, err := e.execute(short, &socket.FetchThreadsTask{ParentThreadKey: -1, ReferenceActivityTimestamp: 9999999999999, Cursor: cursor, SyncGroup: 1})
		if err != nil {
			e.log.Warn().Err(err).Msg("Could not fetch what was announced")
			// It is not announced again. A line that broke in this very moment is up again soon; a no from Facebook stays one.
			if silent(err) && e.fetchFailed.Add(1) <= fetchAgain {
				pause(ctx, fetchEvery)
				if ctx.Err() == nil {
					e.fetchAnnounced(ctx, cursor)
				}
			}
			return
		}
		e.fetchFailed.Store(0)
		e.expectMore(answer)
		e.lock.Lock()
		reading := e.reads
		e.lock.Unlock()
		some := 0
		for chat := range e.take(answer) {
			// The list only has the end of each chat. In one that is muted the rest can wait until somebody opens it.
			if (chat == reading || some < fetchMost && !e.store.isMuted(chat)) && (e.isBehind(chat) || e.hasHole(chat)) {
				some++
				go e.guard("announced chat", func() { e.bringUp(ctx, chat) })
			}
		}
	})
}

// ---- Before the first word ----

// warm asks for the devices of the people in an encrypted chat when it is opened. The first message has to be locked for each of them, and
// would otherwise wait for that.
func (e *Engine) warm(chat int64, kind table.ThreadType) {
	_, secret := e.clients()
	if !kind.IsWhatsApp() || secret == nil || !secret.IsLoggedIn() || e.store.isRequest(chat) {
		return
	}
	if of, done := e.warmed.Swap(chat, secret); done && of == secret {
		return
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 15*time.Second)
	defer cancel()
	people := []waTypes.JID{address(chat, kind), address(e.store.self.Load(), table.ENCRYPTED_OVER_WA_ONE_TO_ONE)}
	if kind == table.ENCRYPTED_OVER_WA_GROUP {
		group, err := secret.GetGroupInfo(ctx, address(chat, kind))
		if err != nil {
			return
		}
		people = nil
		for _, one := range group.Participants {
			people = append(people, one.JID)
		}
	}
	if _, err := secret.GetUserDevices(ctx, people); err != nil {
		e.warmed.Delete(chat)
	}
}
