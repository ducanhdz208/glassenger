package engine

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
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

// Pictures, voice messages, videos and files in encrypted chats lie at Facebook as unreadable files. The message brings the key,
// and the phone fetches and opens a picture when it is looked at, and everything else when it is tapped: see files.go.

// secretURL marks a picture that the app has to ask Media for.
const (
	secretURL = "glassenger:"
	replyMark = "#reply"
)

// The kinds of media, as Facebook calls them when it is asked for a new address.
const (
	mediaImage   = "image"
	mediaSticker = "sticker"
	mediaGIF     = "gif"
	mediaVideo   = "video"
	mediaAudio   = "audio"
	mediaFile    = "file"
)

type media struct {
	Kind    string `json:"kind"`
	Path    string `json:"path,omitempty"`
	Object  string `json:"object,omitempty"`
	Fetch   string `json:"fetch,omitempty"` // stickers from Facebook's shop have only a number
	Detour  string `json:"-"`               // of a picture in a chat that is not encrypted
	Key     []byte `json:"key,omitempty"`
	SHA     []byte `json:"sha,omitempty"`
	Enc     []byte `json:"enc,omitempty"`
	Still   []byte `json:"still,omitempty"` // a small picture that came with a video
	Poster  *media `json:"poster,omitempty"`
	DocLock bool   `json:"doc_lock,omitempty"` // sent as DocumentMessage (uses MediaDocument key) even when shown as GIF
	Width   int64  `json:"-"`
	Height  int64  `json:"-"`
	details
}

// lock is what the key of a file is made for. Whoever takes another one can't open it.
func (m *media) lock() whatsmeow.MediaType {
	if m.DocLock {
		return whatsmeow.MediaDocument
	}
	switch m.Kind {
	case mediaVideo, mediaGIF:
		return whatsmeow.MediaVideo
	case mediaAudio:
		return whatsmeow.MediaAudio
	case mediaFile:
		return whatsmeow.MediaDocument
	}
	return whatsmeow.MediaImage // stickers are opened like images
}

// isPicture tells whether the whole of it can be shown as a picture.
func (m *media) isPicture() bool {
	return m.Kind == mediaImage || m.Kind == mediaSticker || m.Kind == mediaGIF && strings.HasPrefix(m.Mime, "image/")
}

// pictured tells whether there is anything to look at before it is played.
func (m *media) pictured() bool { return m.isPicture() || len(m.Still) > 0 || m.Poster != nil }

// openMedia finds what a message carries besides words, or gives nil. files are newer addresses that came with the history.
func openMedia(content *waConsumerApplication.ConsumerApplication_Content, files []securehistory.ArchiveAttachment) *media {
	var found *media
	var transport *waMediaTransport.WAMediaTransport
	if image := content.GetImageMessage(); image != nil {
		opened, err := image.Decode()
		if err != nil {
			return nil
		}
		transport = opened.GetIntegral().GetTransport()
		found = &media{Kind: mediaImage, Width: int64(opened.GetAncillary().GetWidth()), Height: int64(opened.GetAncillary().GetHeight())}
	} else if sticker := content.GetStickerMessage(); sticker != nil {
		opened, err := sticker.Decode()
		if err != nil {
			return nil
		}
		transport = opened.GetIntegral().GetTransport()
		found = &media{
			Kind: mediaSticker, Fetch: opened.GetAncillary().GetReceiverFetchID(),
			Width: int64(opened.GetAncillary().GetWidth()), Height: int64(opened.GetAncillary().GetHeight()),
		}
	} else if video := content.GetVideoMessage(); video != nil {
		opened, err := video.Decode()
		if err != nil {
			return nil
		}
		about := opened.GetAncillary()
		transport = opened.GetIntegral().GetTransport()
		found = &media{Kind: mediaVideo, Width: int64(about.GetWidth()), Height: int64(about.GetHeight()), details: details{Duration: int64(about.GetSeconds()) * 1000}}
		// A GIF travels as a video, and sometimes a picture does too.
		if about.GetGifPlayback() || strings.HasPrefix(transport.GetAncillary().GetMimetype(), "image/") {
			found.Kind = mediaGIF
		}
	} else if audio := content.GetAudioMessage(); audio != nil {
		opened, err := audio.Decode()
		if err != nil {
			return nil
		}
		about := opened.GetAncillary()
		transport = opened.GetIntegral().GetTransport()
		found = &media{Kind: mediaAudio, details: details{Duration: int64(about.GetSeconds()) * 1000, Wave: firstOf(waveOfBytes(about.GetWaveform()), drawWave(readWave(about.GetWaveformData())))}}
	} else if document := content.GetDocumentMessage(); document != nil {
		opened, err := document.Decode()
		if err != nil {
			return nil
		}
		transport = opened.GetIntegral().GetTransport()
		found = &media{Kind: mediaFile, details: details{Name: document.GetFileName()}}
	} else {
		return nil
	}
	whole := transport.GetIntegral()
	found.Path, found.Key, found.SHA, found.Enc = whole.GetDirectPath(), whole.GetMediaKey(), whole.GetFileSHA256(), whole.GetFileEncSHA256()
	about := transport.GetAncillary()
	found.Object, found.Mime, found.Size = about.GetObjectID(), about.GetMimetype(), int64(about.GetFileLength())
	if found.Kind == mediaFile {
		lowerMime := strings.ToLower(found.Mime)
		lowerName := strings.ToLower(found.Name)
		moves := lowerMime == "image/gif" || lowerMime == "image/webp" || strings.HasPrefix(lowerName, "gif-") && (lowerMime == "" || strings.HasPrefix(lowerMime, "image/"))
		if moves && found.Size <= largestPicture { // a larger one stays a file, which does not have to fit into the memory
			found.Kind = mediaGIF
			found.DocLock = true
			if found.Mime == "" {
				found.Mime = "image/webp"
			}
		}
	}
	if found.Kind == mediaVideo || found.Kind == mediaGIF {
		found.Still = about.GetThumbnail().GetJPEGThumbnail()
		if small := about.GetThumbnail().GetDownloadableThumbnail(); small.GetDirectPath() != "" && len(small.GetMediaKey()) > 0 {
			found.Poster = &media{
				Kind: mediaImage, Path: small.GetDirectPath(), Object: small.GetObjectID(), Key: small.GetMediaKey(), SHA: small.GetFileSHA256(), Enc: small.GetFileEncSHA256(),
			}
		}
	}
	found.fresher(files)
	if found.Fetch == "" && (found.Path == "" || len(found.Key) == 0) {
		return nil
	}
	return found
}

// fresher takes the newer addresses that came with the backup.
func (m *media) fresher(files []securehistory.ArchiveAttachment) {
	for _, file := range files {
		if file.URL != "" && file.ObjectID == m.Object {
			m.Path = onlyPath(file.URL)
		} else if file.URL != "" && m.Poster != nil && file.ObjectID == m.Poster.Object {
			m.Poster.Path = onlyPath(file.URL)
		}
	}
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

var fetching = make(chan struct{}, 5) // no more at a time

// Media fetches and opens the picture of a message, or the one that stands for a video, and tells the name of the file with it.
func (e *Engine) Media(chat, id string) (string, error) {
	if e.store.once(chat, id) > 0 {
		return "", errOnce
	}
	file := e.pictureFile(chat, id)
	lock, _ := e.opening.LoadOrStore(file, &sync.Mutex{})
	lock.(*sync.Mutex).Lock()
	defer lock.(*sync.Mutex).Unlock()
	if info, err := os.Stat(file); err == nil && info.Size() > 0 {
		now := time.Now()
		_ = os.Chtimes(file, now, now) // it was looked at, so it is kept longer
		return file, nil
	}
	m, err := e.known(chat, id)
	if err != nil {
		return "", err
	}
	if m == nil {
		var address string
		of, col := id, "url"
		if base, story := strings.CutSuffix(id, thumbMark); story {
			of, col = base, "thumb"
		} else if base, reply := strings.CutSuffix(id, replyMark); reply {
			of, col = base, "reply_url"
		}
		if e.store.db.QueryRow(`SELECT `+col+` FROM glassenger_messages WHERE chat = ? AND id = ?`, number(chat), of).Scan(&address) != nil || address == "" || strings.HasPrefix(address, secretURL) {
			return "", errors.New("this picture is not known")
		}
		m = &media{Detour: address}
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 60*time.Second)
	defer cancel()
	if m.Kind != "" { // before it takes one of the few places: without an encrypted line it would keep the pictures of all others waiting
		e.waitSecret(ctx, 15*time.Second)
	}
	fetching <- struct{}{}
	defer func() { <-fetching }()
	data, err := e.downloadPicture(ctx, chat, id, m)
	if err != nil {
		e.log.Err(err).Msg("Could not fetch a picture")
		return "", errors.New(plain(err))
	}
	return file, e.keepPicture(file, data)
}

// known is how something encrypted can be opened, or nil where nothing is.
func (e *Engine) known(chat, id string) (*media, error) {
	var text string
	if e.store.db.QueryRow(`SELECT data FROM glassenger_media WHERE chat = ? AND id = ?`, number(chat), id).Scan(&text) != nil {
		return nil, nil
	}
	m := &media{}
	return m, json.Unmarshal([]byte(text), m)
}

// downloadPicture gives what is shown of a message: the picture itself, or the small one that came with a video.
func (e *Engine) downloadPicture(ctx context.Context, chat, id string, m *media) ([]byte, error) {
	if m.Kind == "" || m.isPicture() {
		return e.download(ctx, chat, id, m)
	}
	if len(m.Still) > 0 && m.Poster == nil {
		return m.Still, nil
	}
	if m.Poster == nil {
		return nil, errors.New("there is no picture of it")
	}
	_, secret := e.clients()
	if secret == nil || !secret.WaitForConnection(15*time.Second) {
		return nil, errors.New("encrypted chats are not connected")
	}
	data, err := unseal(ctx, secret, m.Poster)
	if err != nil && len(m.Still) > 0 {
		return m.Still, nil
	}
	return data, err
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
		if expired(m.Detour, time.Now()) {
			of, what := id, "url"
			if base, story := strings.CutSuffix(id, thumbMark); story {
				of, what = base, "thumb"
			} else if base, reply := strings.CutSuffix(id, replyMark); reply {
				of, what = base, "reply_url"
			}
			fresh, err := e.renewed(ctx, client, chat, of, what)
			if err != nil {
				return nil, err
			}
			m.Detour = fresh
		}
		if !strings.HasPrefix(m.Detour, detourPath) {
			return fetchPlain(ctx, m.Detour)
		}
		address, picture, err := e.followDetour(ctx, client, m.Detour)
		if err != nil || picture != nil {
			return picture, err
		}
		return fetchPlain(ctx, address)
	}
	if secret == nil || !secret.WaitForConnection(15*time.Second) {
		return nil, errors.New("encrypted chats are not connected")
	}
	data, err := unseal(ctx, secret, m)
	if again, resignErr := e.resign(ctx, client, chat, id, m, err); !again {
		return data, resignErr
	}
	return unseal(ctx, secret, m)
}

// sealing is what encryption adds to a file on its way, and some room.
const sealing = 64

// unseal fetches something encrypted into the memory. The length that its sender names is only their word, so what comes is counted.
func unseal(ctx context.Context, secret *whatsmeow.Client, m *media) ([]byte, error) {
	ctx = context.WithValue(ctx, atMost{}, int64(largestPicture+sealing))
	return secret.DownloadMediaWithPath(ctx, m.Path, m.Enc, m.SHA, m.Key, m.lock(), "", false)
}

// unsealInto does the same for what goes to the storage.
func unsealInto(ctx context.Context, secret *whatsmeow.Client, m *media, to whatsmeow.File) error {
	ctx = context.WithValue(ctx, atMost{}, int64(mostToFetch+sealing))
	return secret.DownloadMediaWithPathToFile(ctx, m.Path, m.Enc, m.SHA, m.Key, m.lock(), "", false, to)
}

// resign looks why a download failed. Addresses expire, and the backup, once it was unlocked, gives out a new one: then it says true.
func (e *Engine) resign(ctx context.Context, client *messagix.Client, chat, id string, m *media, err error) (again bool, _ error) {
	gone := errors.Is(err, whatsmeow.ErrMediaDownloadFailedWith403) || errors.Is(err, whatsmeow.ErrMediaDownloadFailedWith404) ||
		errors.Is(err, whatsmeow.ErrMediaDownloadFailedWith410)
	device := e.historyDevice()
	if !gone || m.Object == "" || device == nil || device.ID == "" {
		return false, err
	}
	var ts int64
	of, _, _ := strings.Cut(strings.TrimSuffix(id, thumbMark), "#") // the backup knows the message, not its parts
	if err = e.store.db.QueryRow(`SELECT ts FROM glassenger_messages WHERE chat = ? AND id = ?`, number(chat), of).Scan(&ts); err != nil {
		return false, err
	}
	path, err := client.GetSecureHistoryClient().ResignAttachmentPath(ctx, device, chat, of, m.Object, m.Kind, time.UnixMilli(ts))
	if err != nil {
		return false, fmt.Errorf("the address has expired: %w", err)
	}
	m.Path = onlyPath(path)
	if text, err := json.Marshal(m); err == nil {
		_, _ = e.store.db.Exec(`UPDATE glassenger_media SET data = ? WHERE chat = ? AND id = ?`, string(text), number(chat), id)
	}
	return true, nil
}

func fetchSticker(ctx context.Context, client *messagix.Client, id string) ([]byte, error) {
	found, err := client.FetchReceiverFetchMedia(ctx, id)
	if err != nil {
		return nil, err
	}
	return fetchPlain(ctx, found.URL)
}

const largestPicture = 24 << 20

// fetchPlain loads a picture that needs no login.
func fetchPlain(ctx context.Context, address string) ([]byte, error) {
	if !strings.HasPrefix(address, "https://") {
		return nil, errors.New("there is no address for it")
	}
	request, err := http.NewRequestWithContext(ctx, http.MethodGet, address, nil)
	if err != nil {
		return nil, err
	}
	answer, err := carrier.Do(request)
	if err != nil {
		return nil, err
	}
	defer answer.Body.Close()
	if answer.StatusCode != http.StatusOK {
		return nil, errors.New("the picture's server said " + strconv.Itoa(answer.StatusCode))
	}
	data, err := io.ReadAll(io.LimitReader(answer.Body, largestPicture+1))
	if err == nil && len(data) > largestPicture {
		return nil, errors.New("the picture is too large")
	}
	return data, err
}
