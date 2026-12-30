package engine

import (
	"database/sql"
	"strconv"

	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// Reader is how far somebody has read a chat.
type Reader struct {
	ID      string `json:"id"`
	Name    string `json:"name"`
	Picture string `json:"picture"`
	UpTo    int64  `json:"upTo"` // the time of the latest message that they have seen
	Got     int64  `json:"got"`  // and of the latest that has reached their phone
}

func hasRead(tx *sql.Tx, chat, person, upTo int64) error {
	_, err := tx.Exec(`INSERT INTO orbit_reads VALUES (?, ?, ?) ON CONFLICT (chat, person) DO UPDATE SET upto = max(upto, excluded.upto)`, chat, person, upTo)
	return err
}

func (a *applier) readers(news *table.LSTable) {
	read := func(key, person, upTo int64) {
		if person == a.self || person == 0 || upTo <= 0 {
			return
		}
		if chat := a.chat(key); a.err == nil {
			a.err = hasRead(a.tx, chat, person, upTo)
		}
	}
	for _, m := range news.LSAddParticipantIdToGroupThread {
		read(m.ThreadKey, m.ContactId, m.ReadWatermarkTimestampMs)
	}
	for _, r := range news.LSUpdateReadReceipt {
		// Without a mark it is what had been said when they looked.
		upTo := r.ReadWatermarkTimestampMs
		if upTo == 0 {
			upTo = r.ReadActionTimestampMs
		}
		read(r.ThreadKey, r.ContactId, upTo)
	}
}

// secretRead takes the receipt for encrypted messages, which names each of them.
func (e *Engine) secretRead(news *events.Receipt) {
	person := number(news.Sender.User)
	if person == e.store.self && (news.Type == waTypes.ReceiptTypeRead || news.Type == waTypes.ReceiptTypeReadSelf) {
		e.ownRead(news)
		return
	}
	read, got := news.Type == waTypes.ReceiptTypeRead, news.Type == waTypes.ReceiptTypeDelivered
	if !read && !got || person == e.store.self || person == 0 {
		return
	}
	fresh := read
	chat := number(news.Chat.User)
	e.writing.Lock()
	err := e.store.write(func(tx *sql.Tx) error {
		var upTo int64
		for _, id := range news.MessageIDs {
			var at int64
			if tx.QueryRow(`SELECT ts FROM orbit_messages WHERE chat = ? AND id = ?`, chat, id).Scan(&at) == nil {
				upTo = max(upTo, at)
			}
		}
		if upTo == 0 {
			return nil // about messages that are not here
		} else if got {
			var err error
			fresh, err = hasReceived(tx, chat, person, upTo)
			return err
		}
		return hasRead(tx, chat, person, upTo)
	})
	e.writing.Unlock()
	if err != nil {
		e.log.Err(err).Msg("Could not store who has read")
		return
	} else if !fresh { // every phone and browser of somebody says so for itself
		return
	}
	e.listener.Changed("messages", strconv.FormatInt(chat, 10))
	e.listener.Changed("chats", "")
}

// Readers tells as JSON how far everybody else has read a chat, and how far it has reached them. Who has said something has read what
// stood before it.
func (e *Engine) Readers(chat string) (string, error) {
	rows, err := e.store.db.Query(`
		SELECT r.person, max(r.upto), max(r.got), coalesce(nullif(n.nick, ''), nullif(p.first, ''), p.name, ''), coalesce(p.picture, '') FROM (
			SELECT person, upto, upto AS got FROM orbit_reads WHERE chat = ?1
			UNION ALL SELECT person, 0, upto FROM orbit_delivered WHERE chat = ?1
			UNION ALL SELECT sender, max(ts), max(ts) FROM orbit_messages WHERE chat = ?1 AND kind <> ?3 GROUP BY sender
		) r LEFT JOIN orbit_people p ON p.id = r.person LEFT JOIN orbit_members n ON n.chat = ?1 AND n.person = r.person
		WHERE r.person NOT IN (0, ?2) GROUP BY r.person ORDER BY 2 DESC, 1`, number(chat), e.store.self, kindInfo)
	if err != nil {
		return "", err
	}
	defer rows.Close()
	list := []Reader{}
	for rows.Next() {
		var id int64
		var r Reader
		if err = rows.Scan(&id, &r.UpTo, &r.Got, &r.Name, &r.Picture); err != nil {
			return "", err
		}
		r.ID = strconv.FormatInt(id, 10)
		list = append(list, r)
	}
	return toJSON(list), rows.Err()
}
