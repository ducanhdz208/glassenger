package engine

import (
	"errors"
	"fmt"
	"strconv"
	"time"

	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// The encrypted connection tells that somebody calls, and how a call ended. The call itself runs on Facebook's own page.

const longestRing = 50 * time.Second // what is older has long stopped ringing

// takeCall rings for a call from one person, and writes down in the chat how each call ended.
func (e *Engine) takeCall(news *events.FBCallEvent) bool {
	chat, caller := number(news.Chat.User), number(news.Actor.User)
	video := news.CallType != "voice"
	group := news.Chat.Server == waTypes.GroupServer
	if chat == 0 {
		return true
	}
	switch news.EventType {
	case "started":
		if !group && caller != e.store.self && time.Since(news.Timestamp) < longestRing {
			what := "ring voice"
			if video {
				what = "ring video"
			}
			e.log.Info().Msg("Somebody calls")
			e.listener.Changed(what, strconv.FormatInt(chat, 10))
		}
		return true
	case "ended", "missed":
		e.listener.Changed("ring over", strconv.FormatInt(chat, 10))
	default:
		return true
	}
	words := callName(video, news.EventType == "missed" && caller != e.store.self)
	if news.EventType == "missed" && caller == e.store.self {
		words += "\nNo answer"
	} else if news.EventType == "ended" && news.Duration > 0 {
		words += "\n" + length(news.Duration)
	}
	kind := table.ENCRYPTED_OVER_WA_ONE_TO_ONE
	if group {
		kind = table.ENCRYPTED_OVER_WA_GROUP
	}
	at := news.Timestamp
	if at.Before(time.UnixMilli(1)) {
		at = time.Now()
	}
	e.writing.Lock()
	err := e.store.putMessage(message{Chat: chat, ID: "call:" + firstOf(news.ParentID, news.ID), Sender: caller, TS: at.UnixMilli(), Kind: kindCall, Text: words}, kind)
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
