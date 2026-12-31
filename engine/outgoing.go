package engine

import (
	"bytes"
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"image"
	_ "image/gif"
	_ "image/jpeg"
	_ "image/png"
	"math"
	"net/http"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"go.mau.fi/whatsmeow/proto/waMediaTransport"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/httpclient"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// How much Facebook takes, as mautrix-meta found out.
const (
	mostOpen   = 25_000_000
	mostSecret = 100_000_000
)

// piece is one picture, video, voice message or file that goes out. What is in it never crosses the border between the app and the
// engine, only where it lies.
type piece struct {
	Kind     string `json:"kind"`
	File     string `json:"file"`
	Mime     string `json:"mime"`
	Name     string `json:"name"`
	Poster   string `json:"poster"` // a JPEG that stands for a video
	Wave     string `json:"wave"`
	Width    int64  `json:"width"`
	Height   int64  `json:"height"`
	Duration int64  `json:"duration"`
	Gift     bool   `json:"gift"` // the app has no use for the file any more, so it is moved and not copied
	Once     bool   `json:"once"` // to be looked at one time, which Glassenger can't send
}

// MostBytes is how large a file may be in this chat.
func (e *Engine) MostBytes(chat string) int64 {
	if kind, _ := e.store.chatType(number(chat)); kind.IsWhatsApp() {
		return mostSecret
	}
	return mostOpen
}

// SendPictures puts JPEG files, one per line, into a chat.
func (e *Engine) SendPictures(chat, files, replyToID string) error {
	var pieces []piece
	for _, file := range strings.Split(files, "\n") {
		pieces = append(pieces, piece{Kind: kindPhoto, File: file, Mime: jpeg})
	}
	return e.send(chat, pieces, "", replyToID, "")
}

// SendMedia puts pictures, videos, voice messages and files into a chat, described as a JSON list of pieces, with words that go along with
// them or right behind them. They appear there at once and go out one after the other, so that they arrive in this order. The first one
// carries the answer to another message, if there is one.
func (e *Engine) SendMedia(chat, pieces, words, replyToID, mentionsJSON string) error {
	var all []piece
	if err := json.Unmarshal([]byte(pieces), &all); err != nil || len(all) == 0 {
		return errors.New("there is nothing to send")
	}
	return e.send(chat, all, words, replyToID, mentionsJSON)
}

func (e *Engine) send(chat string, pieces []piece, words, replyToID, mentionsJSON string) error {
	return e.sendMarked(chat, pieces, words, replyToID, mentionsJSON, marks{})
}

func (e *Engine) sendMarked(chat string, pieces []piece, words, replyToID, mentionsJSON string, beside marks) error {
	replyToID, _, _ = strings.Cut(replyToID, "#")
	id := number(chat)
	kind := e.kindOf(id)
	most := e.MostBytes(chat)
	for i := range pieces {
		if err := pieces[i].check(most); err != nil {
			return err
		}
	}
	words = strings.TrimSpace(words)
	if err := tooLong(words); err != nil {
		return err
	}
	var ready []message
	now := e.sayAt(len(pieces) + 1)
	for i, one := range pieces {
		m := e.outgoing(id, kind, now+int64(i))
		m.Kind, m.Width, m.Height, m.Forwarded = one.Kind, one.Width, one.Height, beside.Forwarded
		m.details = details{Duration: one.Duration, Mime: one.Mime, Name: one.Name, Wave: one.Wave}
		if one.isPicture() || one.Poster != "" {
			m.URL = secretURL + m.ID
		}
		if one.Kind == kindFile {
			m.Text = one.Name
		}
		if i == 0 {
			m.ReplyID = replyToID
		}
		if words != "" && i == 0 && carriesWords(one.Kind, kind) {
			m.Text, m.mentionsJSON, words = words, mentionsJSON, ""
		}
		to := e.wholeFile(chat, m.ID)
		if one.isPicture() {
			to = e.pictureFile(chat, m.ID)
		} else if one.Poster != "" {
			if _, err := e.keepCopy(one.Poster, e.pictureFile(chat, m.ID)); err != nil {
				m.URL = ""
			}
		}
		keep := e.keepCopy
		if one.Gift {
			keep = e.keepGift
		}
		size, err := keep(one.File, to)
		if err != nil {
			return errors.New("there is no room for it on this phone")
		}
		m.Size = size
		ready = append(ready, m)
	}
	if words != "" { // behind the pictures, and not before them because it is faster
		m := e.outgoing(id, kind, now+int64(len(pieces)))
		m.Kind, m.Text, m.mentionsJSON = kindText, words, mentionsJSON
		ready = append(ready, m)
	}
	for _, m := range ready {
		e.writing.Lock()
		err := e.store.putMessage(m, kind)
		e.writing.Unlock()
		if err != nil {
			return fmt.Errorf("could not store the message: %w", err)
		}
	}
	e.listener.Changed("messages", chat)
	e.listener.Changed("chats", "")
	e.uploadAhead(ready, kind)
	wait, done := e.inTurn(-id, carryTakes)
	go e.guard("sending", func() {
		defer done()
		wait()
		for _, m := range ready {
			e.deliver(m, kind)
		}
	})
	return nil
}

// carriesWords tells whether words can stand in the same message, as a caption. Messenger on the web leaves them out below what is
// encrypted, says mautrix-meta, and a file has no field for them there. Rather than that nobody reads them, they follow as a message.
func carriesWords(what string, kind table.ThreadType) bool {
	return !kind.IsWhatsApp() && (what == kindPhoto || what == kindVideo || what == kindFile)
}

func (p *piece) isPicture() bool {
	return p.Kind == kindPhoto || p.Kind == kindGIF && !film(p.Mime) || p.Kind == kindSticker
}

// film tells whether a GIF is a film and no picture.
func film(mime string) bool { return strings.HasPrefix(mime, "video/") }

// check completes what the app did not say, and refuses what can't be sent.
func (p *piece) check(most int64) error {
	if p.Once { // it must not go out as one that stays
		return errors.New("Glassenger can't send photos and videos to look at once yet")
	}
	info, err := os.Stat(p.File)
	if err != nil || info.IsDir() {
		return errors.New("the " + p.called() + " could not be read")
	}
	if info.Size() == 0 {
		return errors.New("the " + p.called() + " is empty")
	}
	if info.Size() > most {
		return fmt.Errorf("Messenger takes at most %d MB here", most/1_000_000)
	}
	if p.Poster != "" { // it is read into the memory as a whole, and a video can go without it
		if still, err := os.Stat(p.Poster); err != nil || !still.Mode().IsRegular() || still.Size() > largestPicture {
			p.Poster = ""
		}
	}
	switch {
	case p.isPicture():
		file, err := os.Open(p.File)
		if err != nil {
			return errors.New("the picture could not be read")
		}
		defer file.Close()
		if shape, format, err := image.DecodeConfig(file); err == nil {
			p.Width, p.Height, p.Mime = int64(shape.Width), int64(shape.Height), "image/"+format
		} else { // a kind that Go can't look into, such as WebP
			start := make([]byte, 512)
			n, _ := file.ReadAt(start, 0)
			if p.Mime = http.DetectContentType(start[:n]); !strings.HasPrefix(p.Mime, "image/") {
				return errors.New("the picture could not be read")
			}
			if width, height := webpSize(start[:n]); width > 0 && height > 0 {
				p.Width, p.Height = width, height
			}
		}
		if p.Width <= 0 || p.Height <= 0 { // Messenger says "message unavailable" to a picture without a size
			p.Width, p.Height = 512, 512
		}
	case p.Kind == kindGIF:
		if p.Width <= 0 || p.Height <= 0 {
			p.Width, p.Height = 512, 512
		}
	case p.Kind == kindVideo:
		p.Mime = firstOf(p.Mime, "video/mp4")
	case p.Kind == kindVoice:
		p.Mime = firstOf(p.Mime, "audio/mp4")
	case p.Kind == kindFile:
		p.Mime, p.Name = firstOf(p.Mime, "application/octet-stream"), firstOf(cleanName(p.Name), "File")
	default:
		return errors.New("this can't be sent")
	}
	if p.Wave != "" && (len(p.Wave) > mostSamples || loudness(p.Wave) == nil) {
		p.Wave = ""
	}
	return nil
}

// webpSize reads how large a WebP is from its first bytes, or gives 0. Moving stickers are WebP, and Go itself can't look into them.
func webpSize(start []byte) (width, height int64) {
	if len(start) < 30 || string(start[:4]) != "RIFF" || string(start[8:12]) != "WEBP" {
		return 0, 0
	}
	at := func(i int) int64 { return int64(start[i]) }
	switch string(start[12:16]) {
	case "VP8X": // moves, or can be seen through
		return 1 + (at(24) | at(25)<<8 | at(26)<<16), 1 + (at(27) | at(28)<<8 | at(29)<<16)
	case "VP8L":
		if start[20] == 0x2f {
			bits := at(21) | at(22)<<8 | at(23)<<16 | at(24)<<24
			return 1 + bits&0x3fff, 1 + bits>>14&0x3fff
		}
	case "VP8 ":
		if start[23] == 0x9d && start[24] == 0x01 && start[25] == 0x2a {
			return (at(26) | at(27)<<8) & 0x3fff, (at(28) | at(29)<<8) & 0x3fff
		}
	}
	return 0, 0
}

func (p *piece) called() string {
	switch p.Kind {
	case kindPhoto, kindGIF, kindSticker:
		return "picture"
	case kindVideo, kindVoice, kindFile:
		return strings.ToLower(p.Kind)
	}
	return "file"
}

// cleanName leaves out what has a meaning of its own where the name is sent: ends of lines, quotation marks, and folders.
func cleanName(name string) string {
	name = strings.Map(func(r rune) rune {
		if r < ' ' || r == 0x7f {
			return -1
		}
		if r == '"' {
			return '\''
		}
		return r
	}, name)
	if name = strings.TrimSpace(filepath.Base(strings.ReplaceAll(name, "\\", "/"))); name == "." || name == "/" {
		return ""
	}
	return name
}

// sentFile is what of a message goes out, and the name by which Facebook gets it.
func (e *Engine) sentFile(m message) (path, name string) {
	chat := strconv.FormatInt(m.Chat, 10)
	switch m.Kind {
	case kindPhoto, kindSticker:
		_, ending, _ := strings.Cut(m.Mime, "/")
		return e.pictureFile(chat, m.ID), "image." + strings.Replace(firstOf(ending, "jpg"), "jpeg", "jpg", 1)
	case kindGIF:
		if film(m.Mime) {
			return e.wholeFile(chat, m.ID), "video.mp4"
		}
		return e.pictureFile(chat, m.ID), "image.gif"
	case kindVoice:
		return e.wholeFile(chat, m.ID), "voice.m4a"
	case kindVideo:
		return e.wholeFile(chat, m.ID), "video.mp4"
	}
	return e.wholeFile(chat, m.ID), firstOf(cleanName(m.Name), "file")
}

// uploadOpen gives something to Facebook and tells its number there.
func (e *Engine) uploadOpen(ctx context.Context, client *messagix.Client, m message) (int64, error) {
	path, name := e.sentFile(m)
	data, err := os.ReadFile(path)
	if err != nil {
		return 0, errors.New("it is not on the phone any more")
	}
	up := &httpclient.MercuryUploadMedia{Filename: name, MimeType: firstOf(m.Mime, jpeg), MediaData: data}
	if m.Kind == kindVoice {
		up.IsVoiceClip = true
		if loud := loudness(m.Wave); len(loud) > 0 {
			up.WaveformData = &httpclient.WaveformData{Amplitudes: loud, SamplingFrequency: perSecond(len(loud), m.Duration)}
		}
	}
	answer, err := client.GetHTTP().SendMercuryUploadRequest(ctx, m.Chat, up)
	if err != nil {
		return 0, fmt.Errorf("it was not taken: %w", err)
	}
	if answer.Payload.RealMetadata == nil || answer.Payload.RealMetadata.GetFbId() == 0 {
		return 0, errors.New("Facebook gave no number for it")
	}
	return answer.Payload.RealMetadata.GetFbId(), nil
}

// perSecond is how many moments of loudness there are in a second. Without a length it is nine, as with mautrix-meta.
func perSecond(moments int, duration int64) int {
	if duration <= 0 {
		return 9
	}
	return max(1, int(math.Round(float64(moments)*1000/float64(duration))))
}

// tooLargeForMemory is from where on a file is encrypted on the storage of the phone.
const tooLargeForMemory = 4 << 20

// uploadSecret encrypts something and gives it to Facebook, which can't open it. The key goes into the message.
func (e *Engine) uploadSecret(ctx context.Context, secret *whatsmeow.Client, m message) (*waConsumerApplication.ConsumerApplication_Content, error) {
	path, _ := e.sentFile(m)
	kept := mediaOf(m)
	var poster whatsmeow.UploadResponse
	var width, height int64
	still := make(chan struct{})
	go e.guard("poster", func() { // beside the video itself
		defer close(still)
		if m.Kind != kindVideo && !film(m.Mime) || m.URL == "" {
			return
		}
		if small, err := os.ReadFile(e.pictureFile(strconv.FormatInt(m.Chat, 10), m.ID)); err == nil {
			shape, _, _ := image.DecodeConfig(bytes.NewReader(small))
			// The video goes out without its picture rather than not at all, as with mautrix-meta.
			if up, err := secret.Upload(context.WithValue(ctx, allSent{}, nil), small, whatsmeow.MediaImage); err != nil {
				e.log.Err(err).Msg("Could not send the picture of a video")
			} else {
				poster, width, height = up, int64(shape.Width), int64(shape.Height)
			}
		}
	})
	up, err := e.uploadFile(ctx, secret, path, kept.lock(), m)
	if err != nil {
		return nil, err
	}
	kept.fill(up)
	<-still
	if poster.DirectPath != "" {
		kept.Poster = &media{Kind: mediaImage}
		kept.Poster.fill(poster)
	}
	// Remembered, so that it can be fetched again when the phone has tidied it away.
	if text, err := json.Marshal(kept); err == nil {
		e.writing.Lock()
		_ = e.store.write(func(tx *sql.Tx) error {
			_, err := tx.Exec(`INSERT INTO glassenger_media VALUES (?, ?, ?) ON CONFLICT (chat, id) DO UPDATE SET data = excluded.data`, m.Chat, m.ID, string(text))
			return err
		})
		e.writing.Unlock()
	}
	return secretContent(m, up, poster, width, height)
}

// uploadFile encrypts a file. A large one is never in the memory as a whole, and tells how far it has come.
func (e *Engine) uploadFile(ctx context.Context, secret *whatsmeow.Client, path string, lock whatsmeow.MediaType, m message) (up whatsmeow.UploadResponse, err error) {
	info, err := os.Stat(path)
	if err != nil {
		return up, errors.New("it is not on the phone any more")
	}
	if info.Size() <= tooLargeForMemory {
		var data []byte
		if data, err = os.ReadFile(path); err == nil {
			up, err = secret.Upload(ctx, data, lock)
		}
	} else {
		var source, locked *os.File
		if source, err = os.Open(path); err != nil {
			return up, err
		}
		defer source.Close()
		if locked, err = os.CreateTemp(e.pictures, "up-*.part"); err != nil {
			return up, err
		}
		defer os.Remove(locked.Name())
		defer locked.Close()
		once := 1
		if lock == whatsmeow.MediaVideo { // it is read once more before it is sent
			once = 2
		}
		chat := strconv.FormatInt(m.Chat, 10)
		up, err = secret.UploadReader(ctx, source, &counted{File: locked, total: info.Size(), reading: once, tell: func(share int) { e.tellProgress(chat, m.ID, share) }}, lock)
	}
	if err != nil {
		return up, fmt.Errorf("it was not taken: %w", err)
	}
	return up, nil
}

// mediaOf is how something of one's own can be opened again.
func mediaOf(m message) *media {
	kept := &media{Kind: mediaImage, Width: m.Width, Height: m.Height, details: m.details}
	switch m.Kind {
	case kindGIF:
		kept.Kind = mediaGIF
	case kindSticker:
		kept.Kind = mediaSticker
	case kindVideo:
		kept.Kind = mediaVideo
	case kindVoice:
		kept.Kind = mediaAudio
	case kindFile:
		kept.Kind = mediaFile
	}
	return kept
}

func (m *media) fill(up whatsmeow.UploadResponse) {
	m.Path, m.Object, m.Key, m.SHA, m.Enc = up.DirectPath, up.ObjectID, up.MediaKey, up.FileSHA256, up.FileEncSHA256
}

// secretContent describes something for the others in an encrypted chat, field by field as mautrix-meta does it. poster is the picture of a
// video, if it has one.
func secretContent(m message, up, poster whatsmeow.UploadResponse, posterWidth, posterHeight int64) (*waConsumerApplication.ConsumerApplication_Content, error) {
	now := proto.Int64(time.Now().Unix())
	small, low := within400(m.Width, m.Height)
	about := &waMediaTransport.WAMediaTransport_Ancillary{
		Mimetype: proto.String(firstOf(m.Mime, jpeg)), ObjectID: &up.ObjectID, FileLength: proto.Uint64(uint64(m.Size)),
		// Messenger on phones shows nothing without this, says mautrix-meta.
		Thumbnail: &waMediaTransport.WAMediaTransport_Ancillary_Thumbnail{ThumbnailWidth: proto.Uint32(uint32(small)), ThumbnailHeight: proto.Uint32(uint32(low))},
	}
	transport := &waMediaTransport.WAMediaTransport{
		Integral:  &waMediaTransport.WAMediaTransport_Integral{FileSHA256: up.FileSHA256, MediaKey: up.MediaKey, FileEncSHA256: up.FileEncSHA256, DirectPath: &up.DirectPath, MediaKeyTimestamp: now},
		Ancillary: about,
	}
	width, height := proto.Uint32(uint32(m.Width)), proto.Uint32(uint32(m.Height))
	words := &waCommon.MessageText{}
	if m.Text != "" && (m.Kind == kindPhoto || m.Kind == kindVideo) {
		words = secretText(m.Text, m.mentionsJSON)
	}
	content := &waConsumerApplication.ConsumerApplication_Content{}
	var err error
	switch m.Kind {
	case kindVideo, kindGIF:
		// A GIF goes as a video that is no video: Messenger wants it like this.
		video := &waConsumerApplication.ConsumerApplication_VideoMessage{Caption: words}
		extra := &waMediaTransport.VideoTransport_Ancillary{Width: width, Height: height, Caption: words, GifPlayback: proto.Bool(m.Kind == kindGIF), IsHd: proto.Bool(false)}
		if m.Duration > 0 {
			extra.Seconds = proto.Uint32(uint32((m.Duration + 999) / 1000))
		}
		if m.Kind == kindVideo || film(m.Mime) {
			about.FileLength, extra.Sidecar = nil, up.StreamingSidecar
			if poster.DirectPath != "" {
				about.Thumbnail = &waMediaTransport.WAMediaTransport_Ancillary_Thumbnail{
					DownloadableThumbnail: &waMediaTransport.WAMediaTransport_Ancillary_Thumbnail_DownloadableThumbnail{
						FileSHA256: poster.FileSHA256, FileEncSHA256: poster.FileEncSHA256, DirectPath: &poster.DirectPath, MediaKey: poster.MediaKey, MediaKeyTimestamp: now, ObjectID: &poster.ObjectID,
					},
					ThumbnailWidth: proto.Uint32(uint32(posterWidth)), ThumbnailHeight: proto.Uint32(uint32(posterHeight)),
				}
			}
		}
		err = video.Set(&waMediaTransport.VideoTransport{Integral: &waMediaTransport.VideoTransport_Integral{Transport: transport}, Ancillary: extra})
		content.Content = &waConsumerApplication.ConsumerApplication_Content_VideoMessage{VideoMessage: video}
	case kindSticker:
		sticker := &waConsumerApplication.ConsumerApplication_StickerMessage{}
		err = sticker.Set(&waMediaTransport.StickerTransport{
			Integral: &waMediaTransport.StickerTransport_Integral{Transport: transport}, Ancillary: &waMediaTransport.StickerTransport_Ancillary{Width: width, Height: height},
		})
		content.Content = &waConsumerApplication.ConsumerApplication_Content_StickerMessage{StickerMessage: sticker}
	case kindVoice:
		audio := &waConsumerApplication.ConsumerApplication_AudioMessage{PTT: proto.Bool(true)}
		err = audio.Set(&waMediaTransport.AudioTransport{
			Integral:  &waMediaTransport.AudioTransport_Integral{Transport: transport},
			Ancillary: &waMediaTransport.AudioTransport_Ancillary{Seconds: proto.Uint32(uint32(max(1, m.Duration/1000))), Waveform: waveBytes(m.Wave)},
		})
		content.Content = &waConsumerApplication.ConsumerApplication_Content_AudioMessage{AudioMessage: audio}
	case kindFile:
		document := &waConsumerApplication.ConsumerApplication_DocumentMessage{FileName: proto.String(firstOf(cleanName(m.Name), "file"))}
		err = document.Set(&waMediaTransport.DocumentTransport{
			Integral: &waMediaTransport.DocumentTransport_Integral{Transport: transport}, Ancillary: &waMediaTransport.DocumentTransport_Ancillary{},
		})
		content.Content = &waConsumerApplication.ConsumerApplication_Content_DocumentMessage{DocumentMessage: document}
	default:
		picture := &waConsumerApplication.ConsumerApplication_ImageMessage{Caption: words}
		extra := &waMediaTransport.ImageTransport_Ancillary{Width: width, Height: height}
		if max(m.Width, m.Height) > 1600 {
			extra.HdType = waMediaTransport.ImageTransport_Ancillary_HQ_4K.Enum()
		}
		err = picture.Set(&waMediaTransport.ImageTransport{
			Integral: &waMediaTransport.ImageTransport_Integral{Transport: transport}, Ancillary: extra,
		})
		content.Content = &waConsumerApplication.ConsumerApplication_Content_ImageMessage{ImageMessage: picture}
	}
	return content, err
}

func within400(width, height int64) (int64, int64) {
	if longest := max(width, height); longest > 400 {
		return max(1, width*400/longest), max(1, height*400/longest)
	}
	return width, height
}

// waveBytes is loudness as it goes into an encrypted chat, from 0 to 255.
func waveBytes(wave string) []byte {
	loud := loudness(wave)
	if len(loud) == 0 {
		return nil
	}
	values := make([]byte, len(loud))
	for i, value := range loud {
		values[i] = byte(math.Round(value * 255))
	}
	return values
}

// forwardMedia sends what a message carries to another chat. It is fetched first if it is not on the phone.
func (e *Engine) forwardMedia(fromChat, id, toChat string) error {
	var one piece
	var words string
	if err := e.store.db.QueryRow(`SELECT kind, text, width, height, duration, mime, name, wave FROM glassenger_messages WHERE chat = ? AND id = ?`, number(fromChat), id).
		Scan(&one.Kind, &words, &one.Width, &one.Height, &one.Duration, &one.Mime, &one.Name, &one.Wave); err != nil {
		return errors.New("Message not found")
	}
	var err error
	if one.Kind == kindSticker {
		one.File, err = e.Media(fromChat, id)
	} else {
		one.File, err = e.File(fromChat, id)
	}
	if err != nil {
		e.log.Err(err).Msg("Could not fetch something to forward it")
		return errors.New("Could not open the " + one.called() + " to forward it")
	}
	if one.Kind == kindFile && words == one.Name {
		words = ""
	}
	if one.Kind == kindGIF && strings.HasPrefix(one.Mime, "video/") {
		one.Kind = kindVideo
	}
	if one.Kind == kindVideo {
		one.Poster, _ = e.Media(fromChat, id)
	}
	secretly := e.kindOf(number(toChat)).IsWhatsApp()
	if one.Kind == kindSticker && !secretly && number(one.Name) == 0 { // nobody knows which one it is, so it goes as the picture that it is
		one.Kind = kindPhoto
	}
	return e.sendMarked(toChat, []piece{one}, words, "", "", marks{Forwarded: secretly})
}

// settled gives the files of a message the name that it got from Facebook. They are moved: Android allows no second name for a file.
func (e *Engine) settled(m message, newID string) {
	if m.Kind == kindText || newID == "" || newID == m.ID {
		return
	}
	chat := strconv.FormatInt(m.Chat, 10)
	_ = os.Rename(e.pictureFile(chat, m.ID), e.pictureFile(chat, newID))
	_ = os.Rename(e.wholeFile(chat, m.ID), e.wholeFile(chat, newID))
}
