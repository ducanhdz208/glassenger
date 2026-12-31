package engine

import (
	"crypto/sha256"
	"encoding/hex"
	"os"
	"path/filepath"
	"strconv"

	"go.mau.fi/mautrix-meta/pkg/messagix/methods"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

const jpeg = "image/jpeg"

// pictureFile is where the opened picture of a message lies, whether it was fetched or is one's own.
func (e *Engine) pictureFile(chat, id string) string {
	name := sha256.Sum256([]byte(chat + "/" + id))
	return filepath.Join(e.pictures, hex.EncodeToString(name[:16]))
}

func (e *Engine) keepPicture(file string, data []byte) error {
	if err := os.MkdirAll(e.pictures, 0o700); err != nil {
		return err
	}
	// Under another name first, or a picture that was cut off would pass for a whole one.
	if err := os.WriteFile(file+".part", data, 0o600); err != nil {
		return err
	}
	return os.Rename(file+".part", file)
}

// outgoing is a message that is about to be sent, still without anything in it.
func (e *Engine) outgoing(chat int64, kind table.ThreadType, at int64) message {
	otid := methods.GenerateEpochID()
	m := message{Chat: chat, Sender: e.store.self.Load(), TS: at, State: stateSending}
	if kind.IsWhatsApp() {
		m.ID = strconv.FormatInt(otid&^deviceKindBits, 10)
		m.Expires = endOf(settingOf(e.timerOf(chat)), at)
	} else {
		m.OTID = strconv.FormatInt(otid, 10)
		m.ID = "local:" + m.OTID
	}
	return m
}

// kindOf tells what kind of chat it is, and asks Facebook when it is not in the list.
func (e *Engine) kindOf(chat int64) table.ThreadType {
	kind, _ := e.store.chatType(chat)
	if kind == table.UNKNOWN_THREAD_TYPE {
		e.meeting.Lock() // whoever opened the chat has already asked, and one answer is enough
		defer e.meeting.Unlock()
		kind, _ = e.store.chatType(chat)
	}
	if kind == table.UNKNOWN_THREAD_TYPE {
		e.meet(chat)
		kind, _ = e.store.chatType(chat)
	}
	return kind
}
