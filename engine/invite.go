package engine

import (
	"context"
	"errors"
	"fmt"
	"net/url"
	"strconv"
	"strings"
	"time"

	"go.mau.fi/whatsmeow"
	waTypes "go.mau.fi/whatsmeow/types"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// How others get into a group. Of a group that is not encrypted, Facebook tells the link and whether an admin has to let people in, but Glassenger
// knows of no way to change either. An encrypted group is kept by the encrypted connection, which can tell who waits to be let in and answer
// them. It has no link that Messenger would take: what the library makes is a link of WhatsApp.

// Invite is the way into a group for those who have the link.
type Invite struct {
	Link      string `json:"link"`
	On        bool   `json:"on"`
	Asks      bool   `json:"asks"`      // an admin has to let them in
	MayChange bool   `json:"mayChange"` // whether the person may change any of it
	Problem   string `json:"problem"`
}

var (
	errNoGroup    = errors.New("Only a group can have a link")
	errSecretLink = errors.New("Glassenger can't get or change the link of an encrypted group. Do that in Messenger.")
	errOpenLink   = errors.New("Glassenger can't turn the link on or off, or make a new one. Do that in Messenger.")
	errOpenAsks   = errors.New("Glassenger can't change who has to be let in here. Do that in Messenger.")
	errOpenAskers = errors.New("Glassenger can't answer the requests of this group. Do that in Messenger.")
	errNoLink     = errors.New("This group has no link. An admin can make one in Messenger.")
	errNotALink   = errors.New("That is not a link to a group")
	errNoJoining  = errors.New("Glassenger can't join a group by its link. Open the link in Messenger, and the group appears here.")
)

// groupLine is what of the encrypted connection is asked about who gets into a group. Tests put something else in its place.
type groupLine interface {
	GetGroupInfo(ctx context.Context, group waTypes.JID) (*waTypes.GroupInfo, error)
	GetGroupRequestParticipants(ctx context.Context, group waTypes.JID) ([]waTypes.GroupParticipantRequest, error)
	UpdateGroupRequestParticipants(ctx context.Context, group waTypes.JID, people []waTypes.JID, change whatsmeow.ParticipantRequestChange) ([]waTypes.GroupParticipant, error)
	SetGroupJoinApprovalMode(ctx context.Context, group waTypes.JID, on bool) error
}

// ofSecretGroup asks the encrypted connection about a group, once.
func (e *Engine) ofSecretGroup(chat int64, do func(ctx context.Context, line groupLine, group waTypes.JID) error) error {
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	line, group := e.pretendGroups, address(chat, table.ENCRYPTED_OVER_WA_GROUP)
	if line == nil {
		secret, _, err := e.secretGroup(ctx, chat)
		if err != nil {
			return err
		}
		line = secret
	}
	if err := do(ctx, line, group); err != nil {
		e.log.Err(err).Msg("Messenger did not do what was asked about a group")
		return errors.New("Messenger refused")
	}
	return nil
}

// Invite tells as JSON how one gets into a group.
func (e *Engine) Invite(chat string) string {
	id := number(chat)
	switch kind, _ := e.store.chatType(id); {
	case kind == table.ENCRYPTED_OVER_WA_GROUP:
		var info *waTypes.GroupInfo
		if err := e.ofSecretGroup(id, func(ctx context.Context, line groupLine, group waTypes.JID) (err error) {
			info, err = line.GetGroupInfo(ctx, group)
			return err
		}); err != nil {
			return toJSON(Invite{Problem: err.Error()})
		}
		// An admin still has to be let at the people who wait.
		for _, p := range info.Participants {
			if number(p.JID.User) == e.store.self.Load() && (p.IsAdmin || p.IsSuperAdmin) {
				return toJSON(Invite{Asks: info.IsJoinApprovalRequired, MayChange: true})
			}
		}
		return toJSON(Invite{Problem: errSecretLink.Error()})
	case kind == table.UNKNOWN_THREAD_TYPE || kind.IsOneToOne():
		return toJSON(Invite{Problem: errNoGroup.Error()})
	}
	var found Invite
	_ = e.store.db.QueryRow(`SELECT invite, asks FROM glassenger_chats WHERE id = ?`, id).Scan(&found.Link, &found.Asks)
	if found.On = found.Link != ""; !found.On {
		found.Problem = errNoLink.Error()
	}
	return toJSON(found)
}

// SetInvite would let others in by the link or not. Neither connection has a way to do that for Messenger.
func (e *Engine) SetInvite(chat string, on, anew bool) error {
	if kind, _ := e.store.chatType(number(chat)); kind == table.ENCRYPTED_OVER_WA_GROUP {
		return errSecretLink
	}
	return errOpenLink
}

// SetAsks says whether an admin has to let in who wants to join.
func (e *Engine) SetAsks(chat string, on bool) error {
	id := number(chat)
	if kind, _ := e.store.chatType(id); kind != table.ENCRYPTED_OVER_WA_GROUP {
		return errOpenAsks
	}
	if err := e.ofSecretGroup(id, func(ctx context.Context, line groupLine, group waTypes.JID) error {
		return line.SetGroupJoinApprovalMode(ctx, group, on)
	}); err != nil {
		return err
	}
	return e.here(id, `UPDATE glassenger_chats SET asks = ? WHERE id = ?`, on, id)
}

// Askers tells as JSON who waits to be let into a group. Only encrypted groups tell.
func (e *Engine) Askers(chat string) (string, error) {
	id := number(chat)
	list := []Member{}
	if kind, _ := e.store.chatType(id); kind != table.ENCRYPTED_OVER_WA_GROUP {
		return toJSON(list), nil
	}
	var waiting []waTypes.GroupParticipantRequest
	if err := e.ofSecretGroup(id, func(ctx context.Context, line groupLine, group waTypes.JID) (err error) {
		waiting, err = line.GetGroupRequestParticipants(ctx, group)
		return err
	}); err != nil {
		return toJSON(list), err
	}
	client, _ := e.clients()
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 20*time.Second)
	defer cancel()
	for _, one := range waiting {
		person := number(one.JID.User)
		if person == 0 {
			continue
		}
		m := Member{ID: strconv.FormatInt(person, 10)}
		name := func() {
			_ = e.store.db.QueryRow(`SELECT name, picture FROM glassenger_people WHERE id = ?`, person).Scan(&m.Name, &m.Picture)
		}
		// Whoever wants to join is often a stranger. A few are asked for, and no more after the first that does not work.
		if name(); m.Name == "" && client != nil && len(list) < 10 {
			if !e.askFor(ctx, client, person) {
				client = nil
			}
			name()
		}
		list = append(list, m)
	}
	return toJSON(list), nil
}

// AnswerAsker lets somebody into a group who has asked, or not.
func (e *Engine) AnswerAsker(chat, person string, letIn bool) error {
	id, who := number(chat), number(person)
	if kind, _ := e.store.chatType(id); kind != table.ENCRYPTED_OVER_WA_GROUP {
		return errOpenAskers
	}
	change := whatsmeow.ParticipantChangeReject
	if letIn {
		change = whatsmeow.ParticipantChangeApprove
	}
	err := e.ofSecretGroup(id, func(ctx context.Context, line groupLine, group waTypes.JID) error {
		answer, err := line.UpdateGroupRequestParticipants(ctx, group, []waTypes.JID{waTypes.NewJID(strconv.FormatInt(who, 10), waTypes.MessengerServer)}, change)
		for _, one := range answer {
			if err == nil && one.Error != 0 {
				err = fmt.Errorf("refused with %d", one.Error)
			}
		}
		return err
	})
	if err != nil || !letIn {
		return err
	}
	return e.here(id, `INSERT INTO glassenger_members (chat, person) VALUES (?, ?) ON CONFLICT (chat, person) DO NOTHING`, id, who)
}

// linkCode is what a link into a group names it by, or nothing where the link is none.
func linkCode(link string) string {
	to, err := url.Parse(strings.TrimSpace(link))
	if err != nil || to.Scheme != "https" && to.Scheme != "http" {
		return ""
	}
	switch strings.TrimPrefix(strings.ToLower(to.Hostname()), "www.") {
	case "m.me", "messenger.com":
	default:
		return ""
	}
	code, ok := strings.CutPrefix(strings.TrimSuffix(to.Path, "/"), "/j/")
	if !ok || strings.Contains(code, "/") {
		return ""
	}
	return code
}

// Join goes into the group of a link, and tells its ID. Glassenger can only do so where the person is in it already.
func (e *Engine) Join(link string) (string, error) {
	code := linkCode(link)
	if code == "" {
		return "", errNotALink
	}
	rows, err := e.store.db.Query(`SELECT id, invite FROM glassenger_chats WHERE invite <> '' AND activity > 0 AND left_at = 0`)
	if err != nil {
		return "", err
	}
	defer rows.Close()
	for rows.Next() {
		var id int64
		var known string
		if err = rows.Scan(&id, &known); err != nil {
			return "", err
		} else if linkCode(known) == code {
			return strconv.FormatInt(id, 10), nil
		}
	}
	if err = rows.Err(); err != nil {
		return "", err
	}
	return "", errNoJoining
}
