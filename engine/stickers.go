package engine

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"image"
	encoder "image/jpeg"
	"net/url"
	"os"
	"strconv"
	"strings"
	"time"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/graphql"
)

// Stickers and GIFs to choose from. The packs of stickers are asked for by the library, the two searches are those of Facebook's own page
// (how they look was learned from Pigeon, github.com/DavidScann/pigeon). If their numbers change there is nothing to find until Glassenger is
// updated, and everything else goes on.

const (
	docGIFs     = "CometAnimatedImagePickerSearchResultsRootQuery"
	docStickers = "CometStickerPickerSearchResultsRootQuery"

	largestGIF = 5 << 20 // to send
	quickGIF   = 3 << 20 // to look through
	mostFound  = 60
	foundFor   = 20 * time.Minute // the addresses last longer, but not for ever
)

func init() {
	for name, id := range map[string]string{docGIFs: "23910503388569859", docStickers: "24004987559125954"} {
		graphql.GraphQLDocs[name] = graphql.GraphQLDoc{DocID: id, FriendlyName: name}
	}
}

// Pack is a set of stickers, and Picked is one sticker or GIF of those that can be sent.
type Pack struct {
	ID   string `json:"id"`
	Name string `json:"name"`
}

type Picked struct {
	ID     string `json:"id"`
	Title  string `json:"title,omitempty"`
	URL    string `json:"url"`             // what is sent
	Small  string `json:"small,omitempty"` // what is shown to choose from, where it is another one
	Width  int64  `json:"width,omitempty"` // of what is sent
	Height int64  `json:"height,omitempty"`
}

type foundBefore struct {
	at   time.Time
	text string
}

// found asks once for something and remembers the answer for a while.
func (e *Engine) found(what string, ask func(ctx context.Context, client *messagix.Client) (any, error)) (string, error) {
	if known, ok := e.finds.Load(what); ok && time.Since(known.(foundBefore).at) < foundFor {
		return known.(foundBefore).text, nil
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 25*time.Second)
	defer cancel()
	client := e.waitClient(ctx, 10*time.Second)
	if client == nil {
		return "", errOffline
	}
	answer, err := ask(ctx, client)
	if err != nil {
		e.log.Err(err).Msg("Could not look for stickers or GIFs")
		return "", errors.New(plain(err))
	}
	text := toJSON(answer)
	e.finds.Store(what, foundBefore{time.Now(), text})
	return text, nil
}

// StickerPacks are the sets of stickers that the person has, as JSON.
func (e *Engine) StickerPacks() (string, error) {
	return e.found("packs", func(ctx context.Context, client *messagix.Client) (any, error) {
		all, err := client.FetchStickerTray(ctx)
		packs := []Pack{}
		for _, one := range all {
			packs = append(packs, Pack{one.ID, one.Name})
		}
		return packs, err
	})
}

// StickersIn are the stickers of a set, as JSON.
func (e *Engine) StickersIn(pack string) (string, error) {
	return e.found("pack "+pack, func(ctx context.Context, client *messagix.Client) (any, error) {
		all, err := client.FetchStickerPack(ctx, pack)
		list := []Picked{}
		for _, one := range all {
			if fromFacebook(one.URL) {
				list = append(list, Picked{ID: one.ID, Title: one.Label, URL: one.URL, Width: int64(one.Width), Height: int64(one.Height)})
			}
		}
		return list, err
	})
}

// FindStickers looks for stickers by words.
func (e *Engine) FindStickers(words string) (string, error) {
	words = strings.TrimSpace(words)
	return e.found("stickers "+words, func(ctx context.Context, client *messagix.Client) (any, error) {
		var answer json.RawMessage
		err := ask(ctx, client, docStickers, map[string]any{
			"search_query": words, "sticker_height": 256, "sticker_width": 256, "scale": 1, "stickerInterface": "MESSAGES",
		}, &answer)
		if err != nil {
			return nil, err
		}
		return readStickers(answer), nil
	})
}

// readStickers finds the stickers in an answer, wherever they stand in it: only the search itself was seen, and not all that it can say.
func readStickers(answer json.RawMessage) []Picked {
	list, known := []Picked{}, make(map[string]bool)
	type picture struct {
		URI    string `json:"uri"`
		Width  int64  `json:"width"`
		Height int64  `json:"height"`
	}
	var look func(raw json.RawMessage, deep int)
	look = func(raw json.RawMessage, deep int) {
		if deep > 12 || len(list) >= mostFound {
			return
		}
		var several []json.RawMessage
		if json.Unmarshal(raw, &several) == nil {
			for _, one := range several {
				look(one, deep+1)
			}
			return
		}
		var one struct {
			ID    string   `json:"id"`
			Label string   `json:"label"`
			Image *picture `json:"image"`
			Moves *picture `json:"animated_image"`
		}
		if json.Unmarshal(raw, &one) == nil && one.Image != nil && one.Image.URI != "" && number(one.ID) > 0 {
			shown := one.Image
			if one.Moves != nil && one.Moves.URI != "" {
				shown = one.Moves
			}
			if !known[one.ID] && fromFacebook(shown.URI) {
				known[one.ID] = true
				list = append(list, Picked{ID: one.ID, Title: one.Label, URL: shown.URI, Width: shown.Width, Height: shown.Height})
			}
			return
		}
		for _, key := range inOrder(raw) {
			look(key, deep+1)
		}
	}
	look(answer, 0)
	return list
}

// inOrder gives what an object holds in the order in which it was written. A map would mix the stickers up.
func inOrder(raw json.RawMessage) (values []json.RawMessage) {
	reader := json.NewDecoder(strings.NewReader(string(raw)))
	if start, err := reader.Token(); err != nil || start != json.Delim('{') {
		return nil
	}
	for reader.More() {
		var value json.RawMessage
		if _, err := reader.Token(); err != nil || reader.Decode(&value) != nil {
			return
		}
		values = append(values, value)
	}
	return
}

// FindGIFs looks for GIFs by words, or gives those that many like at the moment.
func (e *Engine) FindGIFs(words string) (string, error) {
	words = strings.TrimSpace(words)
	return e.found("gifs "+words, func(ctx context.Context, client *messagix.Client) (any, error) {
		kind := "SEARCH"
		if words == "" {
			kind = "TRENDING"
		}
		var answer gifAnswer
		err := ask(ctx, client, docGIFs, map[string]any{
			"media_height": 200, "media_width": 200, "query_type": kind, "result_types": []string{"ANIMATION"}, "scale": 1,
			"search_interface": "MESSENGER_INTERFACE", "search_query": words,
		}, &answer)
		if err != nil {
			return nil, err
		}
		for gif, film := range answer.films() {
			e.finds.Store("film "+gif, film)
		}
		return answer.list(), nil
	})
}

type gifFile struct {
	Format string          `json:"format"`
	Mime   string          `json:"mime_type"`
	Width  json.Number     `json:"width"`
	Height json.Number     `json:"height"`
	Size   json.Number     `json:"size_bytes"`
	URL    string          `json:"url"`
	Title  json.RawMessage `json:"title"`
}

func (f *gifFile) moves() bool {
	return f != nil && (f.Format == "GIF" || f.Mime == "image/gif") && fromAnywhere(f.URL)
}

func (f *gifFile) size() int64 { return whole(f.Size) }

func whole(n json.Number) int64 {
	value, _ := n.Float64()
	return int64(value)
}

type gifGroup struct {
	Results []struct {
		ID     json.RawMessage `json:"result_id"`
		Other  json.RawMessage `json:"app_fbid"`
		Source *gifFile        `json:"source"`
		Files  []*gifFile      `json:"media"`
	} `json:"results"`
}

type gifAnswer struct {
	Media struct {
		Groups json.RawMessage `json:"result_group"` // a list of them, or only one
	} `json:"comet_external_media"`
}

func (a *gifAnswer) groups() []gifGroup {
	var groups []gifGroup
	if json.Unmarshal(a.Media.Groups, &groups) != nil {
		groups = make([]gifGroup, 1)
		_ = json.Unmarshal(a.Media.Groups, &groups[0])
	}
	return groups
}

// list takes of each GIF the largest file that can be sent, and the smallest to look at.
func (a *gifAnswer) list() []Picked {
	list, known := []Picked{}, make(map[string]bool)
	for _, group := range a.groups() {
		for _, result := range group.Results {
			id := firstOf(bare(result.ID), bare(result.Other))
			var send, show *gifFile
			for _, file := range append(result.Files, result.Source) {
				if file.moves() && file.size() <= largestGIF && (send == nil || file.size() > send.size()) {
					send = file
				}
				if file != nil && (file.moves() || file.Format == "WEBP" && fromAnywhere(file.URL)) && file.size() <= quickGIF && (show == nil || file.size() < show.size()) {
					show = file
				}
			}
			if id == "" || send == nil || known[id] || len(list) >= mostFound {
				continue
			}
			known[id] = true
			one := Picked{ID: id, URL: send.URL, Width: whole(send.Width), Height: whole(send.Height)}
			if result.Source != nil {
				one.Title = bare(result.Source.Title)
			}
			if show != nil && show.URL != send.URL {
				one.Small = show.URL
			}
			list = append(list, one)
		}
	}
	return list
}

// films are the films that the answer has of its GIFs, by the address of the GIF that list takes.
func (a *gifAnswer) films() map[string]string {
	films := make(map[string]string)
	chosen := make(map[string]string) // the GIF of each result
	for _, one := range a.list() {
		chosen[one.ID] = one.URL
	}
	for _, group := range a.groups() {
		for _, result := range group.Results {
			gif := chosen[firstOf(bare(result.ID), bare(result.Other))]
			var best *gifFile
			for _, file := range result.Files {
				if file != nil && (file.Format == "MP4" || file.Mime == "video/mp4") && fromAnywhere(file.URL) && file.size() <= largestGIF && (best == nil || file.size() > best.size()) {
					best = file
				}
			}
			if gif != "" && best != nil && films[gif] == "" {
				films[gif] = best.URL
			}
		}
	}
	return films
}

// bare is a word or a number out of an answer, whichever of the two it was sent as.
func bare(raw json.RawMessage) string {
	var text string
	if json.Unmarshal(raw, &text) == nil {
		return text
	}
	var n json.Number
	if json.Unmarshal(raw, &n) == nil {
		return n.String()
	}
	return ""
}

func fromAnywhere(address string) bool {
	parsed, err := url.Parse(address)
	return err == nil && parsed.Scheme == "https" && parsed.Host != ""
}

func fromFacebook(address string) bool {
	parsed, err := url.Parse(address)
	if err != nil || parsed.Scheme != "https" {
		return false
	}
	host := strings.ToLower(parsed.Hostname())
	return strings.HasSuffix(host, ".fbcdn.net") || strings.HasSuffix(host, ".fbsbx.com") || strings.HasSuffix(host, ".facebook.com")
}

// SendSticker puts a sticker into a chat, given as the JSON of a Picked.
func (e *Engine) SendSticker(chat, sticker, replyToID string) error {
	return e.sendPicked(chat, sticker, replyToID, fromFacebook, func(one Picked, file string) piece {
		return piece{Kind: kindSticker, File: file, Name: one.ID, Width: one.Width, Height: one.Height}
	})
}

// SendGIF puts a GIF into a chat, given as the JSON of a Picked. In an encrypted chat it goes as the film of it where the search had
// one: that is how Messenger's own apps play a GIF. Otherwise the GIF itself goes, as mautrix-meta sends one.
func (e *Engine) SendGIF(chat, gif, replyToID string) error {
	if sent, err := e.sendFilm(chat, gif, replyToID); sent {
		return err
	}
	return e.sendPicked(chat, gif, replyToID, fromAnywhere, func(one Picked, file string) piece {
		return piece{Kind: kindGIF, File: file, Mime: "image/gif", Width: one.Width, Height: one.Height}
	})
}

// sendFilm sends the film of a GIF into an encrypted chat, with its first picture to stand for it. It says false where there is none, or
// it could not be had: then the GIF itself goes.
func (e *Engine) sendFilm(chat, gif, replyToID string) (bool, error) {
	var one Picked
	if json.Unmarshal([]byte(gif), &one) != nil || !fromAnywhere(one.URL) {
		return false, nil
	}
	film, ok := e.finds.Load("film " + one.URL)
	if !ok || !e.kindOf(number(chat)).IsWhatsApp() {
		return false, nil
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 40*time.Second)
	defer cancel()
	moving, err := fetchPlain(ctx, film.(string))
	still, stillErr := fetchPlain(ctx, one.URL)
	if err != nil || stillErr != nil || len(moving) == 0 {
		return false, nil
	}
	poster, err := firstPicture(still)
	if err != nil {
		return false, nil
	}
	if err = os.MkdirAll(e.pictures, 0o700); err != nil {
		return true, err
	}
	var files []string
	defer func() {
		for _, file := range files {
			_ = os.Remove(file)
		}
	}()
	for _, data := range [][]byte{moving, poster} {
		file, err := os.CreateTemp(e.pictures, "picked-*.part")
		if err != nil {
			return true, err
		}
		files = append(files, file.Name())
		_, err = file.Write(data)
		if errors.Join(err, file.Close()) != nil {
			return true, errors.New("there is no room for it on this phone")
		}
	}
	return true, e.send(chat, []piece{{Kind: kindGIF, File: files[0], Mime: "video/mp4", Poster: files[1], Width: one.Width, Height: one.Height}}, "", replyToID, "")
}

// firstPicture is the first of a GIF, as a JPEG.
func firstPicture(data []byte) ([]byte, error) {
	shape, _, err := image.DecodeConfig(bytes.NewReader(data))
	if err != nil || shape.Width > 2048 || shape.Height > 2048 { // its maker chooses how much memory it takes
		return nil, errors.New("not a picture that Glassenger opens")
	}
	first, _, err := image.Decode(bytes.NewReader(data))
	if err != nil {
		return nil, err
	}
	var made bytes.Buffer
	err = encoder.Encode(&made, first, nil)
	return made.Bytes(), err
}

// from tells where it may be loaded from.
func (e *Engine) sendPicked(chat, picked, replyToID string, from func(address string) bool, make func(one Picked, file string) piece) error {
	var one Picked
	if json.Unmarshal([]byte(picked), &one) != nil || !from(one.URL) {
		return errors.New("This can't be sent")
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 40*time.Second)
	defer cancel()
	data, err := fetchPlain(ctx, one.URL)
	if err != nil || len(data) == 0 {
		return errors.New("Could not be loaded")
	}
	file, err := os.CreateTemp(e.pictures, "picked-*.part")
	if err != nil {
		return err
	}
	defer os.Remove(file.Name())
	_, err = file.Write(data)
	if err = errors.Join(err, file.Close()); err != nil {
		return errors.New("there is no room for it on this phone")
	}
	return e.send(chat, []piece{make(one, file.Name())}, "", replyToID, "")
}

// stickerNumber is by which number Facebook knows a sticker, or 0 where that is not known.
func stickerNumber(m message) int64 {
	n, err := strconv.ParseInt(m.Name, 10, 64)
	if m.Kind != kindSticker || err != nil {
		return 0
	}
	return n
}
