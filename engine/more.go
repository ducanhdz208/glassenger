package engine

import (
	"errors"
	"fmt"
	"regexp"
	"slices"
	"strconv"
	"strings"
	"time"

	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"go.mau.fi/whatsmeow/types/events"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// ---- What was shared in a chat ----

// Shared are the latest messages of one sort in a chat as JSON, the last one first: "media" for pictures and videos, "files" or "links".
func (e *Engine) Shared(chat, what string, limit int) (string, error) {
	only, ok := map[string]string{
		"media": `AND m.kind IN ('` + kindPhoto + `', '` + kindVideo + `', '` + kindGIF + `') AND (m.url <> '' OR m.kind = '` + kindVideo + `')`,
		"files": `AND m.kind = '` + kindFile + `'`,
		"links": `AND (m.kind = '` + kindLink + `' AND m.link LIKE 'http%' OR m.kind = '` + kindText + `' AND (m.text LIKE '%http://%' OR m.text LIKE '%https://%'))`,
	}[what]
	if !ok {
		return "[]", nil
	}
	list, err := e.store.said(number(chat), limit, only+` AND m.state = 0`)
	slices.Reverse(list)
	return toJSON(list), err
}

// Together are the groups as JSON in which both the person and somebody else are.
func (e *Engine) Together(person string) (string, error) {
	list, err := e.store.chatsWhere(listed + ` AND c.left_at = 0 AND c.type NOT IN (1, 15) AND EXISTS (SELECT 1 FROM orbit_members WHERE chat = c.id AND person = ` + strconv.FormatInt(number(person), 10) + `)`)
	groups := []Chat{}
	for _, c := range list {
		if c.Group {
			groups = append(groups, c)
		}
	}
	return toJSON(groups), err
}

// Blocked are the people as JSON whom the person has blocked, as far as Facebook has told.
func (e *Engine) Blocked() (string, error) {
	rows, err := e.store.db.Query(`SELECT id, name, picture FROM orbit_people WHERE blocked > 0 AND name <> '' ORDER BY name COLLATE NOCASE`)
	if err != nil {
		return "", err
	}
	defer rows.Close()
	list := []Member{}
	for rows.Next() {
		var m Member
		if err = rows.Scan(&m.ID, &m.Name, &m.Picture); err != nil {
			return "", err
		}
		list = append(list, m)
	}
	return toJSON(list), rows.Err()
}

// ---- Places and contacts, in an encrypted chat ----

// placed is what stands in a message with a place, and where it leads.
func placed(content *waConsumerApplication.ConsumerApplication_Content) (words, link string) {
	where, address := content.GetLocationMessage().GetLocation(), content.GetLocationMessage().GetAddress()
	if where == nil {
		where = content.GetLiveLocationMessage().GetLocation()
	}
	if where == nil {
		return "", ""
	}
	words = strings.TrimSpace(where.GetName())
	if address = strings.TrimSpace(address); address != "" && address != words {
		words = strings.TrimSpace(words + "\n" + address)
	}
	return words, fmt.Sprintf("https://www.google.com/maps/search/?api=1&query=%.6f,%.6f", where.GetDegreesLatitude(), where.GetDegreesLongitude())
}

var (
	cardName  = regexp.MustCompile(`(?mi)^FN[^:\r\n]*:(.+?)\r?$`)
	cardPhone = regexp.MustCompile(`(?mi)^(?:item\d+\.)?TEL[^:\r\n]*:(?:tel:)?([+0-9 ().\-]+)`)
)

// introduced is who a message with a contact is about, and how to call them.
func introduced(content *waConsumerApplication.ConsumerApplication_Content) (words, link string) {
	one := content.GetContactMessage()
	if several := content.GetContactsArrayMessage().GetContacts(); one == nil && len(several) > 0 {
		one = several[0]
	}
	if one == nil {
		return "", ""
	}
	card, err := one.Decode()
	if err != nil {
		return "", ""
	}
	text := card.GetIntegral().GetVcard()
	name := card.GetAncillary().GetDisplayName()
	if found := cardName.FindStringSubmatch(text); name == "" && found != nil {
		name = found[1]
	}
	phone := ""
	if found := cardPhone.FindStringSubmatch(text); found != nil {
		phone = strings.TrimSpace(found[1])
		link = "tel:" + strings.Map(func(r rune) rune {
			if r == '+' || r >= '0' && r <= '9' {
				return r
			}
			return -1
		}, phone)
	}
	return strings.TrimSpace(strings.TrimSpace(name) + "\n" + phone), link
}

// linkIn is where a tap on an encrypted message leads that is no card.
func linkIn(news *events.FBMessage) string {
	content := said(news)
	if _, link := placed(content); link != "" {
		return link
	}
	_, link := introduced(content)
	return link
}

// ---- Passing things on ----

// passOn gives something to another normal chat as it is. Facebook has it already, so nothing has to be fetched and sent again.
func (e *Engine) passOn(fromChat, id, toChat string) error {
	to := number(toChat)
	kind := e.kindOf(to)
	m := e.outgoing(to, kind, time.Now().UnixMilli())
	if err := e.store.db.QueryRow(`SELECT kind, text, url, link, width, height FROM orbit_messages WHERE chat = ? AND id = ?`, number(fromChat), id).
		Scan(&m.Kind, &m.Text, &m.URL, &m.Link, &m.Width, &m.Height); err != nil {
		return errors.New("Message not found")
	}
	m.Forwarded, m.source = true, id
	e.writing.Lock()
	err := e.store.putMessage(m, kind)
	e.writing.Unlock()
	if err != nil {
		return fmt.Errorf("could not store the message: %w", err)
	}
	e.listener.Changed("messages", toChat)
	e.listener.Changed("chats", "")
	go e.guard("sending", func() { e.deliver(m, kind) })
	return nil
}

// knownToFacebook tells whether a message can be passed on by its number alone, from one chat to the other.
func (e *Engine) knownToFacebook(fromChat, id, toChat string) bool {
	from, _ := e.store.chatType(number(fromChat))
	to := e.kindOf(number(toChat))
	return strings.HasPrefix(id, "mid.") && !strings.Contains(id, "#") && !to.IsWhatsApp() && !inCommunity(from) && !inCommunity(to) && to != table.UNKNOWN_THREAD_TYPE
}
