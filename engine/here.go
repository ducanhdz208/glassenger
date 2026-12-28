package engine

import (
	"bufio"
	"context"
	"encoding/binary"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"math/rand/v2"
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
// only the little that is needed for listening stands here: hello, subscribe, publish and ping.

const (
	presenceTopic = "/orca_presence"
	presenceHost  = "wss://edge-chat.facebook.com/chat"
	pingEvery     = 25 * time.Second
	here          = 5 * 60 * 1000 // for how long somebody is shown as there without being asked again
)

// errNotWelcome ends the listening for good. Nothing is tried again after a refusal.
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
		go e.guard("presence", func() { e.greet(ctx, secret) })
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

// watch listens for who is there until nobody looks any more.
func (e *Engine) watch(ctx context.Context, client *messagix.Client) {
	go e.guard("presence", func() {
		// The chat list is read again now and then, or those who stay would seem to have left.
		for ctx.Err() == nil {
			select {
			case <-ctx.Done():
			case <-time.After(2 * time.Minute):
				if e.countHere() > 0 {
					e.listener.Changed("chats", "")
					e.listener.Changed("people", "")
				}
			}
		}
	})
	for attempt := 0; attempt < 5 && ctx.Err() == nil; attempt++ {
		began := time.Now()
		err := e.listen(ctx, client)
		e.nobodyHere()
		if ctx.Err() != nil {
			return
		}
		e.result("active status", "not coming in: "+plain(err))
		if errors.Is(err, errNotWelcome) {
			return
		}
		if time.Since(began) > 2*time.Minute {
			attempt = 0
		}
		select {
		case <-ctx.Done():
		case <-time.After(time.Duration(5<<attempt) * time.Second):
		}
	}
}

func (e *Engine) listen(ctx context.Context, client *messagix.Client) error {
	where, device, visible := presenceSettings(client)
	// The page's own setting is off for people who have it on in the app, so it only goes into the journal.
	e.log.Info().Msg(fmt.Sprintf("Asking for active status, the page has it on: %v", visible))
	session := rand.Int64N(1 << 52)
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

// converse says hello, asks for the news about people, and takes them until the line is dead.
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
	e.result("active status", "listening, nothing heard yet")
	done := make(chan struct{})
	defer close(done)
	acks := make(chan []byte, 16)
	go func() { // the only one that writes from here on
		ping := time.NewTicker(pingEvery)
		defer ping.Stop()
		for {
			next := []byte{0xC0, 0}
			select {
			case <-done:
				return
			case next = <-acks:
			case <-ping.C:
			}
			if say(next) != nil {
				_ = line.Close()
				return
			}
		}
	}()
	told := false
	for {
		_ = line.SetReadDeadline(time.Now().Add(3 * pingEvery))
		if kind, body, err = readPacket(in); err != nil {
			return err
		} else if kind>>4 != 3 {
			continue
		}
		topic, rest, ok := cutText(body)
		if quality := kind >> 1 & 3; ok && quality > 0 {
			if ok = len(rest) >= 2; ok {
				select {
				case acks <- []byte{0x40, 2, rest[0], rest[1]}:
				default:
				}
				rest = rest[2:]
			}
		}
		if !ok || topic != presenceTopic {
			continue
		}
		people, active, err := e.takePresence(rest)
		if err != nil {
			e.log.Err(err).Msg("Unreadable news about who is there")
		} else if !told {
			told = true
			e.result("active status", fmt.Sprintf("told about %d people, %d of them there", people, active))
		}
	}
}

// takePresence reads what Facebook says about people: p is 2 or 3 while somebody is there, and l when that was so the last time, in seconds.
func (e *Engine) takePresence(data []byte) (people, active int, err error) {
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
	if news.Kind == "full" || e.present == nil {
		e.present = make(map[int64]bool)
	}
	for _, one := range news.List {
		id := number(one.User.String())
		if id == 0 || id == e.store.self {
			continue
		}
		people++
		if one.State == 2 || one.State == 3 {
			active++
			e.present[id] = true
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
	e.listener.Changed("chats", "")
	e.listener.Changed("people", "")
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

func (e *Engine) countHere() int {
	e.lock.Lock()
	defer e.lock.Unlock()
	return len(e.present)
}

// nobodyHere forgets who is there when nothing can be heard of them any more. They were there until now.
func (e *Engine) nobodyHere() {
	now, left := time.Now().UnixMilli(), make(map[int64]int64)
	e.lock.Lock()
	for id := range e.present {
		left[id] = now
	}
	e.present = nil
	e.lock.Unlock()
	if len(left) > 0 {
		e.lastSeen(left)
		e.listener.Changed("chats", "")
	}
}

// showHere marks the chats whose people are there now. A group counts when anybody else in it is.
func (e *Engine) showHere(list []Chat) error {
	e.lock.Lock()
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
	until := time.Now().UnixMilli() + here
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
