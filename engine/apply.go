package engine

import (
	"database/sql"
	"errors"
	"strconv"
	"strings"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// apply writes one table of news from Facebook into the store and tells which chats changed, and whether anything at all was written.
func (s *archive) apply(news *table.LSTable) (changed map[int64]bool, gone []place, themed []rethemed, written bool, err error) {
	changed = make(map[int64]bool)
	var before, after int64
	err = s.write(func(tx *sql.Tx) error {
		a := applier{tx: tx, self: s.self.Load(), changed: changed}
		a.err = tx.QueryRow(`SELECT total_changes()`).Scan(&before)
		a.people(news)
		a.keys(news)
		a.chats(news)
		a.themes(news)
		a.messages(news)
		a.polls(news)
		a.pins(news)
		a.reactions(news)
		a.quietMentions(news)
		a.readers(news)
		a.delivered(news)
		a.presence(news)
		a.manage(news)
		if a.err == nil {
			a.err = tx.QueryRow(`SELECT total_changes()`).Scan(&after)
		}
		gone, themed = a.gone, a.themed
		return a.err
	})
	return changed, gone, themed, after != before, err
}

type applier struct {
	tx      *sql.Tx
	self    int64
	changed map[int64]bool
	gone    []place // messages that were taken back
	themed  []rethemed
	err     error
}

func (a *applier) run(query string, args ...any) {
	if a.err == nil {
		_, a.err = a.tx.Exec(query, args...)
	}
}

// chat finds the chat behind one of Facebook's thread keys. An encrypted chat has two: a key in
// Facebook's own list and the address that encrypted messages use. Glassenger goes by the address.
func (a *applier) chat(key int64) int64 {
	id := key
	if a.err == nil {
		if err := a.tx.QueryRow(`SELECT chat FROM glassenger_keys WHERE fb_key = ?`, key).Scan(&id); err != nil && err != sql.ErrNoRows {
			a.err = err
		}
	}
	a.changed[id] = true
	return id
}

func (a *applier) person(id int64, name, first string, pictures ...string) {
	picture, detour := sorted(pictures...)
	a.run(`
		INSERT INTO glassenger_people (id, name, first, picture, detour) VALUES (?, ?, ?, ?, ?) ON CONFLICT (id) DO UPDATE SET
			name = CASE WHEN excluded.name = '' THEN name ELSE excluded.name END,
			first = CASE WHEN excluded.first = '' THEN first ELSE excluded.first END,
			detour = CASE WHEN excluded.detour = '' THEN detour ELSE excluded.detour END,
			picture = CASE WHEN excluded.picture = '' THEN picture ELSE excluded.picture END`, id, name, first, picture, detour)
}

func (a *applier) people(news *table.LSTable) {
	for _, c := range news.LSVerifyContactRowExists {
		a.person(c.ContactId, c.Name, c.FirstName, c.ProfilePictureUrl, c.ProfilePictureFallbackUrl)
	}
	for _, c := range news.LSDeleteThenInsertContact {
		a.person(c.Id, c.Name, c.FirstName, c.ProfilePictureLargeUrl, c.ProfilePictureUrl, c.ProfilePictureFallbackUrl)
	}
}

func (a *applier) keys(news *table.LSTable) {
	link := func(key, chat int64) {
		if key == 0 || chat == 0 {
			return
		}
		a.run(`INSERT INTO glassenger_keys VALUES (?, ?) ON CONFLICT (fb_key) DO UPDATE SET chat = excluded.chat`, key, chat)
		if key != chat { // the chat may have been stored under the other key already
			a.inherit(chat, key, toldByItself)
			a.joined(key, chat)
			a.run(`UPDATE glassenger_chats SET fb_key = ? WHERE id = ?`, key, chat)
		}
	}
	for _, k := range news.LSUpdateThreadAuthorityAndMappingWithOTIDFromJID {
		link(k.ThreadKey, k.ThreadJID)
	}
	for _, k := range news.LSVerifyHybridThreadExists {
		link(k.ThreadKey, k.ThreadJID)
	}
}

type thread struct {
	key, activity, readTo, muted   int64
	mutedCalls                     int64
	asks                           bool  // an admin has to let in who joins
	lastSender, unread             int64 // who said the last thing, and how many are unread, as far as Facebook tells
	parent, themeColor, theme      int64
	whole                          bool // everything about it was told, so that no theme means the usual one
	kind                           table.ThreadType
	name, picture, snippet, folder string
	spare                          string // another address of the picture
	emoji                          string
}

func (a *applier) thread(t thread) {
	picture, detour := sorted(t.picture, t.spare)
	id := a.chat(t.key)
	if a.err != nil {
		return
	}
	var known table.ThreadType
	if err := a.tx.QueryRow(`SELECT type FROM glassenger_chats WHERE id = ?`, id).Scan(&known); err != nil && err != sql.ErrNoRows {
		a.err = err
		return
	}
	if known.IsWhatsApp() && !t.kind.IsWhatsApp() {
		// The same people had this chat before it was encrypted. It lends its picture and its past, and nothing else.
		a.run(`UPDATE glassenger_chats SET open_id = ?, picture = CASE WHEN picture = '' THEN ? ELSE picture END,
			theme_color = CASE WHEN ? <> 0 THEN ? ELSE theme_color END WHERE id = ?`, t.key, picture, t.themeColor, t.themeColor, id)
		if t.theme != 0 {
			a.wear(id, t.theme, toldByOldOne, false)
		}
		return
	}
	news, readTo := a.newsIn(t, id, known)
	a.run(`
		INSERT INTO glassenger_chats (id, fb_key, type, name, picture, detour, snippet, activity, read_to, folder, muted, emoji, parent, theme_color, told_to, news, muted_calls, asks) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
		ON CONFLICT (id) DO UPDATE SET
			open_id = CASE WHEN excluded.type IN (15, 16) AND type NOT IN (0, 15, 16) THEN id ELSE open_id END,
			fb_key = excluded.fb_key,
			parent = CASE WHEN excluded.parent > 0 THEN excluded.parent ELSE parent END,
			detour = CASE WHEN excluded.detour = '' THEN detour ELSE excluded.detour END,
			type = CASE WHEN excluded.type = 0 THEN type ELSE excluded.type END,
			name = excluded.name, folder = excluded.folder, muted = excluded.muted, emoji = excluded.emoji, muted_calls = excluded.muted_calls, asks = excluded.asks,
			theme_color = CASE WHEN excluded.theme_color <> 0 THEN excluded.theme_color ELSE theme_color END,
			picture = CASE WHEN excluded.picture = '' THEN picture ELSE excluded.picture END,
			snippet = CASE WHEN excluded.snippet <> '' AND excluded.activity >= activity THEN excluded.snippet ELSE snippet END,
			activity = max(activity, excluded.activity),
			read_to = max(read_to, excluded.read_to), told_to = max(told_to, excluded.told_to), news = max(news, excluded.news)`,
		id, t.key, int64(t.kind), t.name, picture, detour, t.snippet, t.activity, readTo, t.folder, t.muted, t.emoji, t.parent, t.themeColor, max(t.readTo, 0), news, t.mutedCalls, t.asks)
	if t.theme != 0 || t.whole && !t.kind.IsWhatsApp() {
		a.wear(id, t.theme, toldByItself, false)
	}
}

func (a *applier) chats(news *table.LSTable) {
	described := make(map[int64]bool)
	for _, t := range news.LSDeleteThenInsertThread {
		described[t.ThreadKey] = true
		a.thread(thread{
			key: t.ThreadKey, kind: t.ThreadType, name: t.ThreadName, picture: t.ThreadPictureUrl, spare: t.ThreadPictureUrlFallback,
			snippet: t.Snippet, lastSender: t.SnippetSenderContactId, unread: t.UnreadMessageCount, folder: t.FolderName, activity: t.LastActivityTimestampMs, readTo: t.LastReadWatermarkTimestampMs, muted: t.MuteExpireTimeMs, emoji: t.CustomEmoji, parent: t.ParentThreadKey, themeColor: t.OutgoingBubbleColor, theme: t.ThemeFbid, whole: true,
			mutedCalls: t.MuteCallsExpireTimeMs, asks: t.NeedsAdminApprovalForNewParticipant,
		})
	}
	for _, t := range news.LSUpdateOrInsertThread {
		described[t.ThreadKey] = true
		a.thread(thread{
			key: t.ThreadKey, kind: t.ThreadType, name: t.ThreadName, picture: t.ThreadPictureUrl, spare: t.ThreadPictureUrlFallback,
			snippet: t.Snippet, lastSender: t.SnippetSenderContactId, folder: t.FolderName, activity: t.LastActivityTimestampMs, readTo: t.LastReadWatermarkTimestampMs, muted: t.MuteExpireTimeMs, emoji: t.CustomEmoji, parent: t.ParentThreadKey, themeColor: t.OutgoingBubbleColor, theme: t.ThemeFbid,
			mutedCalls: t.MuteCallsExpireTimeMs, asks: t.NeedsAdminApprovalForNewParticipant,
		})
	}
	for _, l := range news.LSCreateOpenToE2EEThreadLink {
		if l.OpenThreadID == 0 || l.ArmadilloThreadID == 0 || !l.ShowOpenMessageHistory {
			continue
		}
		if l.OpenThreadID != l.ArmadilloThreadID {
			a.run(`INSERT INTO glassenger_keys VALUES (?, ?) ON CONFLICT (fb_key) DO UPDATE SET chat = excluded.chat`, l.OpenThreadID, l.ArmadilloThreadID)
		}
		a.run(`UPDATE glassenger_chats SET open_id = ? WHERE id = ?`, l.OpenThreadID, l.ArmadilloThreadID)
	}
	for _, t := range news.LSVerifyThreadExists {
		a.run(`INSERT INTO glassenger_chats (id, fb_key, type, folder) VALUES (?, ?, ?, ?) ON CONFLICT (id) DO NOTHING`,
			a.chat(t.ThreadKey), t.ThreadKey, int64(t.ThreadType), t.FolderName)
	}
	for _, m := range news.LSAddParticipantIdToGroupThread {
		a.run(`INSERT INTO glassenger_members (chat, person, nick) VALUES (?, ?, ?) ON CONFLICT (chat, person) DO UPDATE SET nick = excluded.nick`,
			a.chat(m.ThreadKey), m.ContactId, m.Nickname)
	}
	for _, m := range news.LSRemoveParticipantFromThread {
		a.run(`DELETE FROM glassenger_members WHERE chat = ? AND person = ?`, a.chat(m.ThreadKey), m.ParticipantId)
	}
	for _, t := range news.LSSyncUpdateThreadName {
		a.run(`UPDATE glassenger_chats SET name = ? WHERE id = ?`, t.ThreadName, a.chat(t.ThreadKey))
	}
	for _, t := range news.LSMoveThreadToE2EECutoverFolder {
		a.run(`UPDATE glassenger_chats SET folder = 'e2ee_cutover' WHERE id = ? AND type NOT IN (15, 16)`, a.chat(t.ThreadKey))
	}
	a.run(moved)
	for _, s := range news.LSUpdateSelectiveSyncStateV2 {
		a.run(`UPDATE glassenger_chats SET sync_seq = ?, sync_at = max(sync_at, ?) WHERE id = ?`, s.ThreadQueueSequenceID, s.LastSelectiveSyncTimestampMs, s.ThreadKey)
	}
	for _, s := range news.LSUpdateSelectiveSyncState {
		a.run(`UPDATE glassenger_chats SET sync_at = ? WHERE id = ?`, s.LastSelectiveSyncTimestampMs, s.ThreadKey)
	}
	for _, s := range news.LSVerifyAndUpsertThreadQueueSequenceID {
		a.run(`UPDATE glassenger_chats SET sync_seq = max(sync_seq, ?) WHERE id = ?`, s.ThreadQueueSequenceID, s.ThreadKey)
	}
	for _, t := range news.LSMarkThreadRead {
		a.readUpTo(t.ThreadKey, t.LastReadWatermarkTimestampMs)
	}
	for _, t := range news.LSMarkThreadReadV2 {
		a.readUpTo(t.ThreadKey, t.LastReadWatermarkTimestampMs)
	}
	for _, t := range news.LSBumpThread {
		if t.BumpStatus == table.ACTIVITY_AND_READ || t.BumpStatus == table.ACTIVITY_AND_READ_2 {
			a.readUpTo(t.ThreadKey, t.LastReadWatermarkTimestampMs)
		}
	}
	for _, t := range news.LSUpdateThreadMuteSetting {
		a.run(`UPDATE glassenger_chats SET muted = ? WHERE id = ?`, t.MuteExpireTimeMS, a.chat(t.ThreadKey))
	}
	for _, t := range news.LSDeleteThread {
		if described[t.ThreadKey] { // it was only replaced
			continue
		}
		// The normal chat that an encrypted one came from has the same number, or leads to it, and may go.
		a.run(`DELETE FROM glassenger_chats WHERE id = ?1 AND (type NOT IN (15, 16) OR fb_key = ?2)`, a.chat(t.ThreadKey), t.ThreadKey)
	}
}

func (a *applier) messages(news *table.LSTable) {
	ranged := make(map[int64]bool)
	for _, r := range news.LSInsertNewMessageRange {
		ranged[r.ThreadKey] = true
	}
	for _, m := range news.LSUpsertMessage { // the library drops a page that comes without its range
		if !ranged[m.ThreadKey] {
			ranged[m.ThreadKey] = true
			news.LSInsertNewMessageRange = append(news.LSInsertNewMessageRange, &table.LSInsertNewMessageRange{ThreadKey: m.ThreadKey, HasMoreBefore: true})
		}
	}
	older, fresh := news.WrapMessages()
	for _, page := range older {
		a.hole(page.Range)
		for _, m := range page.Messages {
			a.message(m, true)
		}
	}
	for _, m := range fresh {
		a.message(m, false)
	}
	for _, m := range news.LSEditMessage { // it does not say in which chat
		var chat int64
		if a.err == nil && a.tx.QueryRow(`SELECT chat FROM glassenger_messages WHERE id = ?`, m.MessageID).Scan(&chat) == nil {
			a.changed[chat] = true
			a.run(`UPDATE glassenger_messages SET text = ?, changed = 1, edits = max(edits, ?) WHERE chat = ? AND id = ? AND kind <> ?`, m.Text, m.EditCount, chat, m.MessageID, kindUnsent)
		}
	}
	for _, m := range news.LSDeleteThenInsertMessage { // this is how somebody takes a message back
		if !m.IsUnsent {
			continue
		}
		a.erase(a.chat(m.ThreadKey), m.MessageId)
	}
	for _, m := range news.LSDeleteMessage {
		a.erase(a.chat(m.ThreadKey), m.MessageId)
	}
}

func (a *applier) erase(chat int64, id string) {
	if a.err == nil {
		a.gone = append(a.gone, partsOf(a.tx, chat, id)...)
		a.err = erase(a.tx, chat, id)
	}
}

// hole remembers where messages are missing between a page that comes now and what was stored before: after a longer break Facebook only
// tells the end of a chat. fillHole asks for the rest. It runs before the page is stored.
func (a *applier) hole(r *table.LSInsertNewMessageRange) {
	if r == nil || r.MinTimestampMs == 0 || a.err != nil {
		return
	}
	chat := a.chat(r.ThreadKey)
	var after, before, last int64
	if a.tx.QueryRow(`SELECT after, before FROM glassenger_holes WHERE chat = ?`, chat).Scan(&after, &before) == nil && r.MinTimestampMs < before && r.MaxTimestampMs > after {
		if !r.HasMoreBefore || r.MinTimestampMs <= after {
			a.run(`DELETE FROM glassenger_holes WHERE chat = ?`, chat)
		} else {
			a.run(`UPDATE glassenger_holes SET before = ?, id = ? WHERE chat = ?`, r.MinTimestampMs, r.MinMessageId, chat)
		}
		return
	}
	var known bool
	if a.err = a.tx.QueryRow(`SELECT EXISTS (SELECT 1 FROM glassenger_messages WHERE chat = ?1 AND id = ?2), coalesce((SELECT max(ts) FROM glassenger_messages WHERE chat = ?1 AND ts < ?3 AND id LIKE 'mid.%'), 0)`,
		chat, r.MinMessageId, r.MinTimestampMs).Scan(&known, &last); a.err == nil && r.HasMoreBefore && !known && last > 0 {
		a.run(`INSERT INTO glassenger_holes VALUES (?, ?, ?, ?) ON CONFLICT (chat) DO UPDATE SET before = excluded.before, id = excluded.id`, chat, last, r.MinTimestampMs, r.MinMessageId)
	}
}

func (a *applier) message(m *table.WrappedMessage, past bool) {
	if a.err != nil {
		return
	}
	chat := a.chat(m.ThreadKey)
	if a.err = ensureChat(a.tx, chat, table.UNKNOWN_THREAD_TYPE); a.err != nil {
		return
	}
	m.BlobAttachments = once(m.BlobAttachments)
	kind, text, url := describe(m)
	stored := message{
		Chat: chat, ID: m.MessageId, Sender: m.SenderId, TS: m.TimestampMs,
		Kind: kind, Text: text, URL: url, OTID: m.OfflineThreadingId, Past: past, aside: answeredOpen(m), marks: marksOf(m),
	}
	if m.ReplySourceTypeV2 <= table.ReplySourceTypeMessage || m.ReplySourceTypeV2 != table.ReplySourceTypeForward && strings.HasPrefix(m.ReplySourceId, "mid.") {
		stored.ReplyID = m.ReplySourceId
		if stored.about == "" {
			stored.ReplyText = m.ReplyMessageText // for when what is answered is not on the phone
			real, detour := sorted(m.ReplyMediaUrl, m.ReplyMediaUrlFallback)
			stored.ReplyURL = firstOf(real, detour)
		}
	}
	if stored.about != "" {
		stored.Link = stored.link
		if len(m.BlobAttachments)+len(m.Stickers) == 0 && m.StickerId == 0 {
			stored.Kind, stored.URL, stored.Text = kindText, "", firstOf(m.Text, "Answered a "+stored.about)
			kind, url = kindText, ""
		}
	}
	if len(m.XMAAttachments) > 0 && (kind == kindLink || kind == kindCall) {
		s := describeCard(m.XMAAttachments[0])
		stored.Link, stored.Width, stored.Height = s.link, s.width, s.height
	}
	if len(m.BlobAttachments) > 0 && !m.IsUnsent && !m.IsAdminMessage {
		stored.details = detailsOfBlob(m.BlobAttachments[0])
	}
	if asked(m) {
		stored.Kind, stored.Text, stored.URL, stored.Link, stored.Poll = kindPoll, m.PollQuestion, "", "", strconv.FormatInt(m.PollID, 10)
		kind, url, stored.Width, stored.Height = kindPoll, "", 0, 0
		for i, option := range m.PollOptions {
			a.option(m.PollID, option.OptionID, option.Text, int64(i+1))
		}
	} else if kind == kindSticker && m.StickerId > 0 {
		stored.Name = strconv.FormatInt(m.StickerId, 10) // by which it can be sent again
	}
	if url != "" && len(m.BlobAttachments) > 0 {
		stored.Width, stored.Height = m.BlobAttachments[0].PreviewWidth, m.BlobAttachments[0].PreviewHeight
	} else if url != "" && len(m.Stickers) > 0 {
		stored.Width, stored.Height = m.Stickers[0].PreviewWidth, m.Stickers[0].PreviewHeight
	}
	if m.IsUnsent {
		a.gone = append(a.gone, partsOf(a.tx, chat, m.MessageId)...)
	}
	lookedAtOnce(&stored, m, a.self)
	stored.mentionsJSON = openMentions(m)
	if stored.mentionsJSON == "" && m.SenderId == a.self && m.OfflineThreadingId != "" { // what was sent from here knows it
		_ = a.tx.QueryRow(`SELECT mentions FROM glassenger_messages WHERE chat = ? AND otid = ?`, chat, m.OfflineThreadingId).Scan(&stored.mentionsJSON)
	}
	if a.err = put(a.tx, a.self, stored); errors.Is(a.err, errNotTheirs) {
		a.err = nil // one strange message must not cost all the others of the table
		return
	}
	a.named(chat, m)
	if len(m.BlobAttachments) > 0 && a.err == nil { // what was stored of it before may have been more
		a.run(`DELETE FROM glassenger_messages WHERE chat = ?1 AND id > ?2 || '#' AND id < ?2 || '$' AND CAST(substr(id, length(?2) + 2) AS INTEGER) >= ?3`, chat, m.MessageId, len(m.BlobAttachments))
	}
	// Several pictures, videos or files in one message stand below each other.
	for i := 1; i < len(m.BlobAttachments) && !m.IsUnsent && !m.IsAdminMessage && a.err == nil; i++ {
		blob := m.BlobAttachments[i]
		more := message{
			Chat: chat, ID: m.MessageId + "#" + strconv.Itoa(i), Sender: m.SenderId, TS: m.TimestampMs,
			Kind: kindOfBlob(blob), URL: pictureOfBlob(blob), Width: blob.PreviewWidth, Height: blob.PreviewHeight, details: detailsOfBlob(blob), Past: past,
		}
		if more.Kind == kindFile {
			more.Text = blob.Filename
		}
		if more.Kind != kindPhoto || more.URL != "" {
			a.err = put(a.tx, a.self, more)
		}
	}
}

// once leaves out what Facebook names twice: a picture that is the latest message of a chat often comes as two equal attachments.
// The same picture sent twice on purpose has two numbers.
func once(all []*table.LSInsertBlobAttachment) []*table.LSInsertBlobAttachment {
	known := make(map[string]bool)
	kept := all[:0:0]
	for _, blob := range all {
		if blob.AttachmentType == table.AttachmentTypePowerUp { // how a message is shown with an effect, and no file
			continue
		}
		if blob.AttachmentFbid != "" && known[blob.AttachmentFbid] {
			continue
		}
		known[blob.AttachmentFbid] = true
		kept = append(kept, blob)
	}
	return kept
}
