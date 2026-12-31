package engine

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"os"
	"strconv"
	"strings"
	"time"

	"go.mau.fi/whatsmeow"
	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"

	"go.mau.fi/mautrix-meta/pkg/messagix/httpclient"
	"go.mau.fi/mautrix-meta/pkg/messagix/methods"
	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// Groups, and people one has no chat with yet. In a normal group Facebook's own tasks change things. An encrypted one is kept by the
// encrypted connection, which knows its people and its name but no picture for Messenger.

// Found is somebody, or a group, that a search for a name has found.
type Found struct {
	ID      string `json:"id"`
	Name    string `json:"name"`
	Picture string `json:"picture"`
	About   string `json:"about"` // what Messenger says about them, such as where they live
	Group   bool   `json:"group,omitempty"`
}

// FindPeople looks for people on Messenger by name, as JSON, also those one has never written with. Groups that Messenger names in the same
// answer come along.
func (e *Engine) FindPeople(words string) (string, error) {
	answer, err := e.once("a search for people", &socket.SearchUserTask{
		Query:          strings.TrimSpace(words),
		SupportedTypes: []table.SearchType{table.SearchTypeContact, table.SearchTypeGroup, table.SearchTypePage, table.SearchTypeNonContact},
		SurfaceType:    5,
	})
	if err != nil {
		return "", err
	}
	list := []Found{}
	known := map[int64]bool{0: true, e.store.self.Load(): true}
	e.writing.Lock()
	defer e.writing.Unlock()
	err = e.store.write(func(tx *sql.Tx) error {
		a := applier{tx: tx, self: e.store.self.Load(), changed: map[int64]bool{}}
		for _, r := range answer.LSInsertSearchResult {
			if r.ThreadType == table.GROUP_THREAD || r.ThreadType == table.ENCRYPTED_OVER_WA_GROUP {
				if g, ok := a.foundGroup(r); ok && !known[number(g.ID)] {
					known[number(g.ID)] = true
					list = append(list, g)
				}
				continue
			}
			id := r.GetFBID()
			if known[id] || !r.ThreadType.IsOneToOne() || !r.CanViewerMessage && (r.OtherUserId == 0 || r.BlockedByViewerStatus != 0) {
				continue
			}
			known[id] = true
			a.person(id, r.DisplayName, "", r.ProfilePicUrl, r.SecondaryProfilePicUrl)
			picture, _ := sorted(r.ProfilePicUrl, r.SecondaryProfilePicUrl)
			list = append(list, Found{ID: strconv.FormatInt(id, 10), Name: r.DisplayName, Picture: picture, About: r.ContextLine})
		}
		return a.err
	})
	return toJSON(list), err
}

// foundGroup is a group of an answer, if it is one that can be opened: one that is here already, or one that is not encrypted and that the
// person may write to. What kind it is gets written down, or Meet would take it for a person. It does not stand in the list by that.
func (a *applier) foundGroup(r *table.LSInsertSearchResult) (Found, bool) {
	key := number(r.ResultId)
	if key == 0 || a.err != nil {
		return Found{}, false
	}
	id := key
	if err := a.tx.QueryRow(`SELECT chat FROM glassenger_keys WHERE fb_key = ?`, key).Scan(&id); err != nil && err != sql.ErrNoRows {
		a.err = err
	}
	var there bool
	if a.err == nil {
		a.err = a.tx.QueryRow(`SELECT EXISTS (SELECT 1 FROM glassenger_chats WHERE id = ? AND type IN (2, 16))`, id).Scan(&there)
	}
	picture, detour := sorted(r.ProfilePicUrl, r.SecondaryProfilePicUrl)
	if !there {
		if r.ThreadType != table.GROUP_THREAD || !r.CanViewerMessage {
			return Found{}, false
		}
		a.run(`INSERT INTO glassenger_chats (id, type, name, picture, detour, folder) VALUES (?, ?, ?, ?, ?, 'inbox') ON CONFLICT (id) DO NOTHING`,
			id, int64(table.GROUP_THREAD), r.DisplayName, picture, detour)
	}
	return Found{ID: strconv.FormatInt(id, 10), Name: r.DisplayName, Picture: picture, About: r.ContextLine, Group: true}, a.err == nil
}

// Meet makes sure that there is a chat with somebody, so that it is known whether what is said there has to be encrypted. New chats
// between two people are, unless Facebook says otherwise.
func (e *Engine) Meet(person string) error {
	id := number(person)
	if kind, _ := e.store.chatType(id); kind != table.UNKNOWN_THREAD_TYPE {
		var silent bool // a group that a search has found, of which nothing else is known yet
		_ = e.store.db.QueryRow(`SELECT activity = 0 FROM glassenger_chats WHERE id = ?`, id).Scan(&silent)
		if kind == table.GROUP_THREAD && silent {
			_, err := e.once("a group that was found", &socket.CreateThreadTask{ThreadFBID: id, SyncGroup: 1})
			return err
		}
		return nil
	}
	if _, err := e.once("a new chat", &socket.CreateThreadTask{ThreadFBID: id, SyncGroup: 1}); err != nil {
		return err
	}
	if kind, _ := e.store.chatType(id); kind != table.UNKNOWN_THREAD_TYPE {
		return nil
	}
	if _, err := e.openSecret(id); err != nil {
		return err
	}
	e.writing.Lock()
	defer e.writing.Unlock()
	return e.store.write(func(tx *sql.Tx) error { return ensureChat(tx, id, table.ENCRYPTED_OVER_WA_ONE_TO_ONE) })
}

// CreateGroup makes a group with these people, whose IDs are separated by spaces, and tells its ID.
func (e *Engine) CreateGroup(people, name string) (string, error) {
	var members []int64
	for _, one := range strings.Fields(people) {
		if id := number(one); id != 0 && id != e.store.self.Load() {
			members = append(members, id)
		}
	}
	if len(members) < 2 {
		return "", errors.New("A group needs at least two other people")
	}
	// It gets a number of one's own first, and Facebook answers with the real one.
	own := methods.GenerateEpochID()
	answer, err := e.once("making a group", &socket.CreateGroupTask{
		Participants: members, SendPayload: socket.CreateGroupPayload{ThreadID: own, OTID: strconv.FormatInt(methods.GenerateEpochID(), 10), SendType: 8},
	})
	if err != nil {
		return "", err
	}
	var id int64
	for _, r := range answer.LSReplaceOptimisticThread {
		if r.ThreadKey1 == own {
			id = r.ThreadKey2
		}
	}
	if id == 0 {
		e.log.Error().Msg("Messenger did not name the new group")
		return "", errors.New("Messenger didn't confirm the group. Look there whether it was made.")
	}
	e.writing.Lock()
	err = e.store.write(func(tx *sql.Tx) error {
		if err := ensureChat(tx, id, table.GROUP_THREAD); err != nil {
			return err
		}
		if _, err := tx.Exec(`DELETE FROM glassenger_chats WHERE id = ?`, own); err != nil {
			return err
		}
		if _, err := tx.Exec(`UPDATE glassenger_chats SET activity = max(activity, ?1), read_to = max(read_to, ?1) WHERE id = ?2`, time.Now().UnixMilli(), id); err != nil {
			return err
		}
		for _, person := range append(members, e.store.self.Load()) {
			if _, err := tx.Exec(`INSERT INTO glassenger_members (chat, person, admin) VALUES (?, ?, ?) ON CONFLICT (chat, person) DO NOTHING`, id, person, person == e.store.self.Load()); err != nil {
				return err
			}
		}
		return nil
	})
	e.writing.Unlock()
	if err != nil {
		return "", err
	}
	group := strconv.FormatInt(id, 10)
	if name = strings.TrimSpace(name); name != "" {
		if err = e.Rename(group, name); err != nil {
			e.log.Warn().Msg("The new group has no name")
		}
	}
	e.listener.Changed("chats", "")
	return group, nil
}

// secretGroup gives the encrypted connection and the address of an encrypted group.
func (e *Engine) secretGroup(ctx context.Context, chat int64) (*whatsmeow.Client, waTypes.JID, error) {
	secret := e.waitSecret(ctx, 10*time.Second)
	if secret == nil || !secret.WaitForConnection(10*time.Second) {
		return nil, waTypes.JID{}, errors.New("Encrypted chats are not connected")
	}
	return secret, address(chat, table.ENCRYPTED_OVER_WA_GROUP), nil
}

// Rename gives a group another name, for everybody in it.
func (e *Engine) Rename(chat, name string) error {
	id := number(chat)
	if name = strings.TrimSpace(name); name == "" {
		return errors.New("A group needs a name")
	}
	kind, _ := e.store.chatType(id)
	if kind == table.ENCRYPTED_OVER_WA_GROUP {
		ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
		defer cancel()
		secret, group, err := e.secretGroup(ctx, id)
		if err != nil {
			return err
		}
		if err = secret.SetGroupName(ctx, group, name); err != nil {
			e.log.Err(err).Msg("The name of an encrypted group was not changed")
			return errors.New("Messenger refused")
		}
	} else if _, err := e.once("naming a group", &socket.RenameThreadTask{ThreadKey: id, ThreadName: name, SyncGroup: 1}); err != nil {
		return err
	}
	return e.here(id, `UPDATE glassenger_chats SET name = ? WHERE id = ?`, name, id)
}

// GroupPicture gives a group another picture, a JPEG file.
func (e *Engine) GroupPicture(chat, file string) error {
	id := number(chat)
	if kind, _ := e.store.chatType(id); kind.IsWhatsApp() {
		return errors.New("The picture of an encrypted group can only be changed in Messenger")
	}
	if info, err := os.Stat(file); err != nil || !info.Mode().IsRegular() {
		return errors.New("The picture could not be read")
	} else if info.Size() > largestPicture {
		return errors.New("The picture is too large")
	}
	data, err := os.ReadFile(file)
	if err != nil {
		return errors.New("The picture could not be read")
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 90*time.Second)
	defer cancel()
	client := e.waitClient(ctx, 10*time.Second)
	if client == nil {
		return errOffline
	}
	answer, err := client.GetHTTP().SendMercuryUploadRequest(ctx, id, &httpclient.MercuryUploadMedia{Filename: "image.jpg", MimeType: jpeg, MediaData: data})
	if err != nil || answer.Payload.RealMetadata == nil || answer.Payload.RealMetadata.GetFbId() == 0 {
		e.log.Err(err).Msg("The picture of a group was not taken")
		return errors.New("Messenger didn't take the picture")
	}
	if _, err = e.once("the picture of a group", &socket.SetThreadImageTask{ThreadKey: id, ImageID: answer.Payload.RealMetadata.GetFbId(), SyncGroup: 1}); err != nil {
		return err
	}
	// Facebook names its address a moment later. Until then the file does.
	own := e.pictureFile(chat, "group "+strconv.FormatInt(time.Now().UnixMilli(), 10))
	if e.keepPicture(own, data) != nil {
		return nil
	}
	return e.here(id, `UPDATE glassenger_chats SET picture = ? WHERE id = ?`, "file://"+own, id)
}

// AddPeople brings people into a group. Their IDs are separated by spaces.
func (e *Engine) AddPeople(chat, people string) error {
	var members []int64
	for _, one := range strings.Fields(people) {
		if id := number(one); id != 0 {
			members = append(members, id)
		}
	}
	if len(members) == 0 {
		return errors.New("Nobody to add")
	}
	id := number(chat)
	kind, _ := e.store.chatType(id)
	if kind == table.ENCRYPTED_OVER_WA_GROUP {
		if err := e.changeSecretGroup(id, members, whatsmeow.ParticipantChangeAdd); err != nil {
			return err
		}
	} else if _, err := e.once("adding people", &socket.AddParticipantsTask{ThreadKey: id, ContactIDs: members, SyncGroup: 1}); err != nil {
		return err
	}
	for _, person := range members {
		if err := e.here(id, `INSERT INTO glassenger_members (chat, person) VALUES (?, ?) ON CONFLICT (chat, person) DO NOTHING`, id, person); err != nil {
			return err
		}
	}
	return nil
}

// RemovePerson takes somebody out of a group. For oneself that is leaving it.
func (e *Engine) RemovePerson(chat, person string) error {
	id, who := number(chat), number(person)
	kind, _ := e.store.chatType(id)
	self := who == e.store.self.Load()
	var err error
	switch {
	case kind == table.ENCRYPTED_OVER_WA_GROUP && self:
		ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
		defer cancel()
		secret, group, offline := e.secretGroup(ctx, id)
		if offline != nil {
			return offline
		}
		if err = secret.LeaveGroup(ctx, group); err != nil {
			e.log.Err(err).Msg("An encrypted group was not left")
			err = errors.New("Messenger refused")
		}
	case kind == table.ENCRYPTED_OVER_WA_GROUP:
		err = e.changeSecretGroup(id, []int64{who}, whatsmeow.ParticipantChangeRemove)
	default:
		_, err = e.once("removing somebody", &socket.RemoveParticipantTask{ThreadID: id, ContactID: who, SyncGroup: 1})
	}
	if err != nil {
		return err
	}
	if self {
		if err = e.here(id, `UPDATE glassenger_chats SET left_at = ? WHERE id = ?`, time.Now().UnixMilli(), id); err != nil {
			return err
		}
	}
	return e.here(id, `DELETE FROM glassenger_members WHERE chat = ? AND person = ?`, id, who)
}

// Leave takes the person out of a group.
func (e *Engine) Leave(chat string) error {
	return e.RemovePerson(chat, strconv.FormatInt(e.store.self.Load(), 10))
}

// MakeAdmin lets somebody manage a group, or no longer.
func (e *Engine) MakeAdmin(chat, person string, on bool) error {
	id, who := number(chat), number(person)
	kind, _ := e.store.chatType(id)
	if kind == table.ENCRYPTED_OVER_WA_GROUP {
		change := whatsmeow.ParticipantChangeDemote
		if on {
			change = whatsmeow.ParticipantChangePromote
		}
		if err := e.changeSecretGroup(id, []int64{who}, change); err != nil {
			return err
		}
	} else {
		task := &socket.UpdateAdminTask{ThreadKey: id, ContactID: who}
		if on {
			task.IsAdmin = 1
		}
		if _, err := e.once("making an admin", task); err != nil {
			return err
		}
	}
	return e.here(id, `UPDATE glassenger_members SET admin = ? WHERE chat = ? AND person = ?`, on, id, who)
}

func (e *Engine) changeSecretGroup(chat int64, people []int64, change whatsmeow.ParticipantChange) error {
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	secret, group, err := e.secretGroup(ctx, chat)
	if err != nil {
		return err
	}
	who := make([]waTypes.JID, len(people))
	for i, id := range people {
		who[i] = waTypes.NewJID(strconv.FormatInt(id, 10), waTypes.MessengerServer)
	}
	answer, err := secret.UpdateGroupParticipants(ctx, group, who, change)
	if err != nil {
		e.log.Err(err).Msg("An encrypted group was not changed")
		return errors.New("Messenger refused")
	}
	for _, one := range answer {
		if one.Error != 0 {
			e.log.Error().Msg(fmt.Sprintf("Messenger refused to change an encrypted group: %d", one.Error))
			return errors.New("Messenger refused")
		}
	}
	return nil
}

// lookIntoGroup asks the encrypted connection who is in a group and who manages it, once while the app runs. News follow by themselves.
func (e *Engine) lookIntoGroup(chat int64) {
	kind, _ := e.store.chatType(chat)
	_, secret := e.clients()
	if kind != table.ENCRYPTED_OVER_WA_GROUP || secret == nil || !secret.IsConnected() {
		return
	}
	if _, again := e.lookedInto.LoadOrStore(chat, true); again {
		return
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 20*time.Second)
	defer cancel()
	info, err := secret.GetGroupInfo(ctx, address(chat, kind))
	if err != nil {
		e.log.Err(err).Msg("Could not look into an encrypted group")
		return
	}
	e.writing.Lock()
	err = e.store.write(func(tx *sql.Tx) error { return keepGroup(tx, chat, info.Participants) })
	e.writing.Unlock()
	if err != nil {
		e.log.Err(err).Msg("Could not store who is in a group")
		return
	}
	e.listener.Changed("messages", strconv.FormatInt(chat, 10))
}

// keepGroup stores exactly these people. The nicknames stay.
func keepGroup(tx *sql.Tx, chat int64, people []waTypes.GroupParticipant) error {
	if len(people) == 0 {
		return nil
	}
	if _, err := tx.Exec(`UPDATE glassenger_members SET admin = -1 WHERE chat = ?`, chat); err != nil {
		return err
	}
	for _, p := range people {
		if id := number(p.JID.User); id != 0 {
			if _, err := tx.Exec(`INSERT INTO glassenger_members (chat, person, admin) VALUES (?, ?, ?) ON CONFLICT (chat, person) DO UPDATE SET admin = excluded.admin`, chat, id, p.IsAdmin || p.IsSuperAdmin); err != nil {
				return err
			}
		}
	}
	_, err := tx.Exec(`DELETE FROM glassenger_members WHERE chat = ? AND admin = -1`, chat)
	return err
}

// secretGroupNews takes what the encrypted connection tells about a group: a new name, who came, who went, who manages it.
func (e *Engine) secretGroupNews(news *events.GroupInfo) {
	chat := number(news.JID.User)
	if chat == 0 {
		return
	}
	e.writing.Lock()
	err := e.store.write(func(tx *sql.Tx) error { return changeGroup(tx, e.store.self.Load(), chat, news) })
	e.writing.Unlock()
	if err != nil {
		e.log.Err(err).Msg("Could not store what changed in a group")
	}
	e.listener.Changed("messages", strconv.FormatInt(chat, 10))
	e.listener.Changed("chats", "")
}

func changeGroup(tx *sql.Tx, self, chat int64, news *events.GroupInfo) (err error) {
	run := func(query string, args ...any) {
		if err == nil {
			_, err = tx.Exec(query, args...)
		}
	}
	if news.Name != nil && news.Name.Name != "" {
		run(`UPDATE glassenger_chats SET name = ? WHERE id = ?`, news.Name.Name, chat)
	}
	for _, who := range news.Join {
		run(`INSERT INTO glassenger_members (chat, person) VALUES (?, ?) ON CONFLICT (chat, person) DO NOTHING`, chat, number(who.User))
		if number(who.User) == self {
			run(`UPDATE glassenger_chats SET left_at = 0 WHERE id = ?`, chat)
		}
	}
	for _, who := range news.Leave {
		run(`DELETE FROM glassenger_members WHERE chat = ? AND person = ?`, chat, number(who.User))
		if number(who.User) == self {
			run(`UPDATE glassenger_chats SET left_at = ? WHERE id = ?`, news.Timestamp.UnixMilli(), chat)
		}
	}
	for _, who := range news.Promote {
		run(`UPDATE glassenger_members SET admin = 1 WHERE chat = ? AND person = ?`, chat, number(who.User))
	}
	for _, who := range news.Demote {
		run(`UPDATE glassenger_members SET admin = 0 WHERE chat = ? AND person = ?`, chat, number(who.User))
	}
	return
}
