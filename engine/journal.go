package engine

import (
	"encoding/json"
	"regexp"
	"strings"
	"sync"
	"time"
)

// journal remembers the last technical lines, for finding out what went wrong. The libraries put all
// kinds of things into their log fields, so only the part, the message and the error are kept,
// without addresses and long numbers.
type journal struct {
	lock  sync.Mutex
	lines []string
}

const journalLength = 200

func (j *journal) Write(line []byte) (int, error) {
	var fields struct{ Level, Part, Message, Error string }
	if json.Unmarshal(line, &fields) == nil {
		text := fields.Level + " " + fields.Part + ": " + fields.Message
		if fields.Error != "" {
			text += " (" + fields.Error + ")"
		}
		j.add(text)
	}
	return len(line), nil
}

func (j *journal) add(text string) {
	j.lock.Lock()
	defer j.lock.Unlock()
	j.lines = append(j.lines, time.Now().Format("15:04:05 ")+tidy(text))
	if len(j.lines) > journalLength {
		j.lines = j.lines[len(j.lines)-journalLength:]
	}
}

func (j *journal) String() string {
	j.lock.Lock()
	defer j.lock.Unlock()
	return strings.Join(j.lines, "\n")
}

var (
	addresses   = regexp.MustCompile(`(https?|wss?)://([^/\s"?]+)[^\s"]*`)
	longNumbers = regexp.MustCompile(`\d{7,}`)
)

func tidy(text string) string {
	return longNumbers.ReplaceAllString(addresses.ReplaceAllString(text, "$1://$2/…"), "#")
}

func plain(err error) string {
	if err == nil {
		return ""
	}
	return tidy(err.Error())
}
