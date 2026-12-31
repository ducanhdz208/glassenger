package engine

import (
	"context"
	"crypto/sha256"
	"encoding/hex"
	"errors"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"os"
	"path/filepath"
	"slices"
	"strings"
	"time"

	"go.mau.fi/mautrix-meta/pkg/messagix"
)

// For many pictures Facebook only gives a path on its own site. The site sends whoever is logged in on to the picture, so the
// app can't load it by itself. Such a path is kept as a detour until the real address is known.

const (
	site       = "https://www.facebook.com"
	detourPath = "/messaging/lightspeed/media_fallback/"
)

// sorted finds the first real address and the first detour among those that Facebook gave.
func sorted(addresses ...string) (real, detour string) {
	for _, address := range addresses {
		switch {
		case strings.HasPrefix(address, "https://"): // never a file, which would be one of the phone's
			real = firstOf(real, address)
		case strings.HasPrefix(address, detourPath):
			detour = firstOf(detour, address)
		}
	}
	return
}

var (
	errElsewhere = errors.New("the picture is not where Facebook said")
	errNoDetour  = errors.New("no detour")
)

// isDetour tells whether a path leads to a picture on the site and to nothing else there: the login goes along.
func isDetour(to *url.URL) bool {
	return strings.HasPrefix(to.Path, detourPath) && !strings.Contains(to.Path, `\`) && !slices.Contains(strings.Split(to.Path, "/"), "..")
}

// followDetour asks the site where a picture is. It gives its address, or the picture itself if the site hands it out at once.
func (e *Engine) followDetour(ctx context.Context, client *messagix.Client, detour string) (address string, picture []byte, err error) {
	if way, wrong := url.Parse(detour); wrong != nil || !strings.HasPrefix(detour, detourPath) || !isDetour(way) {
		return "", nil, errElsewhere
	}
	target := site + detour
	for hop := 0; hop < 3; hop++ {
		headers := client.GetHTTP().BuildHeaders(true, false)
		headers.Set("accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
		headers.Set("sec-fetch-dest", "image")
		headers.Set("sec-fetch-mode", "no-cors")
		headers.Set("sec-fetch-site", "same-origin")
		headers.Set("referer", site+"/messages/")
		answer, body, reqErr := peek(ctx, client, target, headers)
		if reqErr != nil {
			return "", nil, reqErr
		}
		if answer.StatusCode >= 300 && answer.StatusCode < 400 {
			if to, parseErr := url.Parse(answer.Header.Get("Location")); parseErr == nil && isFacebookDetourRedirect(to) {
				client.GetCookies().UpdateFromResponse(answer)
				target = to.String()
				continue
			}
		}
		return whereTo(answer, body)
	}
	return "", nil, fmt.Errorf("%w: too many redirects", errElsewhere)
}

// peek sends one request and follows nobody. Unlike the library it does not read more of the answer than a picture may have.
func peek(ctx context.Context, client *messagix.Client, address string, headers http.Header) (*http.Response, []byte, error) {
	request, err := http.NewRequestWithContext(ctx, http.MethodGet, address, nil)
	if err != nil {
		return nil, nil, err
	}
	request.Header = headers
	web := *client.GetHTTP().HTTP
	web.CheckRedirect = func(*http.Request, []*http.Request) error { return http.ErrUseLastResponse }
	answer, err := web.Do(request)
	if err != nil {
		return nil, nil, err
	}
	defer answer.Body.Close()
	body, err := io.ReadAll(io.LimitReader(answer.Body, largestPicture+1))
	if err == nil && len(body) > largestPicture {
		err = errTooLarge
	}
	return answer, body, err
}

func whereTo(answer *http.Response, body []byte) (string, []byte, error) {
	switch {
	case answer.StatusCode >= 300 && answer.StatusCode < 400:
		to, err := url.Parse(answer.Header.Get("Location"))
		if err != nil || to.Scheme != "https" || !strings.HasSuffix(to.Hostname(), ".fbcdn.net") {
			return "", nil, fmt.Errorf("%w: sent on to another page", errElsewhere)
		}
		return to.String(), nil, nil
	case answer.StatusCode == http.StatusOK && strings.HasPrefix(answer.Header.Get("Content-Type"), "image/") && len(body) > 0:
		return "", body, nil
	}
	return "", nil, fmt.Errorf("%w: answer %d %s", errElsewhere, answer.StatusCode, answer.Header.Get("Content-Type"))
}

// find gives an address for a detour that the app can load. table is orbit_people or orbit_chats.
func (e *Engine) find(ctx context.Context, client *messagix.Client, table string, id int64) error {
	var detour string
	if err := e.store.db.QueryRow(`SELECT detour FROM `+table+` WHERE id = ? AND picture = ''`, id).Scan(&detour); err != nil || detour == "" {
		return errNoDetour
	}
	address, picture, err := e.followDetour(ctx, client, detour)
	if err != nil {
		return err
	}
	if picture != nil {
		name := sha256.Sum256([]byte(fmt.Sprint(table, id, time.Now().UnixNano())))
		file := filepath.Join(e.pictures, "face-"+hex.EncodeToString(name[:12]))
		if err = os.MkdirAll(e.pictures, 0o700); err == nil {
			err = os.WriteFile(file, picture, 0o600)
		}
		if err != nil {
			return err
		}
		address = "file://" + file
	}
	e.writing.Lock()
	defer e.writing.Unlock()
	_, err = e.store.db.Exec(`UPDATE `+table+` SET picture = ? WHERE id = ?`, address, id)
	return err
}

// findGroups finds the pictures of groups. Those of people are looked for one by one, see askFor.
func (e *Engine) findGroups(ctx context.Context, client *messagix.Client) {
	rows, err := e.store.db.Query(`SELECT id FROM orbit_chats WHERE picture = '' AND detour <> '' AND type IN (2, 16) AND activity > 0 AND folder NOT IN ` + hidden + ` ORDER BY activity DESC LIMIT 40`)
	if err != nil {
		return
	}
	var ids []int64
	for rows.Next() {
		var id int64
		if rows.Scan(&id) == nil {
			ids = append(ids, id)
		}
	}
	_ = rows.Close()
	found, wrong := 0, 0
	for _, id := range ids {
		if ctx.Err() != nil || wrong >= 3 { // when it does not work it does not work
			break
		}
		if err = e.find(ctx, client, "orbit_chats", id); err != nil {
			e.log.Err(err).Msg("Could not find the picture of a group")
			wrong++
		} else {
			found, wrong = found+1, 0
		}
		time.Sleep(150 * time.Millisecond)
	}
	if len(ids) > 0 {
		e.log.Info().Msg(fmt.Sprintf("Pictures of groups found: %d of %d", found, len(ids)))
		e.listener.Changed("chats", "")
	}
}
