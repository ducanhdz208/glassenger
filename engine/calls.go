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

// calledID begins the ID of what the connection itself writes down about a call. Messenger also sends a card, under an ID of its own.
const calledID = "call:"

// failedID begins that of a call from here of which Facebook never heard. No card belongs to it.
const failedID = calledID + "failed/"
const notOut = "Could not connect"

// callsByTime finds the calls among all that was said, for the list of them.
const callsByTime = `CREATE INDEX IF NOT EXISTS glassenger_calls ON glassenger_messages (ts) WHERE kind = '` + kindCall + `';`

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

// callsMuted is whether the calls of a chat are not to ring.
func (s *archive) callsMuted(chat int64) bool {
	var until int64
	_ = s.db.QueryRow(`SELECT muted_calls FROM glassenger_chats WHERE id = ?`, chat).Scan(&until)
	return stillMuted(until, time.Now().UnixMilli())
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
		if min(time.Since(at), time.Since(news.Timestamp)) >= longestRing || e.heardOf(call, news.Timestamp) {
			return true
		}
		if group {
			return e.noteGroupCall(chat, caller, call, video, news.Timestamp)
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
		e.log.Info().Str("kind", kindOfCall(news.EventType)).Msg("News of a call that Glassenger does not know")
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
	// What was noted when a group was called keeps its place.
	var began int64
	if e.store.db.QueryRow(`SELECT ts FROM glassenger_messages WHERE chat = ? AND id = ?`, chat, calledID+call).Scan(&began) == nil {
		when = time.UnixMilli(began)
	}
	err := e.store.putForGood(message{Chat: chat, ID: calledID + call, Sender: caller, TS: when.UnixMilli(), Kind: kindCall, Text: words}, kind)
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

// noteGroupCall writes into a group that somebody has begun a call there. Glassenger can't take such a call, and does not ring for it: the line in
// the chat is told like any message. Where a group is not to ring, it is left until the call is over.
func (e *Engine) noteGroupCall(chat, caller int64, call string, video bool, at time.Time) bool {
	if caller == e.store.self.Load() || e.store.callsMuted(chat) {
		return true
	}
	// In other words than those of a call that is over, which are no news, see core/News.kt.
	words := "Started a voice call"
	if video {
		words = "Started a video call"
	}
	if at.Before(time.UnixMilli(1)) {
		at = time.Now()
	}
	e.writing.Lock()
	err := e.store.putForGood(message{Chat: chat, ID: calledID + call, Sender: caller, TS: at.UnixMilli(), Kind: kindCall, Text: words}, table.ENCRYPTED_OVER_WA_GROUP)
	e.writing.Unlock()
	if errors.Is(err, errNotTheirs) {
		return true
	} else if err != nil {
		e.log.Err(err).Msg("Could not store a call")
		return false
	}
	e.listener.Changed("messages", strconv.FormatInt(chat, 10))
	e.listener.Changed("chats", "")
	return true
}

// CallFailed writes down that somebody was called at that time by the clock of the phone, and that it got nowhere. Facebook tells only of the calls
// that it hears of.
func (e *Engine) CallFailed(chat string, video bool, at int64) error {
	id := number(chat)
	var kind int64
	if err := e.store.db.QueryRow(`SELECT type FROM glassenger_chats WHERE id = ?`, id).Scan(&kind); err != nil {
		return err
	}
	at += e.clock().Milliseconds() // everything else in the chat goes by Facebook's
	e.writing.Lock()
	err := e.store.putForGood(message{Chat: id, ID: failedID + strconv.FormatInt(at, 10), Sender: e.store.self.Load(), TS: at, Kind: kindCall, Text: callName(video, false) + "\n" + notOut}, table.ThreadType(kind))
	e.writing.Unlock()
	if err != nil {
		return err
	}
	e.listener.Changed("messages", chat)
	e.listener.Changed("chats", "")
	return nil
}

// ---- The list of all calls ----

// Called is one call of those that were made or came in.
type Called struct {
	ID     string `json:"id"` // of the message that tells of it
	Chat   string `json:"chat"`
	TS     int64  `json:"ts"`
	Video  bool   `json:"video,omitempty"`
	Mine   bool   `json:"mine,omitempty"`
	Missed bool   `json:"missed,omitempty"` // nobody took it
	Failed bool   `json:"failed,omitempty"` // it never got out of this phone
	Length int64  `json:"length,omitempty"` // in thousandths of a second, 0 where nobody answered or nobody has told
}

const mostCalls = 500

// Calls tells as JSON the latest calls of all chats, each of them once.
func (e *Engine) Calls(limit int) (string, error) {
	list, err := e.store.calls(min(limit, mostCalls))
	return toJSON(list), err
}

func (s *archive) calls(limit int) ([]Called, error) {
	list := []Called{}
	if limit <= 0 {
		return list, nil
	}
	// A call may stand here twice, so twice as many are read, and a few more for those whose other half is just beyond.
	rows, err := s.db.Query(`SELECT chat, id, sender, ts, text FROM glassenger_messages WHERE kind = '`+kindCall+`' AND (expires = 0 OR expires > ?) ORDER BY ts DESC LIMIT ?`,
		time.Now().UnixMilli(), 2*limit+10)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var all []Called
	for rows.Next() {
		var chat, sender int64
		var one Called
		var words string
		if err = rows.Scan(&chat, &one.ID, &sender, &one.TS, &words); err != nil {
			return nil, err
		}
		first, rest, _ := strings.Cut(words, "\n")
		first = strings.ToLower(first)
		one.Chat, one.Mine = strconv.FormatInt(chat, 10), sender == s.self.Load()
		// A card says it in the language of the account.
		one.Video = strings.Contains(first, "video")
		one.Missed = strings.Contains(first, "missed") || strings.Contains(first, "nhỡ") || rest == "No answer"
		one.Failed = strings.HasPrefix(one.ID, failedID)
		one.Length = lengthIn(rest)
		all = append(all, one)
	}
	if err = rows.Err(); err != nil {
		return nil, err
	}
	// As Talk.once does it in a chat: the card that belongs to what the connection has told is left out. It comes somewhere between the
	// beginning of the call and a while after its end.
	const around = 2 * 60 * 1000
	twice := make(map[int]bool)
	for _, told := range all {
		if !strings.HasPrefix(told.ID, calledID) || told.Failed {
			continue
		}
		card := -1
		for i, one := range all {
			if strings.HasPrefix(one.ID, calledID) || one.Chat != told.Chat || twice[i] || one.TS < told.TS-told.Length-around || one.TS > told.TS+around {
				continue
			}
			if card < 0 || distance(one.TS, told.TS) < distance(all[card].TS, told.TS) {
				card = i
			}
		}
		if card >= 0 {
			twice[card] = true
		}
	}
	for i, one := range all {
		if !twice[i] && len(list) < limit {
			list = append(list, one)
		}
	}
	return list, nil
}

func distance(a, b int64) int64 { return max(a-b, b-a) }

// lengthIn reads what length has written, in thousandths of a second.
func lengthIn(words string) (all int64) {
	parts := strings.Split(words, ":")
	if len(parts) < 2 || len(parts) > 3 {
		return 0
	}
	for _, part := range parts {
		n, err := strconv.Atoi(part)
		if err != nil || n < 0 {
			return 0
		}
		all = all*60 + int64(n)
	}
	return all * 1000
}

func length(d time.Duration) string {
	seconds := int(d.Seconds())
	if seconds >= 3600 {
		return fmt.Sprintf("%d:%02d:%02d", seconds/3600, seconds/60%60, seconds%60)
	}
	return fmt.Sprintf("%d:%02d", seconds/60, seconds%60)
}
