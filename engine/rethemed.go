package engine

import (
	"context"
	"database/sql"
	"strconv"
	"time"

	"go.mau.fi/whatsmeow/proto/waArmadilloBackupMessage"
	"go.mau.fi/whatsmeow/proto/waArmadilloMiTransportAdminMessage"
	"google.golang.org/protobuf/proto"
)

// What is said in a chat when somebody gives it another theme. In a normal chat Facebook says it itself. Of an encrypted one it only tells
// the theme, and who chose it stands in the encrypted backup. So Glassenger writes a line of its own at once, which makes room for the one
// of the backup as soon as that is there.

const (
	themeLine = "theme:"      // the IDs of all such lines
	themeHere = "theme:here:" // of those that Glassenger wrote itself
)

// rethemed is a chat that wears something else now.
type rethemed struct{ chat, theme int64 }

// sameTheme knows that the usual theme has a number and is also what a chat without any has.
func sameTheme(a, b int64) bool {
	usual := func(id int64) bool { return id == 0 || id == classicTheme }
	return a == b || usual(a) && usual(b)
}

func changedTo(theme string) string {
	if theme == "" {
		return " changed the theme"
	}
	return " changed the theme to " + theme
}

// themeNews follows up what was told of chats with another theme: how it looks, and a line in the chat.
func (e *Engine) themeNews(all []rethemed) {
	if len(all) == 0 {
		return
	}
	follow := func() {
		for _, one := range all {
			e.log.Info().Msg("A chat has another theme now, as Messenger told")
			if client, _ := e.clients(); client != nil {
				ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 40*time.Second)
				_ = e.fetchThemes(ctx, client, one.theme)
				cancel()
			}
			e.sayTheme(one.chat, one.theme, 0)
		}
	}
	if client, _ := e.clients(); client == nil { // there is nothing to wait for
		follow()
		return
	}
	go e.guard("theme news", follow)
}

// sayTheme writes into an encrypted chat that it has another theme. Nobody tells who chose it, unless it was done here: then who is oneself.
func (e *Engine) sayTheme(chat, theme, who int64) {
	kind, _ := e.store.chatType(chat)
	if !kind.IsWhatsApp() {
		return
	}
	t, _, _ := e.store.theme(theme)
	name := t.Name
	if name == "" && sameTheme(theme, 0) {
		name = "Classic"
	}
	words := "The theme was changed"
	if name != "" {
		words += " to " + name
	}
	if who != 0 {
		words = e.calledHere(chat, who) + changedTo(name)
	}
	now := time.Now().UnixMilli()
	e.writing.Lock()
	defer e.writing.Unlock()
	var said bool
	// Said already: by the backup, which may be faster, or in Facebook's own words a moment ago.
	if e.store.db.QueryRow(`SELECT coalesce((SELECT substr(text, -length(?2)) = ?2 FROM glassenger_messages WHERE chat = ?1 AND id LIKE 'theme:%' ORDER BY ts DESC LIMIT 1), 0)
		OR EXISTS (SELECT 1 FROM glassenger_messages WHERE chat = ?1 AND kind = ?3 AND id LIKE 'mid.%' AND ts > ?4 AND instr(text, ?2) > 0)`,
		chat, firstOf(name, words), kindInfo, now-120000).Scan(&said) != nil || said {
		return
	}
	// As with a new key, the chat does not count as unread for it.
	m := message{Chat: chat, ID: themeHere + strconv.FormatInt(now, 10), Sender: firstNumber(who, e.store.self.Load()), TS: now, Kind: kindInfo, Text: words, Past: true}
	if err := e.store.putMessage(m, kind); err != nil {
		e.log.Err(err).Msg("Could not note a new theme")
		return
	}
	e.listener.Changed("messages", strconv.FormatInt(chat, 10))
	e.listener.Changed("chats", "")
}

func firstNumber(a, b int64) int64 {
	if a != 0 {
		return a
	}
	return b
}

// themeChosen is what the backup knows of somebody who has chosen a theme. Older entries only have its name.
type themeChosen struct {
	id   int64
	name string
}

func themeArchived(entry *waArmadilloBackupMessage.BackupMessage) *themeChosen {
	var told waArmadilloMiTransportAdminMessage.MiTransportAdminMessage
	packed := entry.GetMiTransportAdminMessage().GetPayload()
	if len(packed) == 0 || proto.Unmarshal(packed, &told) != nil {
		return nil
	}
	if c := told.GetXmatThemeColor(); c != nil {
		return &themeChosen{id: number(c.GetThemeID()), name: firstOf(c.GetThemeNameWithSubtitle(), c.GetAccessibilityLabel())}
	}
	if c := told.GetChatThemeChanged(); c != nil {
		return &themeChosen{name: c.GetThemeName()}
	}
	return nil
}

// nameTheme finds the number to a name and the other way round, and puts it into words.
func (e *Engine) nameTheme(m *message) {
	if m.theme.id == 0 && m.theme.name != "" {
		all, _ := e.store.themes()
		for _, t := range all {
			if t.Name == m.theme.name {
				m.theme.id = number(t.ID)
				break
			}
		}
	}
	if t, _, known := e.store.theme(m.theme.id); known && t.Name != "" {
		m.theme.name = t.Name
	}
	m.Text = e.calledHere(m.Chat, m.Sender) + changedTo(m.theme.name)
}

// wearArchived gives a chat the theme that the backup names, if nobody has told a later one, and takes out the line that stood in for m.
func wearArchived(tx *sql.Tx, m message) error {
	if _, err := tx.Exec(`DELETE FROM glassenger_messages WHERE chat = ?1 AND id LIKE 'theme:here:%' AND ts >= ?2 - 60000
		AND (?3 = '' OR substr(text, -length(?3)) = ?3 OR text = 'The theme was changed')`, m.Chat, m.TS, m.theme.name); err != nil || m.theme.id == 0 {
		return err
	}
	_, err := tx.Exec(`UPDATE glassenger_chats SET theme = ?1, theme_by = ?2, theme_at = ?3 WHERE id = ?4 AND theme_at < ?3`, m.theme.id, toldByItself, m.TS, m.Chat)
	return err
}
