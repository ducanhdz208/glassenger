package engine

import (
	"bufio"
	"context"
	"encoding/binary"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net"
	"net/http"
	"net/url"
	"strings"
	"time"

	"github.com/coder/websocket"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/useragent"
)

// Messenger's page has a second live connection, which tells who of one's friends is there. It speaks MQTT 3.1, of which
// only the little that is needed for asking stands here: hello, subscribe, publish and goodbye.

const (
	presenceTopic = "/orca_presence"
	presenceHost  = "wss://edge-chat.facebook.com/chat"
	here          = 5 * 60 * 1000 // for how long somebody is shown as there without being asked again
	presenceEvery = time.Minute
	soonest       = 20 * time.Second // between two looks, whatever the person does
)

// errNotWelcome ends the asking until the next login or start. Nothing is tried again after a refusal.
var errNotWelcome = errors.New("Facebook does not tell who is there")

// Look tells whether somebody is looking at the app. Without that, the connection only waits for messages: the person is
// not shown as active to others, and does not learn who is.
func (e *Engine) Look(on bool) {
	e.lock.Lock()
	changed := e.away == on
	e.away = !on
	e.lock.Unlock()
	if changed {
		e.showUp()
	}
}

// Visible tells whether the person wants to be seen as active. As in Messenger, who does not want that does not see others either.
func (e *Engine) Visible(on bool) {
	e.lock.Lock()
	changed := e.hidden == on
	e.hidden = !on
	if changed && e.unwatch != nil {
		e.unwatch() // to begin again in the other way
		e.unwatch = nil
	}
	if !on {
		e.present, e.presentAt = nil, time.Time{}
	}
	e.lock.Unlock()
	if changed {
		e.showUp()
	}
}

// isAway tells whether Facebook is to believe that nobody is there.
func (e *Engine) isAway() bool {
	e.lock.Lock()
	defer e.lock.Unlock()
	return e.away || e.hidden
}

// showUp brings what others see of the person, and the listening for who is there, in line with whether somebody looks.
func (e *Engine) showUp() {
	e.lock.Lock()
	defer e.lock.Unlock()
	ctx, client, secret := e.live, e.client, e.secret
	if ctx == nil || client == nil {
		return
	}
	if e.away && e.unwatch != nil {
		e.unwatch()
		e.unwatch = nil
	} else if !e.away && e.unwatch == nil {
		watching, stop := context.WithCancel(ctx)
		e.unwatch = stop
		if !e.hidden {
			go e.guard("presence", func() { e.watch(watching, client) })
		}
		go e.guard("people", func() { e.follow(watching, client) })
		go e.guard("communities", func() { e.lookIn(watching, client) })
	}
	go e.guard("presence", func() { e.sayPresent(ctx, client) })
	if secret != nil {
		if !e.away && !secret.IsConnected() {
			go e.guard("secret reconnect", func() { _ = secret.Connect() })
		}
		go e.guard("presence", func() { e.greet(ctx, secret) })
	} else if !e.away {
		go e.guard("encryption", func() { e.connectSecret(ctx, client) })
	}
}

// follow keeps the people above the chats up to date while somebody looks.
func (e *Engine) follow(ctx context.Context, client *messagix.Client) {
	for wait := 2 * time.Second; ; wait = trayEvery + time.Second { // the chats come first
		select {
		case <-ctx.Done():
			return
		case <-time.After(wait):
			e.fetchPeople(ctx, client, trayEvery)
		}
	}
}

// watch asks who is there while somebody looks at the app: at once, then every presenceEvery, and when the list is pulled down.
//
// Facebook would tell every coming and going at once over a line that stays open. That is worse for the battery than a short call each
// minute: the line wants a ping every 25 seconds and brings a few words every second or so, and each of them keeps the radio of the phone
// awake for about ten seconds more, which is all the time. A call is over within two seconds, and the full list that it begins with is all
// that is needed. For the same reason nothing would be won by staying on the line and passing the changes on once a minute.
func (e *Engine) watch(ctx context.Context, client *messagix.Client) {
	e.watchBy(ctx, presenceEvery, func(ctx context.Context) error { return e.listen(ctx, client) })
}

// watchBy asks with look. After trouble it waits longer each time and gives up after the fifth, and after a refusal at once.
func (e *Engine) watchBy(ctx context.Context, every time.Duration, look func(ctx context.Context) error) {
	last := func() time.Time {
		e.lock.Lock()
		defer e.lock.Unlock()
		return e.lookedAt
	}
	due := time.Now()
	if at := last(); time.Since(at) < soonest { // the app was only left for a moment
		due = at.Add(every)
	}
	for wrong, heard := 0, false; wrong < 5; {
		select {
		case <-ctx.Done():
			return
		case <-time.After(time.Until(due)):
		case <-e.askNow:
			if time.Since(last()) < soonest {
				continue
			}
		}
		e.lock.Lock()
		unwelcome := e.unwelcome
		e.lookedAt = time.Now()
		e.lock.Unlock()
		if unwelcome {
			return
		}
		err := look(ctx)
		if ctx.Err() != nil {
			return
		}
		due = time.Now().Add(every)
		if err != nil {
			e.result("active status", "not coming in: "+plain(err))
			if errors.Is(err, errNotWelcome) {
				e.lock.Lock()
				e.unwelcome = true
				e.lock.Unlock()
				return
			}
			due = time.Now().Add(every << wrong)
			wrong++
		} else {
			if wrong > 0 || !heard {
				e.log.Info().Msg("Active status comes in")
			}
			wrong, heard = 0, true
		}
		// Once after each look, also after a vain one: those who were there at the last one wear off.
		e.listener.Changed("chats", "")
		e.listener.Changed("people", "")
	}
}

// lookNow asks once more, if somebody is looking and the last answer is not quite new.
func (e *Engine) lookNow() {
	select {
	case e.askNow <- struct{}{}:
	default: // it is already asked for
	}
}

func (e *Engine) listen(ctx context.Context, client *messagix.Client) error {
	where, device, visible := presenceSettings(client)
	e.lock.Lock()
	first := e.presentAt.IsZero()
	e.lock.Unlock()
	if first { // the page's own setting is off for people who have it on in the app, so it only goes into the journal
		e.log.Info().Msg(fmt.Sprintf("Asking for active status, the page has it on: %v", visible))
	}
	session := e.session // one for all looks, as for a page that has lost its line for a moment
	address, err := presenceAddress(where, session, device)
	if err != nil {
		return err
	}
	e.lock.Lock()
	jar := e.jar
	e.lock.Unlock()
	if jar == nil {
		return errors.New("not logged in")
	}
	options := *client.GetHTTP().GetWebsocketDialer()
	options.HTTPHeader = http.Header{"Cookie": {jar.String()}, "User-Agent": {useragent.UserAgent}, "Origin": {"https://www.facebook.com"}}
	conn, answer, err := websocket.Dial(ctx, address, &options)
	if err != nil {
		if answer != nil && answer.StatusCode >= 400 && answer.StatusCode < 500 {
			return fmt.Errorf("%w: answer %d", errNotWelcome, answer.StatusCode)
		}
		return err
	}
	defer conn.CloseNow()
	return e.converse(websocket.NetConn(ctx, conn, websocket.MessageBinary), hello(e.store.self, session, device))
}

// converse says hello, asks who is there, waits for the whole list and hangs up.
func (e *Engine) converse(line net.Conn, name []byte) error {
	in := bufio.NewReader(line)
	say := func(packet []byte) error {
		_ = line.SetWriteDeadline(time.Now().Add(15 * time.Second))
		_, err := line.Write(packet)
		return err
	}
	greeting := binary.BigEndian.AppendUint16(append(text("MQIsdp"), 3, 0x82), 60)
	if err := say(packet(0x10, greeting, text("mqttwsclient"), text(string(name)))); err != nil {
		return err
	}
	_ = line.SetReadDeadline(time.Now().Add(20 * time.Second))
	kind, body, err := readPacket(in)
	if err != nil {
		return err
	} else if kind>>4 != 2 || len(body) < 2 {
		return errors.New("unexpected greeting")
	} else if body[1] != 0 {
		return fmt.Errorf("%w: code %d", errNotWelcome, body[1])
	}
	for _, p := range [][]byte{
		packet(0x82, []byte{0, 1}, text(presenceTopic), []byte{0}),
		packet(0x32, text("/foreground_state"), []byte{0, 2}, []byte(`{"foreground":true}`)),
	} {
		if err = say(p); err != nil {
			return err
		}
	}
	_ = line.SetReadDeadline(time.Now().Add(15 * time.Second))
	for told := 0; ; {
		if kind, body, err = readPacket(in); err != nil {
			if told > 0 { // it never said that this was all, but it was something
				return nil
			}
			return fmt.Errorf("nothing heard: %w", err)
		} else if kind>>4 != 3 {
			continue
		}
		topic, rest, ok := cutText(body)
		if quality := kind >> 1 & 3; ok && quality > 0 {
			if ok = len(rest) >= 2; ok {
				if err = say([]byte{0x40, 2, rest[0], rest[1]}); err != nil {
					return err
				}
				rest = rest[2:]
			}
		}
		if !ok || topic != presenceTopic {
			continue
		}
		people, active, whole, err := e.takePresence(rest)
		if err != nil {
			return fmt.Errorf("unreadable news about who is there: %w", err)
		}
		told += people
		if whole {
			_ = say([]byte{0xE0, 0})
			e.remember("active status", fmt.Sprintf("told about %d people, %d of them there", people, active)) // too often for the journal
			return nil
		}
	}
}

// takePresence reads what Facebook says about people: p is 2 or 3 while somebody is there, and l when that was so the last time, in seconds.
// whole tells that this was the full list, and not only what has changed.
func (e *Engine) takePresence(data []byte) (people, active int, whole bool, err error) {
	var news struct {
		Kind string `json:"list_type"`
		List []struct {
			User   json.Number `json:"u"`
			State  int         `json:"p"`
			Last   int64       `json:"l"`
			Lately int64       `json:"lat"`
		} `json:"list"`
	}
	if err = json.Unmarshal(data, &news); err != nil {
		return
	}
	now := time.Now().UnixMilli()
	left := make(map[int64]int64)
	e.lock.Lock()
	whole = news.Kind == "full"
	if whole || e.present == nil {
		for id := range e.present { // whoever is not in the list any more was there the last time
			left[id] = e.presentAt.UnixMilli()
		}
		e.present = make(map[int64]bool)
	}
	e.presentAt = time.Now()
	for _, one := range news.List {
		id := number(one.User.String())
		if id == 0 || id == e.store.self {
			continue
		}
		people++
		if one.State == 2 || one.State == 3 {
			active++
			e.present[id] = true
			delete(left, id)
			continue
		}
		if at := milliseconds(max(one.Last, one.Lately)); at > 0 {
			left[id] = min(at, now)
		} else if e.present[id] {
			left[id] = now
		}
		delete(e.present, id)
	}
	e.lock.Unlock()
	e.lastSeen(left)
	return
}

func (e *Engine) lastSeen(people map[int64]int64) {
	if len(people) == 0 {
		return
	}
	e.writing.Lock()
	defer e.writing.Unlock()
	if tx, err := e.store.db.Begin(); err == nil {
		for id, at := range people {
			_, _ = tx.Exec(`UPDATE orbit_people SET seen = max(seen, ?) WHERE id = ?`, at, id)
		}
		_ = tx.Commit()
	}
}

// wearOff forgets who is there when nobody could be asked for a while. They were there at the last look.
func (e *Engine) wearOff(now time.Time) {
	left := make(map[int64]int64)
	e.lock.Lock()
	if now.Sub(e.presentAt) > here*time.Millisecond {
		for id := range e.present {
			left[id] = e.presentAt.UnixMilli()
		}
		e.present = nil
	}
	e.lock.Unlock()
	e.lastSeen(left)
}

// showHere marks the chats whose people are there now. A group counts when anybody else in it is.
func (e *Engine) showHere(list []Chat) error {
	e.lock.Lock()
	until := e.presentAt.UnixMilli() + here
	present := make(map[int64]bool, len(e.present))
	for id := range e.present {
		present[id] = true
	}
	e.lock.Unlock()
	groups := make(map[string]bool)
	if len(present) > 0 {
		rows, err := e.store.db.Query(`SELECT chat, person FROM orbit_members WHERE person <> ?`, e.store.self)
		if err != nil {
			return err
		}
		defer rows.Close()
		for rows.Next() {
			var chat, person int64
			if err = rows.Scan(&chat, &person); err != nil {
				return err
			} else if present[person] {
				groups[fmt.Sprint(chat)] = true
			}
		}
	}
	for i := range list {
		if list[i].Group && groups[list[i].ID] || !list[i].Group && present[number(list[i].ID)] {
			list[i].Seen = until
		}
	}
	return nil
}

// ---- What the page of Messenger would say ----

func hello(self, session int64, device string) []byte {
	name, _ := json.Marshal(map[string]any{
		"u": fmt.Sprint(self), "s": session, "chat_on": true, "fg": true, "d": device, "ct": "websocket", "aid": 219994525426954, "aids": nil,
		"mqtt_sid": "", "cp": 3, "ecp": 10, "st": []string{presenceTopic}, "pm": []string{}, "dc": "", "no_auto_fg": true, "gas": nil, "pack": []string{},
		"p": nil, "php_override": "",
	})
	return name
}

// presenceSettings are what Facebook gave to the page for this.
func presenceSettings(client *messagix.Client) (where, device string, visible bool) {
	var page struct {
		Configs struct {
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
	if state, err := client.DumpState(); err == nil && state != nil {
		_ = json.Unmarshal(state, &page)
	}
	settings := page.Configs.BrowserConfigTable
	return settings.MqttWebConfig.Endpoint, settings.MqttWebDeviceID.ClientID, settings.MqttWebConfig.Endpoint == "" || settings.MqttWebConfig.ChatVisibility
}

// presenceAddress never leads away from Facebook, because the login goes along.
func presenceAddress(where string, session int64, device string) (string, error) {
	if where == "" {
		where = presenceHost
	}
	address, err := url.Parse(where)
	if err != nil || address.Scheme != "wss" || !strings.HasSuffix(address.Hostname(), ".facebook.com") {
		return "", fmt.Errorf("%w: strange address", errNotWelcome)
	}
	query := address.Query()
	query.Set("sid", fmt.Sprint(session))
	query.Set("cid", device)
	address.RawQuery = query.Encode()
	return address.String(), nil
}

// ---- MQTT ----

const longestPacket = 8 << 20

func text(s string) []byte { return append(binary.BigEndian.AppendUint16(nil, uint16(len(s))), s...) }

func packet(kind byte, parts ...[]byte) []byte {
	length := 0
	for _, part := range parts {
		length += len(part)
	}
	// A length in groups of seven bits is just what a varint is.
	out := binary.AppendUvarint([]byte{kind}, uint64(length))
	for _, part := range parts {
		out = append(out, part...)
	}
	return out
}

func readPacket(in *bufio.Reader) (kind byte, body []byte, err error) {
	if kind, err = in.ReadByte(); err != nil {
		return
	}
	length, err := binary.ReadUvarint(in)
	if err != nil {
		return
	} else if length > longestPacket {
		return 0, nil, errors.New("a packet is too long")
	}
	body = make([]byte, length)
	_, err = io.ReadFull(in, body)
	return
}

func cutText(data []byte) (string, []byte, bool) {
	if len(data) < 2 {
		return "", nil, false
	}
	end := 2 + int(binary.BigEndian.Uint16(data))
	if len(data) < end {
		return "", nil, false
	}
	return string(data[2:end]), data[end:], true
}
