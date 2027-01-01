package engine

import (
	"cmp"
	"context"
	"fmt"
	"maps"
	"slices"
	"strconv"
	"time"

	"github.com/google/uuid"
	"go.mau.fi/whatsmeow"
	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// Who is there. Facebook has a way of telling, which it may or may not use with this kind of connection. Besides,
// somebody who writes, types or reads is there at that moment. Nobody is ever shown as there without one of the two.

const longestStay = 5 * 60 * 1000 // how far ahead Facebook's word is trusted

func (a *applier) presence(news *table.LSTable) {
	now := time.Now().UnixMilli()
	seen := func(person, at int64) {
		if person != a.self && at > 0 {
			a.run(`UPDATE glassenger_people SET seen = max(seen, ?) WHERE id = ?`, min(at, now+longestStay), person)
		}
	}
	for _, p := range news.LSDeleteThenInsertContactPresence {
		at := milliseconds(p.LastActiveTimestampMs)
		if p.Status == 1 && milliseconds(p.ExpirationTimestampMs) > now {
			at = max(at, milliseconds(p.ExpirationTimestampMs))
		}
		seen(p.ContactId, at)
	}
	for _, r := range news.LSUpdateReadReceipt {
		seen(r.ContactId, r.ReadActionTimestampMs)
	}
	for _, t := range news.LSUpdateTypingIndicator {
		if t.IsTyping {
			seen(t.SenderId, now)
		}
	}
}

// milliseconds accepts seconds as well: Facebook uses both, whatever the name of a field says.
func milliseconds(at int64) int64 {
	if at > 0 && at < 100_000_000_000 {
		return at * 1000
	}
	return at
}

// appState looks and tells in one go, one after the other. Whoever opens the app and leaves it at once would otherwise stay active for the
// others, if the first word came last.
func (e *Engine) appState(tell func(task socket.Task) (*table.LSTable, error)) (table.AppState, *table.LSTable, error) {
	e.saying.Lock()
	defer e.saying.Unlock()
	state := table.FOREGROUND
	if e.isAway() {
		state = table.BACKGROUND
	}
	news, err := tell(&socket.ReportAppStateTask{AppState: state, RequestID: uuid.NewString()})
	return state, news, err
}

// sayPresent tells Facebook whether somebody is looking at the app, as its own page does, and asks by that who else is there.
func (e *Engine) sayPresent(ctx context.Context, client *messagix.Client) {
	state, news, err := e.appState(func(task socket.Task) (*table.LSTable, error) { return client.ExecuteTasks(ctx, task) })
	if err != nil {
		e.log.Err(err).Msg("Could not ask who is there")
		if silent(err) && ctx.Err() == nil { // the line is dead
			client.ForceReconnect()
		}
		return
	} else if state == table.BACKGROUND {
		return
	}
	e.log.Info().Msg(fmt.Sprintf("Asked who is there: %d people in the answer", len(news.LSDeleteThenInsertContactPresence)))
	e.take(news)
}

// notePresence writes down how Facebook tells about people, without who they are.
func (e *Engine) notePresence(news *table.LSTable) {
	if n := len(news.LSDeleteThenInsertContactPresence); n > 0 {
		one := news.LSDeleteThenInsertContactPresence[0]
		e.log.Info().Msg(fmt.Sprintf("Facebook told about %d people, the first with status %d", n, one.Status))
	}
}

type Typist struct {
	ID        string `json:"id"`
	Name      string `json:"name"`
	Called    string `json:"called,omitempty"` // as Chat.Called
	Picture   string `json:"picture"`
	Recording bool   `json:"recording,omitempty"` // speaking a voice message, which only encrypted chats tell
}

// typingLasts is how long somebody is taken to be at it when nothing more is heard. Messenger does not always say when one stops. The app
// waits as long for each person.
const typingLasts = 12 * time.Second

// writer is somebody who types in a chat.
type writer struct {
	since, until time.Time
	recording    bool
}

func (e *Engine) typing(news *table.LSTable) {
	for _, t := range news.LSUpdateTypingIndicator {
		if t.SenderId == e.store.self.Load() {
			continue
		}
		e.tellTyping(e.store.behind(t.ThreadKey), t.SenderId, t.IsTyping, false)
	}
}

// behind is the chat that Facebook means by a key.
func (s *archive) behind(key int64) int64 {
	chat := key
	_ = s.db.QueryRow(`SELECT chat FROM glassenger_keys WHERE fb_key = ?`, key).Scan(&chat)
	return chat
}

// haveSpoken ends the typing of those whose message has arrived.
func (e *Engine) haveSpoken(news *table.LSTable) {
	for _, m := range news.LSInsertMessage {
		e.lock.Lock()
		nobody := len(e.typists) == 0
		e.lock.Unlock()
		if nobody {
			return
		}
		e.tellTyping(e.store.behind(m.ThreadKey), m.SenderId, false, false)
	}
}

// tellTyping notes who types in a chat. Only the one who does can end it. The listener hears "typing" or "quiet" with "chat person".
func (e *Engine) tellTyping(chat, sender int64, on, recording bool) {
	e.lock.Lock()
	before, was := e.typists[chat][sender]
	now := time.Now()
	switch {
	case on:
		if e.typists == nil {
			e.typists = make(map[int64]map[int64]writer)
		}
		if e.typists[chat] == nil {
			e.typists[chat] = make(map[int64]writer)
		}
		if !was || now.After(before.until) {
			before.since = now
		}
		e.typists[chat][sender] = writer{before.since, now.Add(typingLasts), recording}
	case !was:
		e.lock.Unlock()
		return
	default:
		if delete(e.typists[chat], sender); len(e.typists[chat]) == 0 {
			delete(e.typists, chat)
		}
	}
	e.lock.Unlock()
	what := "quiet"
	if on {
		what = "typing"
	}
	e.listener.Changed(what, strconv.FormatInt(chat, 10)+" "+strconv.FormatInt(sender, 10))
}

// TypingWho tells as a JSON list who is typing in a chat, whoever began first in front.
func (e *Engine) TypingWho(chat string) string {
	id, now := number(chat), time.Now()
	e.lock.Lock()
	writing := make(map[int64]writer)
	for person, w := range e.typists[id] {
		if now.Before(w.until) {
			writing[person] = w
		} else {
			delete(e.typists[id], person)
		}
	}
	if len(e.typists[id]) == 0 {
		delete(e.typists, id)
	}
	e.lock.Unlock()
	people := slices.SortedFunc(maps.Keys(writing), func(a, b int64) int {
		return cmp.Or(writing[a].since.Compare(writing[b].since), cmp.Compare(a, b))
	})
	list := []Typist{}
	for _, person := range people {
		one := Typist{ID: strconv.FormatInt(person, 10), Recording: writing[person].recording}
		_ = e.store.db.QueryRow(`
			SELECT coalesce(nullif(m.nick, ''), nullif(p.first, ''), p.name, ''), coalesce(nullif(m.nick, ''), p.first, ''), coalesce(p.picture, '')
			FROM glassenger_people p LEFT JOIN glassenger_members m ON m.chat = ? AND m.person = p.id
			WHERE p.id = ?`, id, person).Scan(&one.Name, &one.Called, &one.Picture)
		list = append(list, one)
	}
	return toJSON(list)
}

// secretPresence takes what the encrypted connection tells about people.
func (e *Engine) secretPresence(event any) {
	seen := func(who waTypes.JID, at time.Time) {
		if number(who.User) == e.store.self.Load() || at.IsZero() {
			return
		}
		// Typing tells this every few seconds, and nobody sees a difference of less than a minute.
		e.writing.Lock()
		done, err := e.store.db.Exec(`UPDATE glassenger_people SET seen = ?1 WHERE id = ?2 AND seen < ?1 - 45000`, at.UnixMilli(), number(who.User))
		e.writing.Unlock()
		if err != nil {
			return
		} else if moved, _ := done.RowsAffected(); moved > 0 {
			e.listener.Changed("chats", "")
		}
	}
	switch news := event.(type) {
	case *events.ChatPresence:
		on := news.State == waTypes.ChatPresenceComposing
		sender := number(news.Sender.User)
		e.tellTyping(number(news.Chat.User), sender, on && sender != e.store.self.Load(), news.Media == waTypes.ChatPresenceMediaAudio)
		if on {
			seen(news.Sender, time.Now())
		}
	case *events.Receipt:
		e.secretRead(news)
		if news.Type == waTypes.ReceiptTypeRead {
			seen(news.Sender, news.Timestamp)
		}
	}
}

// greetLater greets without holding up the messages that wait behind the event.
func (e *Engine) greetLater(ctx context.Context, secret *whatsmeow.Client) {
	go e.guard("presence", func() { e.greet(ctx, secret) })
}

// greet makes the encrypted connection tell when somebody types, while the app is looked at.
func (e *Engine) greet(ctx context.Context, secret *whatsmeow.Client) {
	e.greeting.Lock() // as in appState
	defer e.greeting.Unlock()
	presence := waTypes.PresenceAvailable
	if e.isAway() {
		presence = waTypes.PresenceUnavailable
	}
	if err := secret.SendPresence(ctx, presence); err != nil {
		e.log.Warn().Err(err).Msg("Typing in encrypted chats will not be shown")
	}
}
