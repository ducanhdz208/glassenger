package engine

import (
	"encoding/base64"
	"encoding/binary"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"slices"
	"strconv"
	"strings"

	"google.golang.org/protobuf/encoding/protowire"

	"go.mau.fi/whatsmeow/types/events"
)

// Facebook sends something about its servers along with a call. It names the room, and whoever knows that need not wait for the page of the chat
// to ring. It may open the call, so the journal tells its makings, and never what is in it.

// room finds the room of a call in what Facebook says about its servers, or nothing. That is a struct of Thrift, in its compact form and in
// base64: 1 the region, 2 the name of the room, 3 a word for the server, 4 the number of the room, which newer calls have in place of the name.
func room(servers string) string {
	data, err := base64.StdEncoding.DecodeString(servers)
	if err != nil {
		if data, err = base64.RawStdEncoding.DecodeString(servers); err != nil {
			return ""
		}
	}
	found, field := "", uint64(0)
	next := func() (uint64, bool) {
		value, n := binary.Uvarint(data)
		if n <= 0 {
			return 0, false
		}
		data = data[n:]
		return value, true
	}
	for len(data) > 0 {
		head := data[0]
		data = data[1:]
		if head == 0 { // the end, and nothing may come after it
			if len(data) > 0 {
				return ""
			}
			return found
		}
		if head>>4 == 0 { // far from the one before, so its number is written out
			far, fine := next()
			if !fine {
				return ""
			}
			field = far >> 1
		} else {
			field += uint64(head >> 4)
		}
		value, fine := next()
		if !fine {
			return ""
		}
		switch head & 15 {
		case 4, 5, 6: // a number, with its sign in the last bit
			if field == 4 && value&1 == 0 && value > 0 {
				found = strconv.FormatUint(value>>1, 10)
			}
		case 8: // words, of which value is the length
			if value > uint64(len(data)) {
				return ""
			}
			if name, named := strings.CutPrefix(string(data[:value]), "ROOM:"); field == 2 && named && name != "" && len(name) < 21 && strings.Trim(name, "0123456789") == "" {
				found = name
			}
			data = data[value:]
		default:
			return ""
		}
	}
	return "" // cut off
}

// wayIn is a line with the room of a call and what the server wants to hear for it, as the app opens it, or nothing.
func wayIn(servers string) string {
	if name := room(servers); name != "" {
		return "\n" + name + " " + servers
	}
	return ""
}

// makings describes what came with a call.
func makings(news *events.FBCallEvent) string {
	var names []string
	if news.Data != nil {
		for name := range news.Data.Attrs { // words of the protocol
			names = append(names, name)
		}
	}
	slices.Sort(names)
	named := "no room in it"
	if room(news.ServerInfoData) != "" {
		named = "with the room"
	}
	return fmt.Sprintf("%s, with %s; about the servers: %s, %s", masked(news.EventType), strings.Join(names, " "), shape(news.ServerInfoData, 3), named)
}

// shape tells how something is written, without a word of it.
func shape(data string, deeper int) string {
	if data == "" {
		return "nothing"
	}
	said := fmt.Sprintf("%d long", len(data))
	if deeper == 0 {
		return said
	}
	var fields map[string]json.RawMessage
	if json.Unmarshal([]byte(data), &fields) == nil && fields != nil {
		var names []string
		for name, value := range fields {
			var words string
			if json.Unmarshal(value, &words) == nil {
				names = append(names, masked(name)+" ("+shape(words, deeper-1)+")")
			} else {
				names = append(names, masked(name))
			}
		}
		slices.Sort(names)
		return said + ", JSON with " + strings.Join(names, ", ")
	}
	if strings.Trim(data, "0123456789") == "" {
		return said + ", a number"
	}
	if inner, err := hex.DecodeString(data); err == nil {
		return said + ", hex of " + shape(string(inner), deeper-1)
	}
	for _, way := range []*base64.Encoding{base64.StdEncoding, base64.RawStdEncoding, base64.URLEncoding, base64.RawURLEncoding} {
		if inner, err := way.DecodeString(data); err == nil && len(data) > 7 {
			return said + ", base64 of " + shape(string(inner), deeper-1)
		}
	}
	if fields := wired([]byte(data)); fields != "" {
		return said + ", protobuf with " + fields
	}
	plain := strings.IndexFunc(data, func(r rune) bool { return r < ' ' || r > '~' }) < 0
	if plain {
		var signs []string
		for _, sign := range ":/.?&=;,|-_" {
			if n := strings.Count(data, string(sign)); n > 0 {
				signs = append(signs, fmt.Sprintf("%d %c", n, sign))
			}
		}
		return said + ", words with " + strings.Join(signs, " ")
	}
	return said + ", bytes"
}

// wired names the fields of a protobuf by number and length, or nothing if it is none.
func wired(data []byte) string {
	var fields []string
	for len(data) > 0 {
		number, kind, n := protowire.ConsumeTag(data)
		if n < 0 || number > 200 {
			return ""
		}
		data = data[n:]
		size := protowire.ConsumeFieldValue(number, kind, data)
		if size < 0 {
			return ""
		}
		fields = append(fields, fmt.Sprintf("%d:%d/%d", number, kind, size))
		data = data[size:]
	}
	return strings.Join(fields, " ")
}

// masked lets a name pass if it is made of words that say nothing about anybody.
func masked(name string) string {
	known := strings.Fields("server info data room id call type conference name url link token key cluster region host port ice turn stun protocol version started ended missed accepted declined rejected answered ringing event")
	for _, word := range strings.FieldsFunc(strings.ToLower(name), func(r rune) bool { return r == '_' || r == '-' }) {
		if !slices.Contains(known, word) {
			return fmt.Sprintf("a name of %d", len(name))
		}
	}
	return name
}
