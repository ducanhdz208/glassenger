package engine

import (
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"fmt"
	"slices"
	"strings"

	"google.golang.org/protobuf/encoding/protowire"

	"go.mau.fi/whatsmeow/types/events"
)

// Facebook sends something about its servers along with a call. It may name the room, and whoever knows that need not wait for the page of
// the chat to ring. What it looks like is not known yet, so the journal tells its makings, and never what is in it: it may open the call.

// makings describes what came with a call.
func makings(news *events.FBCallEvent) string {
	var names []string
	if news.Data != nil {
		for name := range news.Data.Attrs { // words of the protocol
			names = append(names, name)
		}
	}
	slices.Sort(names)
	return fmt.Sprintf("%s, with %s; about the servers: %s", masked(news.EventType), strings.Join(names, " "), shape(news.ServerInfoData, 3))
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
