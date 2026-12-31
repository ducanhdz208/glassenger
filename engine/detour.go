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
	"strconv"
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

// find gives an address for a detour that the app can load. table is glassenger_people or glassenger_chats.
func (e *Engine) find(ctx context.Context, client *messagix.Client, table string, id int64) error {
	detour := e.store.detourOf(table, id)
	if detour == "" {
		return errNoDetour
	}
	address, picture, err := e.followDetour(ctx, client, detour)
	if err != nil {
		if table == "glassenger_chats" && errors.Is(err, errElsewhere) {
			e.noPictureThere(id)
		}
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

// noneFor is how long a group is left alone for which Facebook gave no picture. Some have none any more, and would be asked for at every
// start. News of another picture ends it at once.
const noneFor = 7 * day

// detourOf is the path to a picture that is still to be followed, or nothing.
func (s *archive) detourOf(table string, id int64) (detour string) {
	only := ""
	if table == "glassenger_chats" {
		only = ` AND no_picture < ` + strconv.FormatInt(time.Now().UnixMilli()-noneFor, 10)
	}
	_ = s.db.QueryRow(`SELECT detour FROM `+table+` WHERE id = ? AND picture = ''`+only, id).Scan(&detour)
	return detour
}

// noPictureThere notes that Facebook has answered, and not with a picture. A network that is gone says nothing.
func (e *Engine) noPictureThere(chat int64) {
	e.writing.Lock()
	defer e.writing.Unlock()
	_, _ = e.store.db.Exec(`UPDATE glassenger_chats SET no_picture = ? WHERE id = ?`, time.Now().UnixMilli(), chat)
}

// groupsWithoutPicture are those whose picture is worth looking for.
func (s *archive) groupsWithoutPicture() (ids []int64) {
	rows, err := s.db.Query(`SELECT id FROM glassenger_chats WHERE picture = '' AND detour <> '' AND type IN (2, 16) AND activity > 0 AND no_picture < ? AND folder NOT IN `+hidden+` ORDER BY activity DESC LIMIT 40`,
		time.Now().UnixMilli()-noneFor)
	if err != nil {
		return nil
	}
	defer rows.Close()
	for rows.Next() {
		var id int64
		if rows.Scan(&id) == nil {
			ids = append(ids, id)
		}
	}
	return ids
}

// findGroups finds the pictures of groups. Those of people are looked for one by one, see askFor.
func (e *Engine) findGroups(ctx context.Context, client *messagix.Client) {
	ids := e.store.groupsWithoutPicture()
	found, wrong := 0, 0
	for _, id := range ids {
		if ctx.Err() != nil || wrong >= 3 { // when it does not work it does not work
			break
		}
		if err := e.find(ctx, client, "glassenger_chats", id); err != nil {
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
