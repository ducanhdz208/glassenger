package engine

import (
	"context"
	"crypto/sha256"
	"database/sql"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"net/url"
	"os"
	"path/filepath"
	"slices"
	"strconv"
	"strings"
	"sync"
	"time"

	"go.mau.fi/util/exhttp"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/graphql"
	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// The themes of Messenger: colours and pictures that the people of a chat choose for everybody in it. Every chat names the number
// of its theme. What that looks like is asked for apart, as Facebook's page does: a list of all that can be chosen, and single ones
// that are not in it, such as those of last year.
//
// Where this was learned from: the list and its answer from messenger-mac (github.com/ksiemionek/messenger-mac, engine/threadprops.go),
// fbchat-v2 (github.com/m008v/fbchat-v2) and ws3-fca (github.com/nethgraves/ws3-fca); the single theme from Hermes
// (github.com/gklka/Hermes, LibHermes/themes.go) and, for its number, from what meta-doc-id (github.com/TonyRL/meta-doc-id) reads out of
// Facebook's own scripts; the task that sets one, number 43, from the first three. The numbers of the documents change from time to
// time; then the themes that are known stay, and there are no new ones until Glassenger is updated.

const (
	docThemes = "MWPThreadThemeQuery_AllThemesQuery"
	docTheme  = "MWPThreadThemeProviderQuery"

	classicTheme = 196241301102133 // the blue that every chat begins with

	themesEvery = day         // the list
	themeLook   = 20000       // what a chat wears; the app asks every 30 seconds while the chat is on the screen
	themeRest   = time.Hour   // after Facebook refused to tell that
	themeAgain  = 7 * day     // a single one that Facebook did not tell
	themeResign = 6 * 3600000 // a single one whose picture has another address by now
)

// Who told the theme of a chat. The chat before it was encrypted has one as well, which counts as long as there is no better word.
const (
	toldByNobody = 0
	toldByOldOne = 1
	toldByItself = 2
)

func init() {
	for name, id := range map[string]string{docThemes: "24474714052117636", docTheme: "27838938182397954"} {
		graphql.GraphQLDocs[name] = graphql.GraphQLDoc{DocID: id, FriendlyName: name}
	}
}

// Theme is one of them as the app gets it.
type Theme struct {
	ID      string     `json:"id"`
	Name    string     `json:"name"`
	Usual   bool       `json:"usual,omitempty"`   // the one without anything of its own
	Offered bool       `json:"offered,omitempty"` // can be chosen in Messenger now
	Light   ThemeSide  `json:"light"`
	Dark    *ThemeSide `json:"dark,omitempty"`
}

// ThemeSide is how a theme looks by day or by night. Colours are ARGB, and 0 where Messenger leaves them to the app.
type ThemeSide struct {
	Own        []int64 `json:"own,omitempty"` // one's own bubbles, from the top of the screen to its bottom
	OwnWords   int64   `json:"ownWords,omitempty"`
	Theirs     []int64 `json:"theirs,omitempty"`
	TheirWords int64   `json:"theirWords,omitempty"`
	Ground     []int64 `json:"ground,omitempty"`
	Picture    string  `json:"picture,omitempty"` // the address of what lies behind the messages
	Bar        int64   `json:"bar,omitempty"`     // the header
	Field      int64   `json:"field,omitempty"`   // where one writes
	Accent     int64   `json:"accent,omitempty"`  // what can be tapped there
	Pill       int64   `json:"pill,omitempty"`    // below reactions
}

// ---- Reading what Facebook says ----

// rawTheme is a theme in the words of Facebook, light and dark ones alike.
type rawTheme struct {
	ID          json.RawMessage `json:"id"` // a text or a number
	Name        string          `json:"accessibility_label"`
	Mode        string          `json:"app_color_mode"`
	Fallback    string          `json:"fallback_color"`
	Gradient    []string        `json:"gradient_colors"`
	Words       string          `json:"message_text_color"`
	Theirs      []string        `json:"inbound_message_gradient_colors"`
	TheirWords  string          `json:"inbound_message_text_color"`
	Ground      []string        `json:"background_gradient_colors"`
	Bar         string          `json:"title_bar_background_color"`
	Composer    string          `json:"composer_background_color"`
	Field       string          `json:"composer_input_background_color"`
	Accent      string          `json:"composer_tint_color"`
	Pill        string          `json:"reaction_pill_background_color"`
	Alternative []*rawTheme     `json:"alternative_themes"`
	Picture     *struct {
		Image struct {
			URI string `json:"uri"`
		} `json:"image"`
	} `json:"background_asset"`
}

type themesAnswer struct {
	Themes []json.RawMessage `json:"messenger_thread_themes"`
}

type themeAnswer struct {
	Theme *rawTheme `json:"messenger_thread_theme"`
}

// colour reads "AARRGGBB", or "RRGGBB" for a solid one. What can't be read, and what can't be seen, is no colour.
func colour(text string) int64 {
	text = strings.TrimPrefix(strings.TrimSpace(text), "#")
	if len(text) == 6 {
		text = "FF" + text
	}
	value, err := strconv.ParseUint(text, 16, 32)
	if err != nil || len(text) != 8 || value>>24 == 0 {
		return 0
	}
	return int64(value)
}

func colours(texts []string) (list []int64) {
	for _, text := range texts {
		if c := colour(text); c != 0 {
			list = append(list, c)
		}
	}
	return
}

// onlyTheirs lets no address through but those of Facebook's own servers for pictures.
func onlyTheirs(address string) string {
	if to, err := url.Parse(address); err != nil || to.Scheme != "https" || !strings.HasSuffix(to.Hostname(), ".fbcdn.net") {
		return ""
	}
	return address
}

func (r *rawTheme) side() ThemeSide {
	s := ThemeSide{
		Own: colours(r.Gradient), OwnWords: colour(r.Words), Theirs: colours(r.Theirs), TheirWords: colour(r.TheirWords), Ground: colours(r.Ground),
		Bar: colour(r.Bar), Field: colour(firstOf(r.Field, r.Composer)), Accent: colour(r.Accent), Pill: colour(r.Pill),
	}
	if fallback := colour(r.Fallback); len(s.Own) == 0 && fallback != 0 {
		s.Own = []int64{fallback}
	}
	if r.Picture != nil {
		s.Picture = onlyTheirs(r.Picture.Image.URI)
	}
	return s
}

// usualBlues are what Facebook falls back on for the theme that is none.
var usualBlues = map[int64]bool{0xFF0099FF: true, 0xFF0084FF: true, 0xFF0A7CFF: true, 0xFF0078FF: true}

func (r *rawTheme) read() (t Theme, ok bool) {
	if t.ID = strings.Trim(string(r.ID), `"`); number(t.ID) == 0 {
		return t, false
	}
	t.Name = strings.TrimSpace(strings.TrimSuffix(strings.TrimSpace(r.Name), " theme"))
	t.Light = r.side()
	night := func(s ThemeSide) { t.Dark = &s }
	if r.Mode == "DARK" {
		night(t.Light)
	}
	for _, other := range r.Alternative {
		if other == nil {
			continue
		}
		if s := other.side(); other.Mode == "DARK" {
			night(s)
		} else if r.Mode == "DARK" {
			t.Light = s
		}
	}
	t.Usual = number(t.ID) == classicTheme || len(r.Gradient)+len(r.Theirs)+len(r.Ground) == 0 && r.Accent == "" && t.Light.Picture == "" && usualBlues[colour(r.Fallback)]
	return t, len(t.Light.Own) > 0 || t.Light.Picture != "" || t.Usual
}

func askThemes(ctx context.Context, client *messagix.Client) ([]Theme, error) {
	var answer themesAnswer
	if err := ask(ctx, client, docThemes, map[string]any{"version": "default"}, &answer); err != nil {
		return nil, err
	}
	return answer.list()
}

func (a *themesAnswer) list() (list []Theme, err error) {
	for _, one := range a.Themes {
		var raw rawTheme
		if json.Unmarshal(one, &raw) != nil { // one that is not understood must not cost all the others
			continue
		}
		if t, ok := raw.read(); ok {
			list = append(list, t)
		}
	}
	if len(list) == 0 {
		return nil, errors.New("no themes in the answer")
	}
	return list, nil
}

func askTheme(ctx context.Context, client *messagix.Client, id int64) (t Theme, err error) {
	var answer themeAnswer
	if err = ask(ctx, client, docTheme, map[string]any{"id": strconv.FormatInt(id, 10)}, &answer); err != nil {
		return
	}
	if answer.Theme == nil {
		return t, errors.New("no theme in the answer")
	}
	t, ok := answer.Theme.read()
	if !ok {
		return t, errors.New("an empty theme in the answer")
	}
	t.ID = strconv.FormatInt(id, 10) // the chat goes by this number, even if Facebook answers with the light one of a pair
	return t, nil
}

// ---- Keeping ----

// keepThemes stores what was told. whole says that these are all that can be chosen; others stay for the chats that wear them.
func (s *archive) keepThemes(list []Theme, whole bool) error {
	now := time.Now().UnixMilli()
	return s.write(func(tx *sql.Tx) error {
		if whole {
			if _, err := tx.Exec(`UPDATE glassenger_themes SET rank = -1`); err != nil {
				return err
			}
		}
		for rank, t := range list {
			t.Offered = false // is told by the rank
			if !whole {
				rank = -1
			}
			if _, err := tx.Exec(`INSERT INTO glassenger_themes (id, data, rank, asked) VALUES (?, ?, ?, ?) ON CONFLICT (id) DO UPDATE SET
				data = excluded.data, asked = excluded.asked, rank = CASE WHEN excluded.rank < 0 THEN rank ELSE excluded.rank END`, number(t.ID), toJSON(t), rank, now); err != nil {
				return err
			}
		}
		return nil
	})
}

func (s *archive) theme(id int64) (t Theme, asked int64, known bool) {
	var data string
	if s.db.QueryRow(`SELECT data, asked FROM glassenger_themes WHERE id = ?`, id).Scan(&data, &asked) != nil || data == "" {
		return t, asked, false
	}
	return t, asked, json.Unmarshal([]byte(data), &t) == nil
}

func (s *archive) themes() ([]Theme, error) {
	rows, err := s.db.Query(`SELECT data, rank >= 0 FROM glassenger_themes WHERE data <> '' ORDER BY rank < 0, rank, id`)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	list := []Theme{}
	for rows.Next() {
		var data string
		var t Theme
		if err = rows.Scan(&data, &t.Offered); err != nil {
			return nil, err
		}
		offered := t.Offered
		if json.Unmarshal([]byte(data), &t) != nil {
			continue
		}
		t.Offered = offered
		list = append(list, t)
	}
	return list, rows.Err()
}

// wear notes the theme of a chat, unless somebody who knows better has told another one. chosen says that somebody has just done that.
// Otherwise a theme that differs is only news where the chat itself had told one before.
func (a *applier) wear(chat, theme, by int64, chosen bool) {
	var before, told int64
	if a.err == nil && by == toldByItself && a.tx.QueryRow(`SELECT theme, theme_by FROM glassenger_chats WHERE id = ?`, chat).Scan(&before, &told) == nil &&
		!sameTheme(before, theme) && (chosen || told == toldByItself) {
		a.themed = append(a.themed, rethemed{chat, theme})
	}
	a.run(`UPDATE glassenger_chats SET theme = ?1, theme_by = ?2, theme_at = CASE WHEN ?2 = 2 THEN ?4 ELSE theme_at END WHERE id = ?3 AND theme_by <= ?2`, theme, by, chat, time.Now().UnixMilli())
}

// themes reads who has just changed what. Encrypted chats are named by the key that they have in Facebook's own list, see chat.
func (a *applier) themes(news *table.LSTable) {
	for _, t := range news.LSUpdateThreadTheme { // somebody has just chosen it: the chat, the theme and its colour
		id := a.chat(t.ThreadKey)
		a.wear(id, t.Unknown1, toldByItself, true)
		a.run(`UPDATE glassenger_chats SET theme_color = ? WHERE id = ?`, t.Unknown2&0xFFFFFFFF, id)
	}
	for _, l := range news.LSCreateOpenToE2EEThreadLink {
		a.inherit(l.ArmadilloThreadID, l.OpenThreadID, toldByOldOne)
	}
}

// inherit gives a chat the theme that was told of the same chat under another number.
func (a *applier) inherit(chat, from, by int64) {
	if chat != from {
		a.run(`UPDATE glassenger_chats SET theme = o.theme, theme_by = ?3 FROM (SELECT theme FROM glassenger_chats WHERE id = ?2 AND theme <> 0) o WHERE glassenger_chats.id = ?1 AND glassenger_chats.theme_by < ?3`, chat, from, by)
	}
}

// ---- Asking ----

// themeDesk is what goes on with themes while the app runs.
type themeDesk struct {
	asking sync.Mutex // one question at a time

	lock    sync.Mutex
	changes map[int64]*themeChange // of chats whose new theme is on its way
	rests   time.Time              // until when nobody asks what a chat wears
}

// themeChange remembers what a chat wore before, for the case that Messenger refuses.
type themeChange struct{ theme, by, waiting int64 }

// fetchThemes brings in what the app needs to show theme, or the list for choosing when theme is 0. It asks once a day at most for the
// list, and once for a theme that is not in it.
func (e *Engine) fetchThemes(ctx context.Context, client *messagix.Client, theme int64) error {
	e.themes.asking.Lock()
	defer e.themes.asking.Unlock()
	_, asked, known := e.store.theme(theme)
	if known || theme == classicTheme {
		return nil
	}
	now := time.Now().UnixMilli()
	if now-number(e.store.note("themes asked")) >= themesEvery {
		// Noted before the answer: after a refusal it is not asked again at once.
		before := e.store.note("themes asked")
		_ = e.store.setNote("themes asked", strconv.FormatInt(now, 10))
		list, err := askThemes(ctx, client)
		if err == nil {
			err = e.noteThemes(list, true)
		} else if exhttp.IsNetworkError(err) { // Facebook has not even heard the question
			_ = e.store.setNote("themes asked", before)
		}
		if err != nil {
			e.result("themes", "not told: "+plain(err))
			return err
		}
		e.result("themes", fmt.Sprintf("%d can be chosen", len(list)))
		_, asked, known = e.store.theme(theme)
	}
	if known || theme == 0 || now-asked < themeAgain {
		return nil
	}
	return e.fetchTheme(ctx, client, theme)
}

// fetchTheme asks for a single one. The caller holds the desk.
func (e *Engine) fetchTheme(ctx context.Context, client *messagix.Client, id int64) error {
	e.writing.Lock()
	_, err := e.store.db.Exec(`INSERT INTO glassenger_themes (id, asked) VALUES (?1, ?2) ON CONFLICT (id) DO UPDATE SET asked = ?2`, id, time.Now().UnixMilli())
	e.writing.Unlock()
	if err != nil {
		return err
	}
	t, err := askTheme(ctx, client, id)
	if err != nil {
		if exhttp.IsNetworkError(err) {
			_, _ = e.store.db.Exec(`UPDATE glassenger_themes SET asked = 0 WHERE id = ?`, id)
		}
		e.log.Err(err).Msg("Could not ask for a theme")
		return err
	}
	return e.noteThemes([]Theme{t}, false)
}

func (e *Engine) noteThemes(list []Theme, whole bool) error {
	e.writing.Lock()
	err := e.store.keepThemes(list, whole)
	e.writing.Unlock()
	if err == nil {
		e.listener.Changed("themes", "")
	}
	return err
}

// themesAtOnce learns the themes in advance when a chat wears one that is not known, so that it opens in its own colours.
func (e *Engine) themesAtOnce(ctx context.Context, client *messagix.Client) {
	select {
	case <-ctx.Done():
		return
	case <-time.After(6 * time.Second): // the chats come first
	}
	var unknown int
	_ = e.store.db.QueryRow(`SELECT count(DISTINCT theme) FROM glassenger_chats WHERE theme NOT IN (0, ?) AND activity > 0
		AND theme NOT IN (SELECT id FROM glassenger_themes WHERE data <> '')`, classicTheme).Scan(&unknown)
	e.tidyThemes()
	if unknown == 0 || e.isAway() {
		return
	}
	_ = e.fetchThemes(ctx, client, 0)
}

// themeCensus tells for the journal whether Facebook names the themes of chats at all, and how many of them can be shown.
func (e *Engine) themeCensus() string {
	var all, own, lent, special, known int
	_ = e.store.db.QueryRow(`SELECT count(*), count(*) FILTER (WHERE theme_by = 2), count(*) FILTER (WHERE theme_by = 1), count(*) FILTER (WHERE theme NOT IN (0, ?1)),
		count(*) FILTER (WHERE theme NOT IN (0, ?1) AND theme IN (SELECT id FROM glassenger_themes WHERE data <> '')) FROM glassenger_chats WHERE activity > 0`, classicTheme).Scan(&all, &own, &lent, &special, &known)
	return fmt.Sprintf("themes: told for %d of %d chats and by an older chat for %d, %d are not the usual one, %d of these known", own, all, lent, special, known)
}

// ---- What the app asks for ----

// Themes are all that are known, as JSON, in the order in which Messenger offers them.
func (e *Engine) Themes() (string, error) {
	list, err := e.store.themes()
	return toJSON(list), err
}

// LookForThemes brings the list of themes up to date, for somebody who is about to choose one.
func (e *Engine) LookForThemes() error {
	client, _ := e.clients()
	if client == nil {
		return errors.New("Not connected")
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	if e.fetchThemes(ctx, client, 0) != nil {
		return errors.New("Messenger did not tell its themes")
	}
	return nil
}

// LookAtTheme is called when a chat is opened. It finds out what the chat wears, if nobody has told yet, and how that looks.
func (e *Engine) LookAtTheme(chat string) {
	client, _ := e.clients()
	if client == nil && e.pretend == nil {
		return
	}
	id := number(chat)
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 40*time.Second)
	defer cancel()
	var theme, asked int64
	read := func() error {
		return e.store.db.QueryRow(`SELECT theme, theme_asked FROM glassenger_chats WHERE id = ?`, id).Scan(&theme, &asked)
	}
	if read() != nil {
		return
	}
	// Facebook often names a chat without describing it, above all an encrypted one. Its page asks for the description when somebody
	// opens the chat, and so does Glassenger, each time: the others may have chosen another theme, and that is not always pushed.
	now := time.Now().UnixMilli()
	if task := e.themeQuestion(id); task != nil && now-asked > themeLook && !e.choosing(id) && !e.themesRest() {
		before := theme
		_, _ = e.store.db.Exec(`UPDATE glassenger_chats SET theme_asked = ? WHERE id = ?`, now, id)
		if news, err := e.execute(ctx, task); err != nil {
			e.log.Err(err).Msg("Could not ask what theme a chat has")
			if !exhttp.IsNetworkError(err) && !errors.Is(err, errOffline) && !errors.Is(err, context.DeadlineExceeded) {
				e.restThemes()
			}
		} else if refusal := refused(news); refusal != "" { // asking on and on is what gets accounts locked
			e.log.Error().Msg("Messenger refused to tell what theme a chat has: " + refusal)
			e.restThemes()
		} else if read() == nil && theme == before && !e.choosing(id) { // or the answer may be older than what was chosen here meanwhile
			e.take(news)
		}
		if read() != nil {
			return
		}
	}
	if theme != 0 && client != nil {
		_ = e.fetchThemes(ctx, client, theme)
	}
}

func (e *Engine) themesRest() bool {
	e.themes.lock.Lock()
	defer e.themes.lock.Unlock()
	return time.Now().Before(e.themes.rests)
}

func (e *Engine) restThemes() {
	e.themes.lock.Lock()
	defer e.themes.lock.Unlock()
	e.themes.rests = time.Now().Add(themeRest)
}

// choosing tells whether a theme that was chosen here is still on its way.
func (e *Engine) choosing(chat int64) bool {
	e.themes.lock.Lock()
	defer e.themes.lock.Unlock()
	return e.themes.changes[chat] != nil
}

// themeQuestion asks for the description of a chat, with its theme. It is nil where there is nothing to ask.
func (e *Engine) themeQuestion(chat int64) *socket.CreateThreadTask {
	var kind table.ThreadType
	var key, old, by int64
	if e.store.db.QueryRow(`SELECT type, fb_key, open_id, theme_by FROM glassenger_chats WHERE id = ?`, chat).Scan(&kind, &key, &old, &by) != nil {
		return nil
	}
	switch {
	case inCommunity(kind):
		return nil // see communities.go for how these are asked for
	case !kind.IsWhatsApp():
		return &socket.CreateThreadTask{ThreadFBID: chat, SyncGroup: 1}
	case key != 0:
		return &socket.CreateThreadTask{ThreadFBID: key, SyncGroup: 95}
	case old != 0 && by == toldByNobody:
		return &socket.CreateThreadTask{ThreadFBID: old, SyncGroup: 1}
	}
	return nil
}

// ---- Choosing ----

// themeTask gives a chat another theme, for everybody in it.
type themeTask struct {
	ThreadKey int64 `json:"thread_key"`
	ThemeFBID int64 `json:"theme_fbid"`
	Source    any   `json:"source"`
	SyncGroup int64 `json:"sync_group"`
	Payload   any   `json:"payload"`
}

func (t *themeTask) GetLabel() string      { return "43" }
func (t *themeTask) Create() (any, string) { return t, "thread_theme" }

var _ socket.Task = (*themeTask)(nil)

// themeTaskFor addresses a chat as Messenger wants it. Encrypted ones go by the key in Facebook's own list, and have a sync group of
// their own, as those of communities have: a change that is sent to another one is turned down.
func (e *Engine) themeTaskFor(chat, theme int64) (*themeTask, error) {
	key, group, err := e.placeQuietly(chat)
	if err != nil {
		return nil, err
	}
	return &themeTask{ThreadKey: key, ThemeFBID: theme, SyncGroup: group}, nil
}

// SetTheme gives a chat another theme. Everybody in it sees that, in Messenger as well. It is shown at once, and gone again if
// Messenger refuses.
func (e *Engine) SetTheme(chat, theme string) error {
	id, wanted := number(chat), number(theme)
	if id == 0 || wanted == 0 {
		return errors.New("Unknown theme")
	}
	if client, _ := e.clients(); client == nil && e.pretend == nil {
		return errOffline
	}
	task, err := e.themeTaskFor(id, wanted)
	if err != nil {
		return err
	}
	settle, err := e.tryOn(id, wanted)
	if err != nil {
		return err
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	answer, err := e.execute(ctx, task)
	if err != nil {
		settle(false)
		e.log.Err(err).Msg("Could not set a theme")
		return errors.New("The theme was not changed")
	}
	if refusal := refused(answer); refusal != "" {
		settle(false)
		e.log.Error().Msg("Messenger refused a theme: " + refusal)
		return errors.New("Messenger refused the theme")
	}
	settle(true)
	e.take(answer)
	e.sayTheme(id, wanted, e.store.self.Load())
	return nil
}

// tryOn shows a theme before Messenger has agreed. settle tells how it went. Somebody may try several in a row, and only what is still
// worn goes back to the last one that counted.
func (e *Engine) tryOn(chat, theme int64) (settle func(agreed bool), err error) {
	put := func(theme, by int64, only string, more ...any) error {
		e.writing.Lock()
		defer e.writing.Unlock()
		_, err := e.store.db.Exec(`UPDATE glassenger_chats SET theme = ?1, theme_by = ?2 WHERE id = ?3`+only, append([]any{theme, by, chat}, more...)...)
		return err
	}
	e.themes.lock.Lock()
	defer e.themes.lock.Unlock()
	change := e.themes.changes[chat]
	if change == nil {
		change = &themeChange{}
		if err = e.store.db.QueryRow(`SELECT theme, theme_by FROM glassenger_chats WHERE id = ?`, chat).Scan(&change.theme, &change.by); err != nil {
			return nil, errors.New("Unknown chat")
		}
		if e.themes.changes == nil {
			e.themes.changes = make(map[int64]*themeChange)
		}
		e.themes.changes[chat] = change
	}
	if err = put(theme, toldByItself, ""); err != nil {
		return nil, err
	}
	change.waiting++
	e.listener.Changed("chats", "")
	return func(agreed bool) {
		e.themes.lock.Lock()
		defer e.themes.lock.Unlock()
		if agreed {
			change.theme, change.by = theme, toldByItself
			e.writing.Lock()
			_, _ = e.store.db.Exec(`UPDATE glassenger_chats SET theme_at = ? WHERE id = ?`, time.Now().UnixMilli(), chat)
			e.writing.Unlock()
		} else if err := put(change.theme, change.by, ` AND theme = ?4`, theme); err != nil {
			e.log.Err(err).Msg("Could not take back a theme")
		}
		if change.waiting--; change.waiting == 0 {
			delete(e.themes.changes, chat)
		}
		e.listener.Changed("chats", "")
	}, nil
}

// ---- Pictures ----

func (e *Engine) themeFolder() string { return filepath.Join(e.pictures, "themes") }

// themePicture fetches one. Tests put something else in its place.
var themePicture = fetchPlain

func gone(err error) bool { return err != nil && strings.Contains(err.Error(), "server said 4") }

// ThemePicture gives the file with what lies behind the messages of a theme. It is kept as long as a chat wears the theme, so that the
// chat looks the same without a network. The addresses of these pictures expire; then the theme is asked for once more.
func (e *Engine) ThemePicture(theme string, dark bool) (string, error) {
	id, name := number(theme), theme+"-light-"
	if dark {
		name = theme + "-dark-"
	}
	lock, _ := e.opening.LoadOrStore("theme "+name, &sync.Mutex{})
	lock.(*sync.Mutex).Lock()
	defer lock.(*sync.Mutex).Unlock()
	t, asked, known := e.store.theme(id)
	address := t.picture(dark)
	if !known || address == "" {
		return "", errors.New("this theme has no picture")
	}
	place := func(address string) string {
		path := address // the server and the signature change every few days, while the picture stays the same
		if to, err := url.Parse(address); err == nil {
			path = to.Path
		}
		hash := sha256.Sum256([]byte(path))
		return filepath.Join(e.themeFolder(), name+hex.EncodeToString(hash[:8]))
	}
	file := place(address)
	if info, err := os.Stat(file); err == nil && info.Size() > 0 {
		return file, nil
	}
	before, _ := filepath.Glob(filepath.Join(e.themeFolder(), name+"*"))
	before = slices.DeleteFunc(before, func(one string) bool { return strings.HasSuffix(one, ".new") })
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 60*time.Second)
	defer cancel()
	data, err := themePicture(ctx, address)
	if client, _ := e.clients(); gone(err) && client != nil && time.Now().UnixMilli()-asked > themeResign {
		e.themes.asking.Lock()
		again := e.fetchTheme(ctx, client, id)
		e.themes.asking.Unlock()
		if again == nil {
			if t, _, _ = e.store.theme(id); t.picture(dark) != "" {
				address = t.picture(dark)
				file = place(address)
				data, err = themePicture(ctx, address)
			}
		}
	}
	if err == nil && len(data) == 0 {
		err = errors.New("an empty picture")
	}
	if err == nil {
		err = os.MkdirAll(e.themeFolder(), 0o700)
	}
	if err == nil {
		if err = os.WriteFile(file+".new", data, 0o600); err == nil { // half a picture must never be taken for a whole one
			err = os.Rename(file+".new", file)
		}
	}
	if err != nil {
		e.log.Err(err).Msg("Could not fetch the picture of a theme")
		if len(before) > 0 {
			return before[0], nil
		}
		return "", errors.New(plain(err))
	}
	for _, old := range before {
		if old != file {
			_ = os.Remove(old)
		}
	}
	return file, nil
}

func (t *Theme) picture(dark bool) string {
	if dark && t.Dark != nil {
		return t.Dark.Picture
	}
	return t.Light.Picture
}

// tidyThemes deletes the pictures of themes that no chat wears any more.
func (e *Engine) tidyThemes() {
	files, _ := os.ReadDir(e.themeFolder())
	for _, file := range files {
		theme, _, _ := strings.Cut(file.Name(), "-")
		var worn int
		if e.store.db.QueryRow(`SELECT count(*) FROM glassenger_chats WHERE theme = ?`, number(theme)).Scan(&worn) == nil && worn == 0 {
			_ = os.Remove(filepath.Join(e.themeFolder(), file.Name()))
		}
	}
}
