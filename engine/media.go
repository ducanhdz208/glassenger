package engine

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"go.mau.fi/whatsmeow/proto/waMediaTransport"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/securehistory"
)

// Pictures in encrypted chats lie at Facebook as unreadable files. The message brings the key, and the phone
// fetches and opens a picture when it is looked at.

// secretURL marks a picture that the app has to ask Media for.
const secretURL = "orbit:"

type media struct {
	Kind   string `json:"kind"` // image or sticker, as Facebook calls them
	Path   string `json:"path,omitempty"`
	Object string `json:"object,omitempty"`
	Fetch  string `json:"fetch,omitempty"` // stickers from Facebook's shop have only a number
	Detour string `json:"-"`               // of a picture in a chat that is not encrypted
	Key    []byte `json:"key,omitempty"`
	SHA    []byte `json:"sha,omitempty"`
	Enc    []byte `json:"enc,omitempty"`
	Width  int64  `json:"-"`
	Height int64  `json:"-"`
}

// openMedia finds the picture in a message, or gives nil. files are newer addresses that came with the history.
func openMedia(content *waConsumerApplication.ConsumerApplication_Content, files []securehistory.ArchiveAttachment) *media {
	var found *media
	var transport *waMediaTransport.WAMediaTransport
	if image := content.GetImageMessage(); image != nil {
		opened, err := image.Decode()
		if err != nil {
			return nil
		}
		transport = opened.GetIntegral().GetTransport()
		found = &media{Kind: "image", Width: int64(opened.GetAncillary().GetWidth()), Height: int64(opened.GetAncillary().GetHeight())}
	} else if sticker := content.GetStickerMessage(); sticker != nil {
		opened, err := sticker.Decode()
		if err != nil {
			return nil
		}
		transport = opened.GetIntegral().GetTransport()
		found = &media{
			Kind: "sticker", Fetch: opened.GetAncillary().GetReceiverFetchID(),
			Width: int64(opened.GetAncillary().GetWidth()), Height: int64(opened.GetAncillary().GetHeight()),
		}
	} else {
		return nil
	}
	whole := transport.GetIntegral()
	found.Path, found.Key, found.SHA, found.Enc = whole.GetDirectPath(), whole.GetMediaKey(), whole.GetFileSHA256(), whole.GetFileEncSHA256()
	found.Object = transport.GetAncillary().GetObjectID()
	for _, file := range files {
		if file.URL != "" && file.ObjectID == found.Object {
			found.Path = onlyPath(file.URL)
		}
	}
	if found.Fetch == "" && (found.Path == "" || len(found.Key) == 0) {
		return nil
	}
	return found
}

// onlyPath leaves out the server: which one to ask is decided when the picture is fetched.
func onlyPath(address string) string {
	if _, rest, ok := strings.Cut(address, "://"); ok {
		if _, path, ok := strings.Cut(rest, "/"); ok {
			return "/" + path
		}
	}
	return address
}

var fetching = make(chan struct{}, 3) // no more than three at a time

// Media fetches and opens the picture of an encrypted message and tells the name of the file with it.
func (e *Engine) Media(chat, id string) (string, error) {
	var text, detour string
	if err := e.store.db.QueryRow(`SELECT data FROM orbit_media WHERE chat = ? AND id = ?`, number(chat), id).Scan(&text); err != nil {
		text = "{}"
		if e.store.db.QueryRow(`SELECT url FROM orbit_messages WHERE chat = ? AND id = ?`, number(chat), id).Scan(&detour) != nil || !strings.HasPrefix(detour, detourPath) {
			return "", errors.New("this picture is not known")
		}
	}
	name := sha256.Sum256([]byte(chat + "/" + id))
	file := filepath.Join(e.pictures, hex.EncodeToString(name[:16]))
	lock, _ := e.opening.LoadOrStore(file, &sync.Mutex{})
	lock.(*sync.Mutex).Lock()
	defer lock.(*sync.Mutex).Unlock()
	if info, err := os.Stat(file); err == nil && info.Size() > 0 {
		now := time.Now()
		_ = os.Chtimes(file, now, now) // it was looked at, so it is kept longer
		return file, nil
	}
	var m media
	if err := json.Unmarshal([]byte(text), &m); err != nil {
		return "", err
	}
	m.Detour = detour
	fetching <- struct{}{}
	defer func() { <-fetching }()
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 60*time.Second)
	defer cancel()
	data, err := e.download(ctx, chat, id, &m)
	if err != nil {
		e.log.Err(err).Msg("Could not fetch a picture")
		return "", errors.New(plain(err))
	}
	if err = os.MkdirAll(e.pictures, 0o700); err != nil {
		return "", err
	}
	// Under another name first, or a picture that was cut off would pass for a whole one.
	if err = os.WriteFile(file+".part", data, 0o600); err != nil {
		return "", err
	}
	return file, os.Rename(file+".part", file)
}

func (e *Engine) download(ctx context.Context, chat, id string, m *media) ([]byte, error) {
	client, secret := e.clients()
	if client == nil {
		return nil, errors.New("not connected")
	}
	if m.Fetch != "" {
		return fetchSticker(ctx, client, m.Fetch)
	}
	if m.Detour != "" {
		address, picture, err := e.followDetour(ctx, client, m.Detour)
		if err != nil || picture != nil {
			return picture, err
		}
		return fetchPlain(ctx, address)
	}
	if secret == nil || !secret.WaitForConnection(15*time.Second) {
		return nil, errors.New("encrypted chats are not connected")
	}
	kind := whatsmeow.MediaImage // stickers are opened like images
	data, err := secret.DownloadMediaWithPath(ctx, m.Path, m.Enc, m.SHA, m.Key, kind, "", false)
	gone := errors.Is(err, whatsmeow.ErrMediaDownloadFailedWith403) || errors.Is(err, whatsmeow.ErrMediaDownloadFailedWith404) ||
		errors.Is(err, whatsmeow.ErrMediaDownloadFailedWith410)
	device := e.historyDevice()
	if !gone || m.Object == "" || device == nil || device.ID == "" {
		return data, err
	}
	// Addresses expire. The backup, once it was unlocked, gives out a new one.
	var ts int64
	if err = e.store.db.QueryRow(`SELECT ts FROM orbit_messages WHERE chat = ? AND id = ?`, number(chat), id).Scan(&ts); err != nil {
		return nil, err
	}
	path, err := client.GetSecureHistoryClient().ResignAttachmentPath(ctx, device, chat, id, m.Object, m.Kind, time.UnixMilli(ts))
	if err != nil {
		return nil, fmt.Errorf("the address has expired: %w", err)
	}
	m.Path = onlyPath(path)
	if text, err := json.Marshal(m); err == nil {
		_, _ = e.store.db.Exec(`UPDATE orbit_media SET data = ? WHERE chat = ? AND id = ?`, string(text), number(chat), id)
	}
	return secret.DownloadMediaWithPath(ctx, m.Path, m.Enc, m.SHA, m.Key, kind, "", false)
}

func fetchSticker(ctx context.Context, client *messagix.Client, id string) ([]byte, error) {
	found, err := client.FetchReceiverFetchMedia(ctx, id)
	if err != nil {
		return nil, err
	}
	return fetchPlain(ctx, found.URL)
}

// fetchPlain loads a picture that needs no login.
func fetchPlain(ctx context.Context, address string) ([]byte, error) {
	request, err := http.NewRequestWithContext(ctx, http.MethodGet, address, nil)
	if err != nil {
		return nil, err
	}
	answer, err := http.DefaultClient.Do(request)
	if err != nil {
		return nil, err
	}
	defer answer.Body.Close()
	if answer.StatusCode != http.StatusOK {
		return nil, errors.New("the picture's server said " + strconv.Itoa(answer.StatusCode))
	}
	return io.ReadAll(io.LimitReader(answer.Body, 24<<20))
}

// tidyPictures deletes opened pictures that nobody has looked at for a while. They can be fetched again.
func (e *Engine) tidyPictures() {
	files, _ := os.ReadDir(e.pictures)
	for _, file := range files {
		if info, err := file.Info(); err == nil && time.Since(info.ModTime()) > 21*24*time.Hour {
			_ = os.Remove(filepath.Join(e.pictures, file.Name()))
		}
	}
}
