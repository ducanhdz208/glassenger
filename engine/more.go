package engine

import (
	"errors"
	"fmt"
	"math"
	"net/url"
	"regexp"
	"slices"
	"strconv"
	"strings"

	"go.mau.fi/whatsmeow/proto/waArmadilloApplication"
	"go.mau.fi/whatsmeow/proto/waArmadilloXMA"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"go.mau.fi/whatsmeow/types/events"
	"google.golang.org/protobuf/proto"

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
	list, err := e.store.said(number(chat), limit, only+` AND m.state = 0 AND m.once = 0`)
	slices.Reverse(list)
	return toJSON(list), err
}

// Together are the groups as JSON in which both the person and somebody else are.
func (e *Engine) Together(person string) (string, error) {
	list, err := e.store.chatsWhere(listed + ` AND c.left_at = 0 AND c.type NOT IN (1, 15) AND EXISTS (SELECT 1 FROM glassenger_members WHERE chat = c.id AND person = ` + strconv.FormatInt(number(person), 10) + `)`)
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
	rows, err := e.store.db.Query(`SELECT id, name, picture FROM glassenger_people WHERE blocked > 0 AND name <> '' ORDER BY name COLLATE NOCASE`)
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
	return words, mapOf(where.GetDegreesLatitude(), where.GetDegreesLongitude())
}

// mapOf is where a place can be looked at.
func mapOf(latitude, longitude float64) string {
	return fmt.Sprintf("https://www.google.com/maps/search/?api=1&query=%.6f,%.6f", latitude, longitude)
}

// coordinates reads the place out of a link: those of mapOf, and those by which Messenger names a place that was shared.
func coordinates(link string) (latitude, longitude float64, ok bool) {
	to, err := url.Parse(link)
	if err != nil {
		return 0, 0, false
	}
	values := to.Query()
	first, second := values.Get("lat"), values.Get("long")
	if both, more, found := strings.Cut(values.Get("query"), ","); found && first == "" {
		first, second = both, more
	}
	latitude, err = strconv.ParseFloat(first, 64)
	if err != nil {
		return 0, 0, false
	}
	longitude, err = strconv.ParseFloat(second, 64)
	if err != nil || math.IsNaN(latitude) || math.IsNaN(longitude) || math.Abs(latitude) > 90 || math.Abs(longitude) > 180 {
		return 0, 0, false
	}
	return latitude, longitude, true
}

// sendPlace puts a place into an encrypted chat.
func (e *Engine) sendPlace(chat, words, link string) error {
	id := number(chat)
	kind := e.kindOf(id)
	m := e.outgoing(id, kind, e.sayAt(1))
	m.Kind, m.Text, m.Link, m.Forwarded = kindPlace, words, link, true
	e.writing.Lock()
	err := e.store.putMessage(m, kind)
	e.writing.Unlock()
	if err != nil {
		return fmt.Errorf("could not store the message: %w", err)
	}
	e.listener.Changed("messages", chat)
	e.listener.Changed("chats", "")
	wait, done := e.inTurn(id, sendWithin)
	go e.guard("sending", func() {
		defer done()
		wait()
		e.deliver(m, kind)
	})
	return nil
}

// placeCard is a place as it goes into an encrypted chat, field by field as mautrix-meta does it.
func placeCard(words string, latitude, longitude float64) *waArmadilloApplication.Armadillo {
	title, under, _ := strings.Cut(words, "\n")
	return &waArmadilloApplication.Armadillo{Payload: &waArmadilloApplication.Armadillo_Payload{Payload: &waArmadilloApplication.Armadillo_Payload_Content{
		Content: &waArmadilloApplication.Armadillo_Content{Content: &waArmadilloApplication.Armadillo_Content_ExtendedContentMessage{
			ExtendedContentMessage: &waArmadilloXMA.ExtendedContentMessage{
				TargetID:         proto.String(""),
				TargetType:       waArmadilloXMA.ExtendedContentMessage_MSG_LOCATION_SHARING_V2.Enum(),
				XmaLayoutType:    waArmadilloXMA.ExtendedContentMessage_SINGLE.Enum(),
				OverlayIconGlyph: waArmadilloXMA.ExtendedContentMessage_NONE.Enum(),
				Ctas: []*waArmadilloXMA.ExtendedContentMessage_CTA{{
					ButtonType: waArmadilloXMA.ExtendedContentMessage_OPEN_NATIVE.Enum(),
					NativeURL:  proto.String(fmt.Sprintf("messenger://location_share?lat=%.6f&long=%.6f", latitude, longitude)),
				}},
				TitleText:    proto.String(firstOf(title, "Shared location")),
				SubtitleText: proto.String(under),
			},
		}},
	}}}
}

var (
	cardName  = regexp.MustCompile(`(?mi)^FN[^:\r\n]*:(.+?)\r?$`)
	cardPhone = regexp.MustCompile(`(?mi)^(?:item\d+\.)?TEL[^:\r\n]*:(?:tel:)?([+0-9 ().\-]+)`)
)

// introduced is who a message with a contact is about, and how to call them. Of several it is the first, see others.
func introduced(content *waConsumerApplication.ConsumerApplication_Content) (words, link string) {
	one := content.GetContactMessage()
	if several := content.GetContactsArrayMessage().GetContacts(); one == nil && len(several) > 0 {
		one = several[0]
	}
	return contact(one)
}

// mostContacts is how many of one message are shown. Whoever sends them chooses how many there are.
const mostContacts = 50

// contacts are all the people in a message with several of them.
func contacts(content *waConsumerApplication.ConsumerApplication_Content) (words, links []string) {
	for _, one := range content.GetContactsArrayMessage().GetContacts() {
		if name, link := contact(one); name != "" && len(words) < mostContacts {
			words, links = append(words, name), append(links, link)
		}
	}
	return
}

func contact(one *waConsumerApplication.ConsumerApplication_ContactMessage) (words, link string) {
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
	m := e.outgoing(to, kind, e.sayAt(1))
	var named string
	if err := e.store.db.QueryRow(`SELECT kind, text, url, link, width, height, duration, size, mime, name, wave, play, mentions FROM glassenger_messages WHERE chat = ? AND id = ?`, number(fromChat), id).
		Scan(&m.Kind, &m.Text, &m.URL, &m.Link, &m.Width, &m.Height, &m.Duration, &m.Size, &m.Mime, &m.Name, &m.Wave, &m.Play, &named); err != nil {
		return errors.New("Message not found")
	}
	m.Forwarded, m.source, m.mentionsJSON = true, id, named
	// What lies on the phone already is shown at once. It is copied, for the first message may be taken back.
	if strings.HasPrefix(m.URL, secretURL) {
		m.URL = secretURL + m.ID
	}
	for from, copied := range map[string]string{e.pictureFile(fromChat, id): e.pictureFile(toChat, m.ID), e.wholeFile(fromChat, id): e.wholeFile(toChat, m.ID)} {
		if lies(from) {
			if _, err := e.keepCopy(from, copied); err != nil {
				e.log.Err(err).Msg("Could not copy what is passed on")
			}
		}
	}
	e.writing.Lock()
	err := e.store.putMessage(m, kind)
	e.writing.Unlock()
	if err != nil {
		return fmt.Errorf("could not store the message: %w", err)
	}
	e.listener.Changed("messages", toChat)
	e.listener.Changed("chats", "")
	wait, done := e.inTurn(to, sendWithin)
	go e.guard("sending", func() {
		defer done()
		wait()
		e.deliver(m, kind)
	})
	return nil
}

// knownToFacebook tells whether a message can be passed on by its number alone, from one chat to the other. One of several pictures can't:
// the others would go along.
func (e *Engine) knownToFacebook(fromChat, id, toChat string) bool {
	from, _ := e.store.chatType(number(fromChat))
	to := e.kindOf(number(toChat))
	var parts int
	_ = e.store.db.QueryRow(`SELECT count(*) FROM glassenger_messages WHERE chat = ?1 AND id > ?2 || '#' AND id < ?2 || '$'`, number(fromChat), id).Scan(&parts)
	return strings.HasPrefix(id, "mid.") && !strings.Contains(id, "#") && parts == 0 && !to.IsWhatsApp() && !inCommunity(from) && !inCommunity(to) && to != table.UNKNOWN_THREAD_TYPE
}
