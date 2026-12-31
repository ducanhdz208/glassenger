package engine

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"strconv"
	"time"

	"go.mau.fi/whatsmeow"

	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// findSecretGroups asks the encrypted connection for all groups. Facebook's own list leaves some of them out.
func (e *Engine) findSecretGroups(ctx context.Context, secret *whatsmeow.Client) {
	if last := number(e.store.note("groups asked")); time.Now().UnixMilli()-last < day/4 {
		return
	}
	_ = e.store.setNote("groups asked", strconv.FormatInt(time.Now().UnixMilli(), 10))
	groups, err := secret.GetJoinedGroups(ctx)
	if err != nil {
		e.result("encrypted groups", "not told: "+plain(err))
		return
	}
	added := 0
	for _, group := range groups {
		id := number(group.JID.User)
		if id == 0 {
			continue
		}
		members := make([]int64, 0, len(group.Participants))
		for _, p := range group.Participants {
			members = append(members, number(p.JID.User))
		}
		if e.addGroup(id, group.Name, group.GroupCreated, members) {
			added++
		}
	}
	e.result("encrypted groups", fmt.Sprintf("%d told, %d of them were missing", len(groups), added))
	e.listener.Changed("chats", "")
}

// addGroup puts a group into the list that was not there. Its messages come out of the backup, or when somebody writes.
func (e *Engine) addGroup(id int64, name string, since time.Time, members []int64) (added bool) {
	e.writing.Lock()
	defer e.writing.Unlock()
	err := e.store.write(func(tx *sql.Tx) error {
		var activity int64
		if err := tx.QueryRow(`SELECT activity FROM glassenger_chats WHERE id = ?`, id).Scan(&activity); err != nil && !errors.Is(err, sql.ErrNoRows) {
			return err
		} else if activity > 0 {
			return nil
		}
		at := max(since.UnixMilli(), 1)
		if _, err := tx.Exec(`INSERT INTO glassenger_chats (id, type, name, folder, activity, read_to) VALUES (?1, 16, ?2, 'inbox', ?3, ?3)
			ON CONFLICT (id) DO UPDATE SET type = 16, name = CASE WHEN name = '' THEN excluded.name ELSE name END, activity = excluded.activity, read_to = excluded.read_to`, id, name, at); err != nil {
			return err
		}
		for _, person := range members {
			if person == 0 {
				continue
			}
			if _, err := tx.Exec(`INSERT OR IGNORE INTO glassenger_members (chat, person) VALUES (?, ?)`, id, person); err != nil {
				return err
			}
		}
		added = true
		return nil
	})
	if err != nil {
		e.log.Err(err).Msg("Could not store a group")
		return false
	}
	return added
}

// nicknameTask sets how somebody is called in one chat, for everybody in it. An empty name takes it away.
type nicknameTask struct {
	ThreadKey int64  `json:"thread_key"`
	ContactID int64  `json:"contact_id"`
	Nickname  string `json:"nickname"`
	SyncGroup int64  `json:"sync_group"`
}

func (t *nicknameTask) GetLabel() string      { return "44" }
func (t *nicknameTask) Create() (any, string) { return t, "thread_participant_nickname" }

var _ socket.Task = (*nicknameTask)(nil)

// Nickname sets how somebody is called in a chat. Everybody in it sees that, in Messenger as well.
func (e *Engine) Nickname(chat, person, name string) error {
	id, who := number(chat), number(person)
	if client, _ := e.clients(); client == nil && e.pretend == nil {
		return errOffline
	}
	key, group, err := e.placeQuietly(id)
	if err != nil {
		return err
	}
	if _, err = e.once("a nickname", &nicknameTask{ThreadKey: key, ContactID: who, Nickname: name, SyncGroup: group}); errors.Is(err, errOffline) {
		return err
	} else if err != nil {
		return errors.New("The nickname was not changed")
	}
	e.writing.Lock()
	_, err = e.store.db.Exec(`INSERT INTO glassenger_members (chat, person, nick) VALUES (?, ?, ?) ON CONFLICT (chat, person) DO UPDATE SET nick = excluded.nick`, id, who, name)
	e.writing.Unlock()
	if err != nil {
		return err
	}
	e.listener.Changed("messages", chat)
	e.listener.Changed("chats", "")
	return nil
}

func refused(answer *table.LSTable) string {
	for _, failed := range answer.LSHandleFailedTask {
		return firstOf(failed.Message, "failed")
	}
	if len(answer.LSIssueNewError) > 0 {
		return "an error"
	}
	return ""
}
