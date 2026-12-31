package engine

import (
	"errors"
	"fmt"
	"slices"
	"strconv"
	"strings"
	"time"

	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// The encrypted connection tells that somebody calls, and how a call ended. The call itself runs on Facebook's own page.

const longestRing = 50 * time.Second // what is older has long stopped ringing

// callWord names the chat of a call, when it happened by the clock of the phone, and the call itself. The word about the end of one call may
// come when the next one with the same person rings already, and is not to end that.
func callWord(chat int64, call string, at time.Time) string {
	return fmt.Sprintf("%d %d %s", chat, max(0, at.UnixMilli()), call)
}

// ahead is how far Facebook's clock is before that of the phone. The encrypted line hears the time when it comes up, and the library shows it
// only as the milliseconds of a week that begins three days early.
func ahead(session string, phone time.Time) time.Duration {
	const week = 7 * 24 * time.Hour
	at, err := strconv.ParseInt(session, 10, 64)
	if err != nil {
		return 0
	}
	off := time.Duration(at-phone.Add(3*24*time.Hour).UnixMilli()%week.Milliseconds()) * time.Millisecond
	if off > week/2 {
		off -= week
	} else if off < -week/2 {
		off += week
	}
	return off
}

// clock is how far Facebook's clock is before that of the phone, or nothing where that is too much to be true: at an hour the phone would trust no
// page any more, and the library does not say when it was told no time at all.
func (e *Engine) clock() time.Duration {
	e.lock.Lock()
	secret := e.secret
	e.lock.Unlock()
	if secret == nil {
		return 0
	}
	if off := ahead(secret.DangerousInternals().GetUnifiedSessionID(), time.Now()); off.Abs() < time.Hour {
		return off
	}
	return 0
}

// rung is a call that was heard of, and when Facebook last said something about it.
type rung struct {
	call string
	at   time.Time
}

// heardOf remembers what was said about a call at that time, and tells whether it is old news. What was not confirmed in time is delivered once
// more, and nobody wants to be rung again by a call that they have turned down. The name alone does not decide: should Facebook ever use one
// again, a call would never ring.
func (e *Engine) heardOf(call string, at time.Time) bool {
	if call == "" {
		return false
	}
	e.lock.Lock()
	defer e.lock.Unlock()
	if i := slices.IndexFunc(e.calls, func(one rung) bool { return one.call == call }); i >= 0 {
		if !at.After(e.calls[i].at) {
			return true
		}
		e.calls = slices.Delete(e.calls, i, i+1)
	}
	e.calls = append(e.calls, rung{call, at})
	if len(e.calls) > 50 {
		e.calls = slices.Delete(e.calls, 0, 1)
	}
	return false
}

// kindOfCall is what the log may hold of a kind of news that is not known here.
func kindOfCall(kind string) string {
	if len(kind) == 0 || len(kind) > 24 || strings.Trim(kind, "abcdefghijklmnopqrstuvwxyz_") != "" {
		return "of no known form"
	}
	return kind
}

// takeCall rings for a call from one person, tells how a call goes on, and writes down in the chat how each one ended.
func (e *Engine) takeCall(news *events.FBCallEvent) bool {
	chat, caller := number(news.Chat.User), number(news.Actor.User)
	video := news.CallType != "voice"
	group := news.Chat.Server == waTypes.GroupServer
	if chat == 0 {
		return true
	}
	call := firstOf(news.ParentID, news.ID)
	at := news.Timestamp.Add(-e.clock())
	switch news.EventType {
	case "started":
		// Either clock may say that it is new: a ring too many is better than a call that nobody hears.
		if group || min(time.Since(at), time.Since(news.Timestamp)) >= longestRing || e.heardOf(call, news.Timestamp) {
			return true
		}
		what := "ring voice"
		if caller == e.store.self.Load() { // from here, or from another device
			what = "ring mine"
		} else if video {
			what = "ring video"
		}
		if caller != e.store.self.Load() {
			e.log.Info().Msg("Somebody calls: " + makings(news))
		}
		word := callWord(chat, call, at)
		if caller != e.store.self.Load() {
			word += wayIn(news.ServerInfoData)
		}
		e.listener.Changed(what, word)
		return true
	case "ended":
		e.heardOf(call, news.Timestamp)
		e.listener.Changed("ring over", callWord(chat, call, at))
	case "missed":
		e.heardOf(call, news.Timestamp)
		e.listener.Changed("ring missed", callWord(chat, call, at))
	default: // maybe that somebody answered on another device: the library knows of no word for it
		e.log.Info().Str("kind", kindOfCall(news.EventType)).Msg("News of a call that Orbit does not know")
		return true
	}
	words := callName(video, news.EventType == "missed" && caller != e.store.self.Load())
	if news.EventType == "missed" && caller == e.store.self.Load() {
		words += "\nNo answer"
	} else if news.EventType == "ended" && news.Duration > 0 {
		words += "\n" + length(news.Duration)
	}
	kind := table.ENCRYPTED_OVER_WA_ONE_TO_ONE
	if group {
		kind = table.ENCRYPTED_OVER_WA_GROUP
	}
	when := news.Timestamp
	if when.Before(time.UnixMilli(1)) {
		when = time.Now()
	}
	e.writing.Lock()
	err := e.store.putForGood(message{Chat: chat, ID: "call:" + call, Sender: caller, TS: when.UnixMilli(), Kind: kindCall, Text: words}, kind)
	e.writing.Unlock()
	if errors.Is(err, errNotTheirs) {
		return true // it is written down already, in the name of the other one
	} else if err != nil {
		e.log.Err(err).Msg("Could not store a call")
		return false
	}
	e.listener.Changed("messages", strconv.FormatInt(chat, 10))
	e.listener.Changed("chats", "")
	return true
}

func length(d time.Duration) string {
	seconds := int(d.Seconds())
	if seconds >= 3600 {
		return fmt.Sprintf("%d:%02d:%02d", seconds/3600, seconds/60%60, seconds%60)
	}
	return fmt.Sprintf("%d:%02d", seconds/60, seconds%60)
}
