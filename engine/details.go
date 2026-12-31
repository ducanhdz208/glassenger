package engine

import (
	"database/sql"
	"encoding/json"
	"math"
	"strconv"
	"strings"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// details are what is known about a voice message, a video or a file besides its words.
type details struct {
	Duration int64  `json:"duration,omitempty"` // in thousandths of a second
	Size     int64  `json:"size,omitempty"`     // in bytes
	Mime     string `json:"mime,omitempty"`
	Name     string `json:"name,omitempty"` // of a file
	Wave     string `json:"wave,omitempty"` // how loud it is from beginning to end, see drawWave
	Play     string `json:"-"`              // where the whole of it lies, in a chat that is not encrypted; may be a detour
}

// write stores what is known. What is not known now may have been known before, and stays.
func (d details) write(tx *sql.Tx, chat int64, id string) error {
	if d == (details{}) {
		return nil
	}
	_, err := tx.Exec(`UPDATE glassenger_messages SET
			duration = CASE WHEN ?1 > 0 THEN ?1 ELSE duration END, size = CASE WHEN ?2 > 0 THEN ?2 ELSE size END,
			mime = coalesce(nullif(?3, ''), mime), name = coalesce(nullif(?4, ''), name), wave = coalesce(nullif(?5, ''), wave), play = coalesce(nullif(?6, ''), play)
		WHERE chat = ?7 AND id = ?8`, d.Duration, d.Size, d.Mime, d.Name, d.Wave, d.Play, chat, id)
	return err
}

// inherit takes over what this phone knows of something it has sent itself. Facebook does not send all of it back.
func (d *details) inherit(tx *sql.Tx, chat int64, otid, id string) {
	var own details
	if tx.QueryRow(`SELECT duration, size, mime, name, wave FROM glassenger_messages WHERE chat = ? AND otid = ? AND otid <> '' AND id <> ? AND mime <> ''`, chat, otid, id).
		Scan(&own.Duration, &own.Size, &own.Mime, &own.Name, &own.Wave) != nil {
		return
	}
	if d.Duration == 0 {
		d.Duration = own.Duration
	}
	if d.Size == 0 {
		d.Size = own.Size
	}
	d.Mime, d.Name, d.Wave = firstOf(d.Mime, own.Mime), firstOf(d.Name, own.Name), firstOf(d.Wave, own.Wave)
}

func (s *archive) detailsOf(chat int64, id string) (d details, err error) {
	err = s.db.QueryRow(`SELECT duration, size, mime, name, wave, play FROM glassenger_messages WHERE chat = ? AND id = ?`, chat, id).Scan(&d.Duration, &d.Size, &d.Mime, &d.Name, &d.Wave, &d.Play)
	return
}

// addDetails completes messages that were just read. They are in the order of time.
func (s *archive) addDetails(chat int64, list []Message) error {
	if len(list) == 0 {
		return nil
	}
	places := make(map[string]int, len(list))
	for i, m := range list {
		if m.Kind != kindUnsent {
			places[m.ID] = i
		}
	}
	rows, err := s.db.Query(`SELECT id, duration, size, mime, name, wave FROM glassenger_messages
		WHERE chat = ? AND ts BETWEEN ? AND ? AND (duration > 0 OR size > 0 OR mime <> '' OR name <> '')`, chat, list[0].TS, list[len(list)-1].TS)
	if err != nil {
		return err
	}
	defer rows.Close()
	for rows.Next() {
		var id string
		var d details
		if err = rows.Scan(&id, &d.Duration, &d.Size, &d.Mime, &d.Name, &d.Wave); err != nil {
			return err
		}
		if place, ok := places[id]; ok {
			list[place].details = d
		}
	}
	if err = rows.Err(); err != nil {
		return err
	}
	for i := range list {
		if list[i].ReplyKind == kindUnsent { // what was taken back shows neither its picture nor its words in the answers to it
			list[i].ReplyURL, list[i].ReplyText = "", kindUnsent
		}
	}
	return s.addNamed(chat, list, places)
}

// addNamed tells who is named in messages that were just read.
func (s *archive) addNamed(chat int64, list []Message, places map[string]int) error {
	rows, err := s.db.Query(`SELECT id, mentions, once FROM glassenger_messages WHERE chat = ? AND ts BETWEEN ? AND ? AND (mentions <> '' OR once > 0)`, chat, list[0].TS, list[len(list)-1].TS)
	if err != nil {
		return err
	}
	defer rows.Close()
	for rows.Next() {
		var id, named string
		var once int
		if err = rows.Scan(&id, &named, &once); err != nil {
			return err
		}
		if place, ok := places[id]; ok {
			list[place].Mentions = stillNamed(list[place].Text, readMentions(named))
			list[place].Once = once
		}
	}
	if err = rows.Err(); err != nil {
		return err
	}
	return s.hideOnce(chat, list)
}

// hideOnce takes the picture out of answers to what may be looked at one time.
func (s *archive) hideOnce(chat int64, list []Message) error {
	for i := range list {
		if list[i].ReplyURL == "" {
			continue
		}
		var once bool
		if err := s.db.QueryRow(`SELECT coalesce((SELECT once > 0 FROM glassenger_messages WHERE chat = ? AND id = ?), 0)`, chat, list[i].ReplyID).Scan(&once); err != nil {
			return err
		} else if once {
			list[i].ReplyURL = ""
		}
	}
	return nil
}

// kindOfBlob tells what an attachment of a normal message is.
func kindOfBlob(blob *table.LSInsertBlobAttachment) string {
	switch blob.AttachmentType {
	case table.AttachmentTypeImage:
		return kindPhoto
	case table.AttachmentTypeAnimatedImage:
		return kindGIF
	case table.AttachmentTypeVideo:
		return kindVideo
	case table.AttachmentTypeAudio, table.AttachmentTypeSoundBite:
		return kindVoice
	case table.AttachmentTypeEphemeralImage, table.AttachmentTypeEphemeralVideo:
		return kindOnce
	}
	mime := strings.ToLower(firstOf(blob.PlayableUrlMimeType, blob.AttachmentMimeType))
	if mime == "image/gif" || mime == "image/webp" || (strings.HasPrefix(strings.ToLower(blob.Filename), "gif-") && (mime == "" || strings.HasPrefix(mime, "image/"))) {
		return kindGIF
	}
	return kindFile
}

// pictureOfBlob is what is shown of an attachment before anybody taps it. A GIF is shown as it moves, if it is a picture and not a film.
func pictureOfBlob(blob *table.LSInsertBlobAttachment) string {
	switch kindOfBlob(blob) {
	case kindPhoto:
		return anyAddress(blob.PlayableUrl, blob.PlayableUrlFallback, blob.PreviewUrlLarge, blob.PreviewUrl, blob.PreviewUrlFallback)
	case kindGIF:
		mime := strings.ToLower(firstOf(blob.PlayableUrlMimeType, blob.AttachmentMimeType))
		if playable := anyAddress(blob.PlayableUrl, blob.PlayableUrlFallback); playable != "" && (mime == "" || strings.HasPrefix(mime, "image/")) {
			return playable
		}
		return anyAddress(blob.PreviewUrlLarge, blob.PreviewUrl, blob.PreviewUrlFallback, blob.PlayableUrl, blob.PlayableUrlFallback)
	case kindVideo:
		return anyAddress(blob.PreviewUrlLarge, blob.PreviewUrl, blob.PreviewUrlFallback)
	}
	return ""
}

func detailsOfBlob(blob *table.LSInsertBlobAttachment) details {
	d := details{
		Duration: blob.PlayableDurationMs, Size: blob.Filesize, Mime: firstOf(blob.PlayableUrlMimeType, blob.AttachmentMimeType),
		Play: anyAddress(blob.PlayableUrl, blob.PlayableUrlFallback, blob.PreviewUrlLarge),
	}
	switch kindOfBlob(blob) {
	case kindFile:
		d.Name = blob.Filename
	case kindVoice:
		d.Wave = drawWave(readWave(blob.WaveformData))
	case kindOnce:
		return details{}
	}
	return d
}

// anyAddress prefers a real address to a detour.
func anyAddress(addresses ...string) string {
	real, detour := sorted(addresses...)
	return firstOf(real, detour)
}

// ---- How loud a voice message is ----

// mostSamples is how many mautrix-meta sends of a long voice message.
const mostSamples = 300

// readWave reads what Facebook tells about loudness. It takes the shape in which it wants them itself, a bare list, and words with commas between them.
func readWave(text string) []float64 {
	text = strings.TrimSpace(text)
	if text == "" {
		return nil
	}
	var bare []float64
	if json.Unmarshal([]byte(text), &bare) == nil {
		return bare
	}
	var named struct {
		Amplitudes []float64 `json:"amplitudes"`
	}
	if json.Unmarshal([]byte(text), &named) == nil {
		return named.Amplitudes
	}
	for _, word := range strings.Split(text, ",") {
		value, err := strconv.ParseFloat(strings.TrimSpace(word), 64)
		if err != nil {
			return nil
		}
		bare = append(bare, value)
	}
	return bare
}

func waveOfBytes(loud []byte) string {
	values := make([]float64, len(loud))
	for i, value := range loud {
		values[i] = float64(value)
	}
	return drawWave(values)
}

// drawWave writes loudness as one letter per moment, from 0 to v as in numbers with 32 digits. The loudest moment is v, whatever scale it came in.
func drawWave(values []float64) string {
	loudest := 0.0
	for _, value := range values {
		if math.IsNaN(value) || math.IsInf(value, 0) || value < 0 {
			return ""
		}
		loudest = max(loudest, value)
	}
	if loudest == 0 || len(values) < 2 {
		return ""
	}
	count := min(len(values), mostSamples)
	var wave strings.Builder
	for i := range count {
		here := 0.0
		for _, value := range values[i*len(values)/count : (i+1)*len(values)/count] {
			here = max(here, value)
		}
		wave.WriteString(strconv.FormatInt(int64(math.Round(here/loudest*31)), 32))
	}
	return wave.String()
}

// loudness turns the letters back into numbers from 0 to 1.
func loudness(wave string) []float64 {
	values := make([]float64, 0, len(wave))
	for _, letter := range wave {
		value, err := strconv.ParseInt(string(letter), 32, 64)
		if err != nil {
			return nil
		}
		values = append(values, float64(value)/31)
	}
	return values
}
