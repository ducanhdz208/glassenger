package engine

import (
	"database/sql"
	"encoding/json"
	"errors"
	"slices"
	"strconv"
	"strings"

	"go.mau.fi/whatsmeow/proto/waConsumerApplication"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// Polls. In a normal group Messenger keeps the votes, tells them to everybody, and takes new ones. In an encrypted chat a vote is sealed
// for the apps of Messenger: Glassenger shows there what is asked and what can be chosen, and no more.

// Option is one answer of a poll.
type Option struct {
	ID    string   `json:"id"`
	Text  string   `json:"text"`
	Count int      `json:"count"`
	Mine  bool     `json:"mine,omitempty"`
	Who   []string `json:"who,omitempty"` // the names of the others who chose it
	Faces []string `json:"faces,omitempty"`
}

// Ballot is what a message with a poll shows below its question.
type Ballot struct {
	Options []Option `json:"options"`
	Sealed  bool     `json:"sealed,omitempty"` // nobody can vote from here
}

// sealed marks the polls of encrypted chats, which have no number at Facebook.
const sealed = "x"

// What Messenger takes, as mautrix-meta found out.
const (
	longestOption = 140 // counted in UTF-16
	mostOptions   = 50
)

func addOption(tx *sql.Tx, poll string, id int64, text string, rank int64) error {
	_, err := tx.Exec(`INSERT INTO glassenger_options VALUES (?, ?, ?, ?) ON CONFLICT (poll, id) DO UPDATE SET
		text = CASE WHEN excluded.text = '' THEN text ELSE excluded.text END, rank = CASE WHEN excluded.rank > 0 THEN excluded.rank ELSE rank END`, poll, id, text, rank)
	return err
}

func (a *applier) option(poll, id int64, text string, rank int64) {
	if a.err == nil && poll != 0 && id != 0 {
		a.err = addOption(a.tx, strconv.FormatInt(poll, 10), id, text, rank)
	}
}

// asked tells whether a message puts a poll to the others. What happens to it afterwards is told by messages of their own.
func asked(m *table.WrappedMessage) bool {
	return m.PollID != 0 && m.PollEventType == table.PollEventCreate && m.PollQuestion != "" && !m.IsUnsent
}

// polls stores options and votes. A placeholder comes with everything there is to know about a poll, the others only with what is new.
func (a *applier) polls(news *table.LSTable) {
	about, whole := make(map[int64]bool), make(map[int64]bool)
	for _, p := range news.LSHandlePlaceholderPollData {
		about[p.PollID] = true
	}
	for _, o := range news.LSAddPollOption {
		a.option(o.PollID, o.OptionID, o.OptionText, o.SortKeyCreationTimestamp)
		whole[o.PollID] = about[o.PollID]
		about[o.PollID] = true
	}
	for _, o := range news.LSAddPollOptionV2 {
		a.option(o.PollID, o.OptionID, o.OptionText, o.SortKeyCreationTimestamp)
		about[o.PollID] = true
	}
	for poll, all := range whole {
		if all {
			a.run(`DELETE FROM glassenger_votes WHERE poll = ?`, strconv.FormatInt(poll, 10))
		}
	}
	for _, v := range slices.Concat(news.LSAddPollVote, news.LSAddPollVoteV2) {
		a.run(`INSERT OR IGNORE INTO glassenger_votes VALUES (?, ?, ?, ?)`, strconv.FormatInt(v.PollID, 10), v.OptionID, v.ContactID, v.TimestampMS)
		about[v.PollID] = true
	}
	for _, v := range news.LSRemovePollVoteV2 {
		a.run(`DELETE FROM glassenger_votes WHERE poll = ? AND option = ? AND person = ?`, strconv.FormatInt(v.PollID, 10), v.OptionID, v.ContactID)
		about[v.PollID] = true
	}
	for poll := range about { // most of this does not say in which chat it is
		var chat int64
		if a.err == nil && a.tx.QueryRow(`SELECT chat FROM glassenger_messages WHERE poll = ? LIMIT 1`, strconv.FormatInt(poll, 10)).Scan(&chat) == nil {
			a.changed[chat] = true
		}
	}
}

// choicesOf are the answers of a poll in an encrypted chat.
func choicesOf(content *waConsumerApplication.ConsumerApplication_Content) (list []string) {
	for _, option := range content.GetPollCreationMessage().GetOptions() {
		if name := strings.TrimSpace(option.GetOptionName()); name != "" && len(list) < mostOptions {
			list = append(list, name)
		}
	}
	return
}

func putChoices(tx *sql.Tx, poll string, choices []string) error {
	for i, text := range choices {
		if err := addOption(tx, poll, int64(i+1), text, int64(i+1)); err != nil {
			return err
		}
	}
	return nil
}

// addBallots completes the messages that ask something.
func (s *archive) addBallots(chat int64, list []Message) error {
	for i := range list {
		if list[i].Poll == "" || list[i].Kind != kindPoll {
			continue
		}
		ballot, err := s.ballot(chat, list[i].Poll)
		if err != nil {
			return err
		}
		list[i].Ballot = ballot
	}
	return nil
}

func (s *archive) ballot(chat int64, poll string) (*Ballot, error) {
	ballot := &Ballot{Options: []Option{}, Sealed: strings.HasPrefix(poll, sealed)}
	rows, err := s.db.Query(`
		SELECT o.id, o.text, coalesce(v.person, 0), coalesce(nullif(n.nick, ''), nullif(p.first, ''), p.name, ''), coalesce(p.picture, '')
		FROM glassenger_options o LEFT JOIN glassenger_votes v ON v.poll = o.poll AND v.option = o.id
			LEFT JOIN glassenger_people p ON p.id = v.person LEFT JOIN glassenger_members n ON n.chat = ?1 AND n.person = v.person
		WHERE o.poll = ?2 ORDER BY o.rank, o.id, v.at, v.person`, chat, poll)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	for rows.Next() {
		var id, person int64
		var text, name, face string
		if err = rows.Scan(&id, &text, &person, &name, &face); err != nil {
			return nil, err
		}
		number := strconv.FormatInt(id, 10)
		if last := len(ballot.Options) - 1; last < 0 || ballot.Options[last].ID != number {
			ballot.Options = append(ballot.Options, Option{ID: number, Text: text})
		}
		option := &ballot.Options[len(ballot.Options)-1]
		switch {
		case person == 0:
			continue
		case person == s.self.Load():
			option.Mine = true
		default:
			option.Who = append(option.Who, firstOf(name, "Somebody"))
			option.Faces = append(option.Faces, face)
		}
		option.Count++
	}
	return ballot, rows.Err()
}

// voteTask is the library's UpdatePollTask, which can't carry the words of a new option.
type voteTask struct {
	ThreadKey int64    `json:"thread_key"`
	PollID    int64    `json:"poll_id"`
	Added     []string `json:"added_options"`
	Selected  []int64  `json:"selected_options"`
	SyncGroup int64    `json:"sync_group"`
}

func (t *voteTask) GetLabel() string      { return "164" }
func (t *voteTask) Create() (any, string) { return t, "poll_update" }

type newPollTask struct {
	Question  string   `json:"question_text"`
	ThreadKey int64    `json:"thread_key"`
	Options   []string `json:"options"`
	SyncGroup int64    `json:"sync_group"`
}

func (t *newPollTask) GetLabel() string      { return "163" }
func (t *newPollTask) Create() (any, string) { return t, "poll_creation" }

var errSealed = errors.New("Votes in an encrypted chat only work in Messenger itself")

func (s *archive) ownVotes(poll string) (list []int64) {
	list = []int64{}
	rows, err := s.db.Query(`SELECT option FROM glassenger_votes WHERE poll = ? AND person = ? ORDER BY option`, poll, s.self.Load())
	if err != nil {
		return
	}
	defer rows.Close()
	for rows.Next() {
		var option int64
		if rows.Scan(&option) == nil {
			list = append(list, option)
		}
	}
	return
}

// Vote chooses these options of a poll, given as numbers with commas between them, and no others. It is seen at once, and gone again if
// Messenger refuses.
func (e *Engine) Vote(chat, poll, options string) error {
	chosen := []int64{}
	for _, one := range strings.Split(options, ",") {
		if id := number(one); id != 0 {
			chosen = append(chosen, id)
		}
	}
	slices.Sort(chosen)
	return e.vote(chat, poll, slices.Compact(chosen), nil)
}

// AddOption puts one more answer to a poll.
func (e *Engine) AddOption(chat, poll, text string) error {
	text = strings.TrimSpace(text)
	if text == "" || utf16Len(text) > longestOption {
		return errors.New("An answer has 1 to 140 characters")
	}
	return e.vote(chat, poll, e.store.ownVotes(poll), []string{text})
}

func (e *Engine) vote(chat, poll string, chosen []int64, added []string) error {
	id, before := number(chat), e.store.ownVotes(poll)
	if strings.HasPrefix(poll, sealed) || number(poll) == 0 {
		return errSealed
	}
	key, group, err := e.place(id)
	if err != nil {
		return err
	}
	show := func(options []int64) error {
		e.writing.Lock()
		defer e.writing.Unlock()
		defer e.listener.Changed("messages", chat)
		return e.store.write(func(tx *sql.Tx) error {
			if _, err := tx.Exec(`DELETE FROM glassenger_votes WHERE poll = ? AND person = ?`, poll, e.store.self.Load()); err != nil {
				return err
			}
			for _, option := range options {
				if _, err := tx.Exec(`INSERT INTO glassenger_votes SELECT poll, id, ?, 0 FROM glassenger_options WHERE poll = ? AND id = ?`, e.store.self.Load(), poll, option); err != nil {
					return err
				}
			}
			return nil
		})
	}
	if err = show(chosen); err != nil {
		return err
	}
	if added == nil {
		added = []string{}
	}
	if _, err = e.once("a vote", &voteTask{ThreadKey: key, PollID: number(poll), Added: added, Selected: chosen, SyncGroup: group}); err != nil {
		_ = show(before)
	}
	return err
}

// NewPoll asks a normal group something. options is a JSON list of words. The poll comes back like any other message.
func (e *Engine) NewPoll(chat, question, options string) error {
	id := number(chat)
	kind, _ := e.store.chatType(id)
	if kind.IsWhatsApp() || kind.IsOneToOne() {
		return errors.New("Polls only work in groups that are not encrypted")
	}
	var answers []string
	if json.Unmarshal([]byte(options), &answers) != nil {
		return errors.New("A poll needs at least two answers")
	}
	question = strings.TrimSpace(question)
	var clean []string
	for _, answer := range answers {
		if answer = strings.TrimSpace(answer); answer == "" {
			continue
		} else if utf16Len(answer) > longestOption {
			return errors.New("An answer has at most 140 characters")
		} else if slices.Contains(clean, answer) {
			return errors.New("Two answers are the same")
		}
		clean = append(clean, answer)
	}
	switch {
	case question == "":
		return errors.New("A poll needs a question")
	case utf16Len(question) > longestOption:
		return errors.New("The question has at most 140 characters")
	case len(clean) < 2:
		return errors.New("A poll needs at least two answers")
	case len(clean) > mostOptions:
		return errors.New("These are too many answers")
	}
	key, group, err := e.place(id)
	if err == nil {
		_, err = e.once("a new poll", &newPollTask{Question: question, ThreadKey: key, Options: clean, SyncGroup: group})
	}
	return err
}
