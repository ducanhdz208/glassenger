package engine

import (
	"bytes"
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"strconv"
	"strings"
	"time"
	"unicode/utf16"

	"github.com/google/uuid"
	"go.mau.fi/util/exhttp"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/graphql"
)

// The row of people above the chats, with their notes. Facebook's own page asks the same way: one request for the people and
// the number of the "bucket" in which their notes and stories lie, and then a few buckets at a time. Loading a bucket does not
// mark anything as seen. How the requests look was learned from Pigeon (github.com/DavidScann/pigeon, AGPL), which read them
// from the page. The numbers of the documents change from time to time; then there are no notes until Glassenger is updated.

const (
	docTray       = "CometHomeContactsContainerQuery"
	docBuckets    = "StoriesViewerBucketPrefetcherMultiBucketsQuery"
	docOwnNote    = "MWInboxTrayNoteCreationDialogQuery"
	docNewNote    = "useMWInboxTrayCreateNoteMutation"
	docDeleteNote = "useMWInboxTrayDeleteNoteMutation"
	docAnswer     = "useStoriesSendReplyMutation"

	noteLasts    = 24 * 60 * 60 // seconds
	longestNote  = 60           // counted as the page does, in UTF-16
	bucketsAsked = 5            // more are refused
	mostBuckets  = 40
	trayEvery    = 15 * time.Minute
)

func init() {
	for name, id := range map[string]string{
		docTray: "28451034771148738", docBuckets: "30162604263427231", docOwnNote: "29962165820144122",
		docNewNote: "25742693715382390", docDeleteNote: "9532619970198958", docAnswer: "27836479672650087",
	} {
		graphql.GraphQLDocs[name] = graphql.GraphQLDoc{DocID: id, FriendlyName: name, NoRetry: strings.HasSuffix(name, "Mutation")}
	}
}

// Friend is somebody in the row. The person themself comes first.
type Friend struct {
	ID      string `json:"id"`
	Name    string `json:"name"`
	Picture string `json:"picture"`
	Seen    int64  `json:"seen"`
	Note    string `json:"note"`
	NoteAt  int64  `json:"noteAt"`
	Me      bool   `json:"me"`
	Answers bool   `json:"answers"` // whether the note can be answered
	// Of the person themself: who sees the note, if that is known, and who would see a new one.
	Audience string `json:"audience,omitempty"`
	Usual    string `json:"usual,omitempty"`
}

// ---- Asking ----

func ask(ctx context.Context, client *messagix.Client, name string, variables, result any) error {
	_, body, err := client.GetHTTP().MakeGraphQLRequest(ctx, name, variables)
	if err != nil {
		return err
	}
	return answerOf(body, result)
}

// answerOf takes the first part of an answer. What Facebook sends after that is what its page shows later.
func answerOf(body []byte, result any) error {
	var answer struct {
		Data   json.RawMessage `json:"data"`
		Errors []struct {
			Message string `json:"message"`
		} `json:"errors"`
		Error   int    `json:"error"`
		Summary string `json:"errorSummary"`
	}
	if err := json.NewDecoder(bytes.NewReader(bytes.TrimPrefix(bytes.TrimSpace(body), []byte("for (;;);")))).Decode(&answer); err != nil {
		return errors.New("unreadable answer")
	}
	switch {
	case answer.Error != 0:
		return fmt.Errorf("Facebook said %d %s", answer.Error, answer.Summary)
	case len(answer.Data) == 0 || string(answer.Data) == "null":
		if len(answer.Errors) > 0 {
			return fmt.Errorf("Facebook said: %s", answer.Errors[0].Message)
		}
		return errors.New("an empty answer")
	}
	return json.Unmarshal(answer.Data, result)
}

type richStatus struct {
	ID          string `json:"id"`
	Description string `json:"description"`
	Expires     int64  `json:"expiration_time"`
	Music       *struct {
		Songs []struct {
			Title struct {
				Text string `json:"text"`
			} `json:"title"`
		} `json:"license_music"`
	} `json:"music_metadata"`
}

// words of a note. One that is only a song has the song as its description already.
func (r *richStatus) words() string {
	words := strings.TrimSpace(r.Description)
	if r.Music != nil && len(r.Music.Songs) > 0 && r.Music.Songs[0].Title.Text != "" && !strings.Contains(words, r.Music.Songs[0].Title.Text) {
		words = strings.TrimSpace("🎵 " + r.Music.Songs[0].Title.Text + "\n" + words)
	}
	return words
}

type trayPerson struct {
	id, bucket    int64
	name, picture string
	up            bool // there is a note or a story
}

func readTray(ctx context.Context, client *messagix.Client) ([]trayPerson, error) {
	var answer trayAnswer
	if err := ask(ctx, client, docTray, map[string]any{"numContactsToFetch": 200, "scale": 2}, &answer); err != nil {
		return nil, err
	}
	return answer.people()
}

type trayAnswer struct {
	Viewer struct {
		Actor struct {
			Renderer struct {
				Viewer struct {
					People []struct {
						Contact *struct {
							ID      string `json:"id"`
							Name    string `json:"name"`
							Picture struct {
								URI string `json:"uri"`
							} `json:"profile_picture"`
							Bucket struct {
								Nodes []struct {
									ID    string          `json:"id"`
									First json.RawMessage `json:"first_story_to_show"`
								} `json:"nodes"`
							} `json:"story_bucket"`
						} `json:"contact"`
					} `json:"messenger_inbox_tray_contacts"`
				} `json:"viewer"`
			} `json:"contacts_home_renderer"`
		} `json:"actor"`
	} `json:"viewer"`
}

func (a *trayAnswer) people() (list []trayPerson, err error) {
	people := a.Viewer.Actor.Renderer.Viewer.People
	if people == nil {
		return nil, errors.New("no people in the answer")
	}
	for _, one := range people {
		if one.Contact == nil || number(one.Contact.ID) == 0 {
			continue
		}
		p := trayPerson{id: number(one.Contact.ID), name: one.Contact.Name, picture: one.Contact.Picture.URI}
		if nodes := one.Contact.Bucket.Nodes; len(nodes) > 0 {
			p.bucket = number(nodes[0].ID)
			p.up = p.bucket != 0 && len(nodes[0].First) > 0 && string(nodes[0].First) != "null"
		}
		list = append(list, p)
	}
	return list, nil
}

type bucketsAnswer struct {
	Nodes []*struct {
		ID    string `json:"id"`
		Cards struct {
			Edges []struct {
				Node *struct {
					ID   string `json:"id"`
					Card struct {
						Answers bool        `json:"can_viewer_text_reply"`
						Ends    json.Number `json:"reply_thread_expiration_time"`
					} `json:"story_card_info"`
					Created  int64 `json:"creation_time"`
					Overlays []struct {
						Status *richStatus `json:"msgr_user_rich_status"`
					} `json:"story_overlays"`
				} `json:"node"`
			} `json:"edges"`
		} `json:"unified_stories_with_notes"`
	} `json:"nodes"`
}

type note struct {
	text     string
	at, ends int64  // thousandths
	story    string // empty when its owner takes no answers
}

// notes by bucket, the latest of each.
func (a *bucketsAnswer) notes() map[int64]note {
	found := make(map[int64]note)
	for _, bucket := range a.Nodes {
		if bucket == nil {
			continue
		}
		for _, edge := range bucket.Cards.Edges {
			if edge.Node == nil {
				continue
			}
			for _, overlay := range edge.Node.Overlays {
				if overlay.Status == nil {
					continue
				}
				n := note{text: overlay.Status.words(), at: edge.Node.Created * 1000, ends: number(edge.Node.Card.Ends.String()) * 1000}
				if n.ends == 0 {
					n.ends = n.at + noteLasts*1000
				}
				if edge.Node.Card.Answers {
					n.story = edge.Node.ID
				}
				if n.text != "" && n.at >= found[number(bucket.ID)].at {
					found[number(bucket.ID)] = n
				}
			}
		}
	}
	return found
}

func bucketsRequest(ids []string) map[string]any {
	request := map[string]any{
		"blur": 10, "bucketIDs": ids, "feedbackSource": 65, "feedLocation": "COMET_MEDIA_VIEWER", "focusCommentID": nil, "isFbNotesIncluded": true,
		"isStoriesArchive": false, "scale": 1, "shouldDeferLoad": false, "shouldEnableArmadilloStoryReply": true, "shouldEnableLiveInStories": true,
	}
	// The page's own switches, with the values that it gives them.
	for name, value := range map[string]any{
		"StoriesShareAsPostEnabled": true, "StoriesCometLWRShouldSkipViewerReactionData": false, "StoriesShouldIncludeFbNotes": true,
		"StoriesProfessionalCard3DEnabled": true, "StoriesThreeDotsMenuEntryPoint_enable_entrypoint_qe": true, "CometStatusEnabled": false,
		"StoriesShouldEnablePhotosensitiveContentWarning": true, "ShouldEnableBakedInTextStories": false, "StoriesUAFStoryPrivacyRuleConsumption": false,
		"StoriesEnableLinkStickers": true, "StoriesMultiOptionPollSticker_enable_multi_option_poll_qe": true,
		"StoriesCountdownSticker_enable_countdown_interactivity_qe": true, "StoriesSliderPollSticker_enable_slider_poll_qe": true,
		"StoriesThreeDotsMenuRelay3D_enable_relay3d_qe": true, "CometAudioLanguageUtils_comet_translations_revamp_preferred_languages_gk": true,
		"StoriesViewerSheetIncludeInstagramViewers": true, "CometUFICommentAutoTranslationType": "AUTO_TRANSLATE", "IsWorkUser": false,
		"CometUFICommentAvatarStickerAnimatedImage": false, "CometUFICommentActionLinksRewriteEnabled": true, "CometUFICommentActionLinkStableIDs": false,
		"ShowWorkplaceAgentAttribution": false,
	} {
		request["__relay_internal__pv__"+name+"relayprovider"] = value
	}
	return request
}

type ownNote struct {
	Viewer struct {
		Actor *struct {
			ID     string      `json:"id"`
			Status *richStatus `json:"msgr_user_rich_status"`
		} `json:"actor"`
	} `json:"viewer"`
	Audience string `json:"xfb_fetch_default_note_audience_setting"`
}

func readOwnNote(ctx context.Context, client *messagix.Client) (own ownNote, err error) {
	err = ask(ctx, client, docOwnNote, map[string]any{"scale": 2, "__relay_internal__pv__CometStatusEnabledrelayprovider": false}, &own)
	if err == nil && (own.Viewer.Actor == nil || own.Viewer.Actor.ID == "") {
		err = errors.New("nobody in the answer")
	}
	return
}

// ---- Keeping ----

// fetchPeople brings the row up to date, while somebody looks at the app and not too often.
func (e *Engine) fetchPeople(ctx context.Context, client *messagix.Client, every time.Duration) {
	if !e.asking.TryLock() {
		return
	}
	defer e.asking.Unlock()
	if last := number(e.store.note("people asked")); time.Now().UnixMilli()-last < every.Milliseconds() {
		return
	}
	// Noted before the answer: after a refusal it is not asked again at once.
	_ = e.store.setNote("people asked", strconv.FormatInt(time.Now().UnixMilli(), 10))
	// Somebody who leaves the app, or a network that does, has refused nothing. It is their turn again in a minute.
	soon := func() {
		_ = e.store.setNote("people asked", strconv.FormatInt(time.Now().UnixMilli()-every.Milliseconds()+60_000, 10))
	}
	people, err := readTray(ctx, client)
	if err != nil {
		if ctx.Err() != nil || exhttp.IsNetworkError(err) {
			soon()
		}
		e.result("row of people", "not told: "+plain(err))
		return
	}
	notes := make(map[int64]note)
	var up []string
	for _, p := range people {
		if p.up && len(up) < mostBuckets {
			up = append(up, strconv.FormatInt(p.bucket, 10))
		}
	}
	whole := true
	for from := 0; from < len(up); from += bucketsAsked {
		var answer bucketsAnswer
		if err = ask(ctx, client, docBuckets, bucketsRequest(up[from:min(from+bucketsAsked, len(up))]), &answer); err != nil {
			e.log.Err(err).Msg("Could not ask for notes")
			if whole = false; ctx.Err() != nil || exhttp.IsNetworkError(err) {
				soon()
			}
			break
		}
		for bucket, n := range answer.notes() {
			notes[bucket] = n
		}
		select {
		case <-ctx.Done():
			soon()
			return
		case <-time.After(300 * time.Millisecond):
		}
	}
	if err = e.keepPeople(people, notes, whole); err != nil {
		e.log.Err(err).Msg("Could not store the people above the chats")
		return
	}
	e.result("row of people", fmt.Sprintf("%d people, %d with something up, %d notes, all read: %v", len(people), len(up), len(notes), whole))
	if own, err := readOwnNote(ctx, client); err != nil {
		e.log.Err(err).Msg("Could not ask for the own note")
	} else {
		_ = e.store.setNote("note audience", own.Audience)
		e.keepOwnNote(own.Viewer.Actor.Status, "")
	}
}

// keepPeople replaces the row. If not all notes were read, those that were known stay.
func (e *Engine) keepPeople(people []trayPerson, notes map[int64]note, whole bool) error {
	e.writing.Lock()
	err := e.store.write(func(tx *sql.Tx) error {
		if _, err := tx.Exec(`UPDATE glassenger_tray SET rank = -1 WHERE person <> ?`, e.store.self.Load()); err != nil {
			return err
		}
		a := applier{tx: tx, self: e.store.self.Load()}
		for rank, p := range people {
			if p.id == e.store.self.Load() {
				continue
			}
			a.person(p.id, p.name, "", p.picture)
			n, found := notes[p.bucket]
			if found || whole {
				a.run(`INSERT INTO glassenger_tray (person, rank, note, at, story, ends) VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT (person) DO UPDATE SET
					rank = excluded.rank, note = excluded.note, at = excluded.at, story = excluded.story, ends = excluded.ends`, p.id, rank, n.text, n.at, n.story, n.ends)
			} else {
				a.run(`INSERT INTO glassenger_tray (person, rank, note, at) VALUES (?, ?, '', 0) ON CONFLICT (person) DO UPDATE SET rank = excluded.rank`, p.id, rank)
			}
		}
		a.run(`DELETE FROM glassenger_tray WHERE rank = -1 AND person <> ?`, e.store.self.Load())
		return a.err
	})
	e.writing.Unlock()
	e.listener.Changed("people", "")
	return err
}

// keepOwnNote stores what stands at Facebook. audience is empty when the note was put up elsewhere.
func (e *Engine) keepOwnNote(status *richStatus, audience string) {
	var text string
	var at int64
	if status != nil {
		text, at = status.words(), time.Now().UnixMilli()
		if status.Expires > 0 {
			at = (status.Expires - noteLasts) * 1000
		}
	}
	e.writing.Lock()
	_, err := e.store.db.Exec(`INSERT INTO glassenger_tray (person, rank, note, at, audience) VALUES (?, 0, ?, ?, ?) ON CONFLICT (person) DO UPDATE SET
		audience = CASE WHEN excluded.audience = '' AND note = excluded.note THEN audience ELSE excluded.audience END, note = excluded.note, at = excluded.at`,
		e.store.self.Load(), text, at, audience)
	e.writing.Unlock()
	if err != nil {
		e.log.Err(err).Msg("Could not store the own note")
	}
	e.listener.Changed("people", "")
}

// People are the row as JSON. Notes older than a day are left out, however long ago Facebook was asked.
func (e *Engine) People() (string, error) {
	e.wearOff(time.Now())
	usual := e.store.note("note audience")
	rows, err := e.store.db.Query(`
		SELECT p.id, p.name, p.picture, p.seen, coalesce(t.note, ''), coalesce(t.at, 0), coalesce(t.story, '') <> '', coalesce(t.audience, '') FROM glassenger_people p LEFT JOIN glassenger_tray t ON t.person = p.id
		WHERE t.person IS NOT NULL OR p.id = ?1 ORDER BY p.id <> ?1, t.rank`, e.store.self.Load())
	if err != nil {
		return "", err
	}
	defer rows.Close()
	now := time.Now().UnixMilli()
	e.lock.Lock()
	defer e.lock.Unlock()
	list := []Friend{}
	for rows.Next() {
		var id int64
		var f Friend
		if err = rows.Scan(&id, &f.Name, &f.Picture, &f.Seen, &f.Note, &f.NoteAt, &f.Answers, &f.Audience); err != nil {
			return "", err
		}
		f.ID, f.Me = strconv.FormatInt(id, 10), id == e.store.self.Load()
		if now-f.NoteAt > noteLasts*1000 {
			f.Note, f.NoteAt, f.Audience, f.Answers = "", 0, "", false
		}
		if f.Me {
			f.Usual = usual
		}
		if e.hidden {
			f.Seen = 0
		} else if e.present[id] {
			f.Seen = e.presentAt.UnixMilli() + here
		}
		list = append(list, f)
	}
	return toJSON(list), rows.Err()
}

// SetNote puts up a note for a day, in place of an earlier one. An empty one takes it down. It is sent once and never again.
// audience is empty for the people that were chosen in Messenger.
func (e *Engine) SetNote(text, audience string) error {
	text = strings.TrimSpace(text)
	if len(utf16.Encode([]rune(text))) > longestNote {
		return fmt.Errorf("A note can have %d characters", longestNote)
	}
	client, _ := e.clients()
	if client == nil {
		return errors.New("Not connected")
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	own, err := readOwnNote(ctx, client)
	if err != nil {
		e.log.Err(err).Msg("Could not ask for the own note")
		return errors.New("Facebook did not answer. Nothing was changed")
	}
	if text == "" {
		if own.Viewer.Actor.Status != nil {
			var gone struct {
				Done json.RawMessage `json:"xfb_rich_status_delete"`
			}
			if err = ask(ctx, client, docDeleteNote, e.noteInput(map[string]any{"rich_status_id": own.Viewer.Actor.Status.ID}), &gone); err == nil && (len(gone.Done) == 0 || string(gone.Done) == "null") {
				err = errors.New("not confirmed")
			}
			if err != nil {
				e.log.Err(err).Msg("The note was not deleted")
				return errors.New("The note could not be deleted")
			}
		}
		e.keepOwnNote(nil, "")
		return nil
	}
	var made struct {
		Create *struct {
			Status *richStatus `json:"status"`
		} `json:"xfb_rich_status_create"`
	}
	input := newNote(text, firstOf(audience, own.Audience))
	err = ask(ctx, client, docNewNote, e.noteInput(input), &made)
	if err == nil && (made.Create == nil || made.Create.Status == nil) {
		err = errors.New("not confirmed")
	}
	if err != nil {
		e.log.Err(err).Msg("The note was not shared")
		return errors.New("The note could not be shared")
	}
	e.keepOwnNote(&richStatus{Description: text}, input["privacy"].(string))
	return nil
}

// newNote goes to whom the person has chosen in Messenger, and to friends if that is not known. Never to more people than that.
func newNote(text, audience string) map[string]any {
	switch audience {
	case "PUBLIC", "CONTACTS", "CUSTOM":
	default:
		audience = "FRIENDS"
	}
	var list any
	if audience == "FRIENDS" || audience == "CONTACTS" {
		list = "BLOCKLIST"
	}
	return map[string]any{
		"audience_list_type": list, "description": text, "duration": noteLasts, "note_type": "TEXT_NOTE", "privacy": audience, "session_id": uuid.NewString(),
	}
}

func (e *Engine) noteInput(input map[string]any) map[string]any {
	input["client_mutation_id"], input["actor_id"] = "1", strconv.FormatInt(e.store.self.Load(), 10)
	return map[string]any{"input": input}
}
