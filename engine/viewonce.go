package engine

import (
	"context"
	"crypto/sha256"
	"database/sql"
	"encoding/hex"
	"encoding/json"
	"errors"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"time"

	"go.mau.fi/whatsmeow/proto/waArmadilloApplication"
	waTypes "go.mau.fi/whatsmeow/types"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// Pictures and videos that may be looked at one time. What opens one is kept apart from all other media, so that nothing else in Glassenger
// can get at it, and is deleted as soon as the file was made. That it was looked at stays, so that neither the backup nor a message that
// comes a second time brings it back.

// The states of Message.Once.
const (
	onceNew  = 1
	onceSeen = 2
)

// onceKey is how it can be opened: with a key in an encrypted chat, and at an address in a normal one.
type onceKey struct {
	media
	Address string `json:"address,omitempty"`
	kept    bool   // the sender lets it stay in the chat
}

var errOnce = errors.New("This can only be looked at once")

func (s *archive) once(chat, id string) (once int) {
	_ = s.db.QueryRow(`SELECT once FROM glassenger_messages WHERE chat = ? AND id = ?`, number(chat), id).Scan(&once)
	return
}

// keepOnce stores how a message can be opened, unless it was looked at before.
func (m message) keepOnce(tx *sql.Tx) error {
	switch {
	case m.Once == onceSeen:
		_, err := tx.Exec(`DELETE FROM glassenger_once WHERE chat = ? AND id = ?`, m.Chat, m.ID)
		return err
	case m.secret == nil:
		return nil
	}
	data, err := json.Marshal(m.secret)
	if err != nil {
		return err
	}
	_, err = tx.Exec(`INSERT INTO glassenger_once SELECT chat, id, ?3 FROM glassenger_messages WHERE chat = ?1 AND id = ?2 AND once = 1
		ON CONFLICT (chat, id) DO UPDATE SET data = excluded.data`, m.Chat, m.ID, string(data))
	return err
}

// used marks that it was looked at, and forgets how it can be opened. It tells whether it was still unopened.
func used(tx *sql.Tx, chat int64, id string) (bool, error) {
	done, err := tx.Exec(`UPDATE glassenger_messages SET once = 2 WHERE chat = ? AND id = ? AND once = 1`, chat, id)
	if err != nil {
		return false, err
	}
	rows, err := done.RowsAffected()
	if err != nil {
		return false, err
	}
	_, err = tx.Exec(`DELETE FROM glassenger_once WHERE chat = ? AND id = ?`, chat, id)
	return rows > 0, err
}

func (e *Engine) onceDir() string { return filepath.Join(e.pictures, "once") }

func (e *Engine) onceFile(chat, id, mime string) string {
	name := sha256.Sum256([]byte(chat + "/" + id))
	ending := ".jpg"
	if strings.HasPrefix(mime, "video/") {
		ending = ".mp4"
	}
	return filepath.Join(e.onceDir(), hex.EncodeToString(name[:16])+ending)
}

// OpenOnce fetches what may be looked at one time and tells the name of the file with it. The file is there until CloseOnce, and can't
// be had a second time. Where it could not be fetched, it can be tried again.
func (e *Engine) OpenOnce(chat, id string) (string, error) {
	lock, _ := e.opening.LoadOrStore("once", &sync.Mutex{})
	lock.(*sync.Mutex).Lock()
	defer lock.(*sync.Mutex).Unlock()
	var sender int64
	var once int
	if e.store.db.QueryRow(`SELECT sender, once FROM glassenger_messages WHERE chat = ? AND id = ?`, number(chat), id).Scan(&sender, &once) != nil || once == 0 {
		return "", errors.New("This message can't be opened")
	}
	switch {
	case sender == e.store.self.Load():
		return "", errors.New("Only the people you sent it to can open it")
	case once == onceSeen:
		return "", errors.New("You have already looked at it")
	}
	var data string
	var key onceKey
	if e.store.db.QueryRow(`SELECT data FROM glassenger_once WHERE chat = ? AND id = ?`, number(chat), id).Scan(&data) != nil || json.Unmarshal([]byte(data), &key) != nil {
		return "", errors.New("Open it in Messenger itself")
	}
	ctx, done := e.working(chat, id, 10*time.Minute)
	defer done()
	file := e.onceFile(chat, id, key.Mime)
	if err := e.fetchOnce(ctx, chat, id, &key, file); err != nil {
		if errors.Is(ctx.Err(), context.Canceled) {
			return "", errors.New(Stopped)
		}
		e.log.Err(err).Msg("Could not fetch what is looked at once")
		return "", errors.New(whyNot(err))
	}
	first := false
	e.writing.Lock()
	err := e.store.writeForGood(func(tx *sql.Tx) (err error) {
		first, err = used(tx, number(chat), id)
		return err
	})
	e.writing.Unlock()
	if err != nil || !first { // it was looked at elsewhere in the meantime, or nothing could be noted
		_ = os.Remove(file)
		return "", errors.New("It can't be opened now")
	}
	e.listener.Changed("messages", chat)
	return file, nil
}

func (e *Engine) fetchOnce(ctx context.Context, chat, id string, key *onceKey, file string) error {
	if err := os.MkdirAll(e.onceDir(), 0o700); err != nil {
		return err
	}
	part, err := os.OpenFile(file+".part", os.O_RDWR|os.O_CREATE|os.O_TRUNC, 0o600)
	if err != nil {
		return err
	}
	to := &counted{File: part, total: key.Size, tell: func(share int) { e.tellProgress(chat, id, share) }}
	switch client, _ := e.clients(); {
	case key.Address == "":
		err = e.fetchSecret(ctx, chat, id, &key.media, to)
	case !strings.HasPrefix(key.Address, detourPath):
		err = stream(ctx, key.Address, key.Mime, to)
	case client == nil:
		err = errNotConnected
	default:
		err = e.fetchFrom(ctx, client, key.Address, key.Mime, to)
	}
	if closeErr := part.Close(); err == nil {
		err = closeErr
	}
	if err == nil {
		err = os.Rename(file+".part", file)
	}
	if err != nil {
		_ = os.Remove(file + ".part")
	}
	return err
}

// CloseOnce removes the file of what was looked at.
func (e *Engine) CloseOnce(chat, id string) {
	for _, mime := range []string{"", "video/"} {
		_ = os.Remove(e.onceFile(chat, id, mime))
	}
}

// looked takes what Messenger tells about something that may be looked at once: that it was, that somebody took a picture of the screen
// while doing so, or that its sender has taken it away.
func (e *Engine) looked(info waTypes.MessageInfo, chat, who int64, notif *waArmadilloApplication.Armadillo_Content_RavenActionNotifMessage) bool {
	id := notif.GetKey().GetID()
	self := e.store.self.Load()
	var author int64
	var once int
	if e.store.db.QueryRow(`SELECT sender, once FROM glassenger_messages WHERE chat = ? AND id = ?`, chat, id).Scan(&author, &once) != nil || once == 0 {
		return true
	}
	switch notif.GetActionType() {
	case waArmadilloApplication.Armadillo_Content_RavenActionNotifMessage_SCREENSHOT:
		if who == self {
			return true
		}
		return e.keep(info, message{ID: info.ID, Kind: kindInfo, Text: e.calledHere(chat, who) + " took a screenshot of a view once message"})
	case waArmadilloApplication.Armadillo_Content_RavenActionNotifMessage_PLAYED:
		// By oneself on another device, or by somebody to whom one's own was sent.
		if (who == self) == (author == self) {
			return true
		}
	case waArmadilloApplication.Armadillo_Content_RavenActionNotifMessage_FORCE_DISABLE:
		if who != author {
			return true
		}
	default:
		return true
	}
	return e.alter(info, func(tx *sql.Tx) error {
		_, err := used(tx, chat, id)
		return err
	})
}

// onceOpen reads off a message of a normal chat that it holds something that may be looked at once. It comes as an attachment of the
// kind for that, in one of two shapes. seen tells that Facebook already counts it as looked at.
func onceOpen(m *table.WrappedMessage) (kind string, key onceKey, seen bool, width, height int64, ok bool) {
	of := func(what table.AttachmentType, mime, playable, preview string) {
		kind, key.Kind, key.Mime, ok = kindPhoto, mediaImage, "image/jpeg", true
		key.Address = firstOf(playable, preview)
		if what == table.AttachmentTypeEphemeralVideo {
			kind, key.Kind, key.Mime, key.Address = kindVideo, mediaVideo, "video/mp4", playable
		}
		if strings.HasPrefix(mime, "image/") || strings.HasPrefix(mime, "video/") {
			key.Mime = mime
		}
	}
	ephemeral := func(what table.AttachmentType) bool {
		return what == table.AttachmentTypeEphemeralImage || what == table.AttachmentTypeEphemeralVideo
	}
	if m.IsUnsent || m.IsAdminMessage {
		return
	}
	for _, old := range m.Attachments { // this shape says more
		if !ephemeral(old.AttachmentType) {
			continue
		}
		of(old.AttachmentType, firstOf(old.PlayableUrlMimeType, old.AttachmentMimeType), anyAddress(old.PlayableUrl, old.PlayableUrlFallback), anyAddress(old.PreviewUrl, old.PreviewUrlFallback))
		seen = old.EphemeralMediaState == table.EphemeralMediaStateSeen || old.EphemeralMediaState == table.EphemeralMediaStateReplayed || old.EphemeralMediaState == table.EphemeralMediaStateExpired
		width, height = old.PreviewWidth, old.PreviewHeight
		key.kept = old.EphemeralMediaViewMode == table.EphemeralMediaPermanent
		return
	}
	for _, blob := range m.BlobAttachments {
		if ephemeral(blob.AttachmentType) {
			of(blob.AttachmentType, firstOf(blob.PlayableUrlMimeType, blob.AttachmentMimeType), anyAddress(blob.PlayableUrl, blob.PlayableUrlFallback), anyAddress(blob.PreviewUrlLarge, blob.PreviewUrl, blob.PreviewUrlFallback))
			width, height = blob.PreviewWidth, blob.PreviewHeight
		}
		return // only the first is what the message itself stands for
	}
	return
}

// lookedAtOnce makes of a stored message one that may be looked at once, where it is one.
func lookedAtOnce(stored *message, m *table.WrappedMessage, self int64) {
	kind, key, seen, width, height, ok := onceOpen(m)
	switch {
	case !ok:
		return
	case key.kept: // it stays in the chat like any other
		if key.Address != "" {
			stored.Kind, stored.URL, stored.Width, stored.Height = kind, key.Address, width, height
		}
		return
	case seen:
		stored.Once = onceSeen
	case m.SenderId == self:
		stored.Once = onceNew
	case key.Address == "":
		return // it stays a note that there is something to look at
	default:
		stored.Once, stored.secret = onceNew, &key
	}
	stored.Kind, stored.URL, stored.Text, stored.Width, stored.Height = kind, "", m.Text, width, height
}
