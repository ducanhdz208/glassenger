package engine

import (
	"encoding/json"
	"slices"
	"strconv"
	"strings"
	"unicode"
	"unicode/utf16"
	"unicode/utf8"

	"go.mau.fi/whatsmeow/proto/waCommon"
	waTypes "go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// Who is named with an @ in a message. The app and the database keep the names as they stand in the words. A normal chat is told where
// they stand, an encrypted one gets an address in the place of each name.

// Mention is somebody who is named in a message.
type Mention struct {
	ID       string `json:"id"`
	Name     string `json:"name"` // as it stands there behind the @
	Everyone bool   `json:"everyone,omitempty"`
}

func readMentions(text string) (list []Mention) {
	if text != "" {
		_ = json.Unmarshal([]byte(text), &list)
	}
	return
}

func writeMentions(list []Mention) string {
	if len(list) == 0 {
		return ""
	}
	return toJSON(list)
}

// stillNamed are those whose name is still in the words, which may have been changed since.
func stillNamed(text string, list []Mention) []Mention {
	return slices.DeleteFunc(list, func(m Mention) bool { return m.Name == "" || !strings.Contains(text, "@"+m.Name) })
}

// spot is one place where somebody is named, counted in bytes.
type spot struct {
	at, end int
	who     Mention
}

// spots finds where the people stand in the words. The same person may be named twice, and two people may go by the same name: those
// are told apart by the order in which they were chosen. A longer name is looked for first, so that "@An" does not take "@An Nguyen".
func spots(text string, named []Mention) []spot {
	sharing := make(map[string][]Mention) // who goes by what stands there
	var called []string
	for _, one := range named {
		if one.Everyone {
			one.Name = "everyone"
		} else if number(one.ID) <= 0 {
			continue
		}
		if one.Name == "" {
			continue
		}
		needle := "@" + one.Name
		if len(sharing[needle]) == 0 {
			called = append(called, needle)
		}
		if !slices.ContainsFunc(sharing[needle], func(m Mention) bool { return m.ID == one.ID && m.Everyone == one.Everyone }) {
			sharing[needle] = append(sharing[needle], one)
		}
	}
	slices.SortStableFunc(called, func(a, b string) int { return len(b) - len(a) })
	var found []spot
	for _, needle := range called {
		people := sharing[needle]
		for from, count := 0, 0; ; {
			at := strings.Index(text[from:], needle)
			if at < 0 {
				break
			}
			at += from
			end := at + len(needle)
			from = end
			next, _ := utf8.DecodeRuneInString(text[end:])
			if unicode.IsLetter(next) || unicode.IsDigit(next) || unicode.IsMark(next) || slices.ContainsFunc(found, func(s spot) bool { return at < s.end && s.at < end }) {
				continue
			}
			found = append(found, spot{at, end, people[min(count, len(people)-1)]})
			count++
		}
	}
	slices.SortFunc(found, func(a, b spot) int { return a.at - b.at })
	return found
}

func utf16Len(s string) int {
	return len(utf16.Encode([]rune(s)))
}

// buildMentions turns the names into what a normal chat is told, and into the words and addresses of an encrypted one.
func buildMentions(text, mentionsJSON string, threadID int64) (socket.Mentions, string, []string) {
	var open socket.Mentions
	var wire strings.Builder
	var jids []string
	done := 0
	for _, s := range spots(text, readMentions(mentionsJSON)) {
		one := socket.Mention{ID: number(s.who.ID), Offset: utf16Len(text[:s.at]), Length: utf16Len(text[s.at:s.end]), Type: socket.MentionTypePerson}
		if s.who.Everyone {
			one.ID, one.Type = threadID, socket.MentionTypeThread
		}
		open = append(open, one)
		if s.who.Everyone {
			continue
		}
		jid := waTypes.JID{User: strconv.FormatInt(one.ID, 10), Server: waTypes.MessengerServer}.String()
		if !slices.Contains(jids, jid) {
			jids = append(jids, jid)
		}
		wire.WriteString(text[done:s.at])
		wire.WriteString("@" + jid)
		done = s.end
	}
	wire.WriteString(text[done:])
	return open, wire.String(), jids
}

// secretText is what somebody says in an encrypted chat. Everybody is named with a command of its own.
func secretText(text, mentionsJSON string) *waCommon.MessageText {
	_, wire, jids := buildMentions(text, mentionsJSON, 0)
	said := &waCommon.MessageText{Text: proto.String(wire), MentionedJID: jids}
	if slices.ContainsFunc(readMentions(mentionsJSON), func(m Mention) bool { return m.Everyone }) {
		for _, s := range spots(wire, []Mention{{Name: "everyone", Everyone: true}}) {
			said.Commands = append(said.Commands, &waCommon.Command{
				CommandType: waCommon.Command_EVERYONE.Enum(),
				Offset:      proto.Uint32(uint32(utf16Len(wire[:s.at]))), Length: proto.Uint32(uint32(utf16Len(wire[s.at:s.end]))),
			})
		}
	}
	return said
}

// openMentions are those who are named in a message of a normal chat. Facebook tells where each one stands, counted in UTF-16.
func openMentions(m *table.WrappedMessage) string {
	if m.MentionIds == "" || m.IsUnsent || m.IsAdminMessage {
		return ""
	}
	ids, offsets, lengths, kinds := strings.Split(m.MentionIds, ","), strings.Split(m.MentionOffsets, ","), strings.Split(m.MentionLengths, ","), strings.Split(m.MentionTypes, ",")
	text := utf16.Encode([]rune(m.Text))
	var list []Mention
	for i, id := range ids {
		if i >= len(offsets) || i >= len(lengths) || i >= len(kinds) {
			break
		}
		name, ok := behindTheAt(text, number(offsets[i]), number(lengths[i]))
		if !ok {
			continue
		}
		one := Mention{ID: id, Name: name}
		switch socket.MentionType(kinds[i]) {
		case socket.MentionTypePerson, socket.MentionTypeSilent:
		case socket.MentionTypeThread:
			one.ID, one.Everyone = "0", true
		default:
			continue
		}
		if !slices.Contains(list, one) {
			list = append(list, one)
		}
	}
	return writeMentions(list)
}

// behindTheAt is the name in a stretch of words that begins with an @.
func behindTheAt(text []uint16, at, length int64) (string, bool) {
	if at < 0 || length < 2 || at > int64(len(text)) || length > int64(len(text))-at || text[at] != '@' {
		return "", false
	}
	return string(utf16.Decode(text[at+1 : at+length])), true
}

// heard puts the names of the people in the place of their addresses, and tells who is named. silent means that nobody is to be told.
func (e *Engine) heard(chat int64, text string, said *waCommon.MessageText) (words string, named []Mention, silent bool) {
	everyone := false
	for _, command := range said.GetCommands() {
		everyone = everyone || command.GetCommandType() == waCommon.Command_EVERYONE
		silent = silent || command.GetCommandType() == waCommon.Command_SILENT
	}
	// Where the places are told as well, they are those in the words as they came.
	stretches := make(map[string]string)
	sent := utf16.Encode([]rune(said.GetText()))
	jids := slices.Clone(said.GetMentionedJID())
	for _, m := range said.GetMentions() {
		if name, ok := behindTheAt(sent, int64(m.GetOffset()), int64(m.GetLength())); ok {
			stretches[m.GetMentionedJID()] = name
		}
		jids = append(jids, m.GetMentionedJID())
	}
	words = text
	seen := make(map[string]bool)
	for _, raw := range jids {
		jid, err := waTypes.ParseJID(raw)
		if err != nil || number(jid.User) == 0 || seen[raw] {
			continue
		}
		seen[raw] = true
		one := Mention{ID: jid.User, Name: e.nameIn(chat, number(jid.User))}
		if one.Name != "" && strings.Contains(words, "@"+raw) {
			words = strings.ReplaceAll(words, "@"+raw, "@"+one.Name)
		} else if stretch := stretches[raw]; stretch != "" && !strings.HasSuffix(stretch, jid.Server) {
			one.Name = stretch
		}
		named = append(named, one)
	}
	if everyone {
		named = append(named, Mention{ID: "0", Name: "everyone", Everyone: true})
	}
	return words, stillNamed(words, named), silent
}

// resolveSecretMentions puts names in the place of addresses.
func (e *Engine) resolveSecretMentions(chat int64, text string, jids []string) string {
	words, _, _ := e.heard(chat, text, &waCommon.MessageText{MentionedJID: jids})
	return words
}

// nameIn is what somebody goes by in a chat, or nothing where nobody has told.
func (e *Engine) nameIn(chat, person int64) (name string) {
	_ = e.store.db.QueryRow(`
		SELECT coalesce(nullif(m.nick, ''), nullif(p.first, ''), p.name, '')
		FROM glassenger_people p LEFT JOIN glassenger_members m ON m.chat = ? AND m.person = p.id
		WHERE p.id = ?`, chat, person).Scan(&name)
	return
}
