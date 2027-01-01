package engine

import (
	"database/sql"
	"errors"
	"os"
	"strconv"
	"strings"

	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	waTypes "go.mau.fi/whatsmeow/types"
)

// What happens to a message after it was said: it is taken back, or put in other words. In a normal chat Facebook has looked at who
// asks. In an encrypted one nobody can, so it is done here: only the author counts, in groups as well. Neither whatsmeow nor
// mautrix-meta knows of admins who could take back the words of others in an encrypted chat of Messenger.

// changes holds what came before the message that it is about. The encrypted connection and the backup deliver at the same time, and a
// message that could not be decrypted comes a second time, maybe after it was taken back. sender is who asked, so that it still only
// counts for a message of theirs.
const changes = `CREATE TABLE IF NOT EXISTS glassenger_changes (chat INTEGER NOT NULL, id TEXT NOT NULL, sender INTEGER NOT NULL,
	gone INTEGER NOT NULL DEFAULT 0, text TEXT NOT NULL DEFAULT '', at INTEGER NOT NULL DEFAULT 0, PRIMARY KEY (chat, id, sender));`

// errNotTheirs is no trouble with the storage: the message was not from the one who wanted to change it.
var errNotTheirs = errors.New("the message is from somebody else")

// reserved tells whether an ID is of a form that only Facebook and Glassenger give out. The ID of an encrypted message is a number that its
// sender chooses. With one of these forms it could take the place of a message of the normal chat (mid.), of one on its way (local:), of a
// call (call:), of a note about a key (key:) or a theme (theme:), or of what belongs to another message (#).
func reserved(id string) bool {
	return strings.HasPrefix(id, "mid.") || strings.HasPrefix(id, "local:") || strings.HasPrefix(id, "call:") || strings.HasPrefix(id, "key:") || strings.HasPrefix(id, themeLine) || strings.Contains(id, "#")
}

// takeBack obeys the author of a message who does not want it to be read any more.
func takeBack(tx *sql.Tx, chat int64, id string, sender, at int64) error {
	var author int64
	switch err := tx.QueryRow(`SELECT sender FROM glassenger_messages WHERE chat = ? AND id = ?`, chat, id).Scan(&author); {
	case errors.Is(err, sql.ErrNoRows):
		_, err = tx.Exec(`INSERT INTO glassenger_changes (chat, id, sender, gone, at) VALUES (?, ?, ?, 1, ?) ON CONFLICT DO UPDATE SET gone = 1, text = '', at = excluded.at`, chat, id, sender, at)
		return err
	case err != nil:
		return err
	case author != sender:
		return errNotTheirs
	}
	return erase(tx, chat, id)
}

// erase leaves nothing of a message but the fact that there was one.
func erase(tx *sql.Tx, chat int64, id string) error {
	for _, query := range []string{
		`DELETE FROM glassenger_media WHERE chat = ?1 AND (id = ?2 OR id > ?2 || '#' AND id < ?2 || '$')`,
		`DELETE FROM glassenger_messages WHERE chat = ?1 AND id > ?2 || '#' AND id < ?2 || '$'`, // more pictures of the same message: the sign $ follows on #
		`DELETE FROM glassenger_reactions WHERE chat = ?1 AND id = ?2`,
		`DELETE FROM glassenger_once WHERE chat = ?1 AND id = ?2`,
		`DELETE FROM glassenger_pins WHERE chat = ?1 AND id = ?2`,
		`UPDATE glassenger_messages SET reply_url = '', reply_text = '' WHERE chat = ?1 AND reply_id = ?2`, // nothing of it stays in the answers
		`UPDATE glassenger_messages SET kind = '` + kindUnsent + `', text = '', url = '', link = '', quote = '', about = '', thumb = '', reply_id = '', reply_sender = '', reply_text = '', reply_url = '',
			width = 0, height = 0, changed = 0, forwarded = 0, big = 0, poll = '', mentions = '', once = 0 WHERE chat = ?1 AND id = ?2`,
	} {
		if _, err := tx.Exec(query, chat, id); err != nil {
			return err
		}
	}
	return nil
}

// rewrite puts a message of an encrypted chat in the new words of its author. Of several edits the latest stays, in whatever order they come.
func rewrite(tx *sql.Tx, chat int64, id string, sender int64, text string, at int64) error {
	var author int64
	var kind string
	err := tx.QueryRow(`SELECT sender, kind FROM glassenger_messages WHERE chat = ? AND id = ?`, chat, id).Scan(&author, &kind)
	switch {
	case err != nil && !errors.Is(err, sql.ErrNoRows):
		return err
	case err == nil && author != sender:
		return errNotTheirs
	case err != nil || kind == kindLocked:
		_, err = tx.Exec(`INSERT INTO glassenger_changes (chat, id, sender, text, at) VALUES (?, ?, ?, ?, ?)
			ON CONFLICT DO UPDATE SET text = excluded.text, at = excluded.at WHERE gone = 0 AND excluded.at >= at`, chat, id, sender, text, at)
		return err
	}
	// A card that was made of the words is words again.
	if _, err = tx.Exec(`UPDATE glassenger_messages SET kind = ?1, url = '', link = '' WHERE chat = ?2 AND id = ?3 AND kind = ?4 AND edited <= ?5`, kindText, chat, id, kindLink, at); err != nil {
		return err
	}
	_, err = tx.Exec(`UPDATE glassenger_messages SET edits = edits + (text <> ?1), text = ?1, edited = ?2 WHERE chat = ?3 AND id = ?4 AND kind <> ?5 AND edited <= ?2`, text, at, chat, id, kindUnsent)
	return err
}

// editedAt is when somebody changed their words. at is when that arrived.
func editedAt(edit *waConsumerApplication.ConsumerApplication_EditMessage, at int64) int64 {
	if edit.GetTimestampMS() > 0 {
		return edit.GetTimestampMS()
	}
	return at
}

// asItIs brings a message that is about to be stored in line with what is known about it already. stays tells that the stored one is
// better and is to be left alone.
func asItIs(tx *sql.Tx, m message) (now message, stays bool, err error) {
	var author, edited int64
	var kind, text string
	err = tx.QueryRow(`SELECT sender, kind, text, edited FROM glassenger_messages WHERE chat = ? AND id = ?`, m.Chat, m.ID).Scan(&author, &kind, &text, &edited)
	if err != nil && !errors.Is(err, sql.ErrNoRows) {
		return m, false, err
	}
	if err == nil {
		switch {
		case author != 0 && author != m.Sender && !strings.HasPrefix(m.ID, "mid."): // the sender chooses the ID of an encrypted message
			return m, false, errNotTheirs
		case kind == kindUnsent: // it does not come back out of the backup
			return m.takenBack(), true, nil
		case m.Kind == kindLocked && kind != kindLocked: // it came out of the backup first, and could be read there
			return m, true, nil
		case edited > m.Edited && m.Kind != kindUnsent:
			m.Text, m.Edited = text, edited
		}
	}
	var gone bool
	switch err = tx.QueryRow(`SELECT gone, text, at FROM glassenger_changes WHERE chat = ? AND id = ? AND sender = ?`, m.Chat, m.ID, m.Sender).Scan(&gone, &text, &edited); {
	case errors.Is(err, sql.ErrNoRows):
		return m, false, nil
	case err != nil:
		return m, false, err
	case gone:
		m = m.takenBack()
	case m.Kind == kindLocked: // goes on waiting for the message itself
		return m, false, nil
	case edited >= m.Edited && m.Kind != kindUnsent:
		m.Text, m.Edited = text, edited
	}
	_, err = tx.Exec(`DELETE FROM glassenger_changes WHERE chat = ? AND id = ?`, m.Chat, m.ID)
	return m, false, err
}

func (m message) takenBack() message {
	return message{Chat: m.Chat, ID: m.ID, Sender: m.Sender, TS: m.TS, OTID: m.OTID, Kind: kindUnsent, Past: m.Past}
}

// alter does something to an encrypted message for the one who sent news about it. What they may not do is not done, and not asked for again.
func (e *Engine) alter(info waTypes.MessageInfo, do func(tx *sql.Tx) error) bool {
	e.writing.Lock()
	err := e.store.writeForGood(do)
	e.writing.Unlock()
	return e.told(info, err)
}

// place is where a message stands.
type place struct {
	chat int64
	id   string
}

// partsOf are a message and the other pictures, videos and files that were sent in the same one.
func partsOf(tx *sql.Tx, chat int64, id string) []place {
	parts := []place{{chat, id}}
	rows, err := tx.Query(`SELECT id FROM glassenger_messages WHERE chat = ?1 AND id > ?2 || '#' AND id < ?2 || '$'`, chat, id)
	if err != nil {
		return parts
	}
	defer rows.Close()
	for rows.Next() {
		part := place{chat: chat}
		if rows.Scan(&part.id) == nil {
			parts = append(parts, part)
		}
	}
	return parts
}

// forgetFiles removes what was fetched of messages that are gone: pictures, voice messages, videos and files.
func (e *Engine) forgetFiles(gone []place) {
	for _, p := range gone {
		chat := strconv.FormatInt(p.chat, 10)
		for _, file := range []string{e.pictureFile(chat, p.id), e.wholeFile(chat, p.id), e.pictureFile(chat, p.id+thumbMark), e.pictureFile(chat, p.id+replyMark)} {
			_ = os.Remove(file)
		}
	}
}

// nothingNew takes a chat out of the unread ones when all that was new in it is gone. at is when the latest of it was said.
func nothingNew(tx *sql.Tx, self, chat, at int64) error {
	_, err := tx.Exec(`UPDATE glassenger_chats SET news = read_to WHERE id = ?1 AND news > read_to AND news - ?2 < ?3
		AND NOT EXISTS (SELECT 1 FROM glassenger_messages WHERE chat = ?1 AND ts > glassenger_chats.read_to AND sender <> ?4 AND kind <> ?5)`, chat, at, sameMoment, self, kindInfo)
	return err
}
