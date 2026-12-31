package engine

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"strconv"
	"time"

	"go.mau.fi/util/exhttp"
	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/store"
	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// The encrypted chats have a connection of their own, for which the phone counts as a device
// with its own keys. Facebook knows it by a small number.

func (e *Engine) device(ctx context.Context) *store.Device {
	known, err := strconv.ParseUint(e.store.note("device"), 10, 16)
	if err != nil || e.store.self.Load() == 0 {
		return nil
	}
	device, err := e.devices.GetDevice(ctx, waTypes.JID{
		User: strconv.FormatInt(e.store.self.Load(), 10), Device: uint16(known), Server: waTypes.MessengerServer,
	})
	if err != nil {
		e.log.Err(err).Msg("Could not read the device keys")
	}
	return device
}

func (e *Engine) connectSecret(ctx context.Context, client *messagix.Client) {
	if err := e.trySecret(ctx, client); err != nil && ctx.Err() == nil {
		e.log.Err(err).Msg("No encrypted chats")
		e.setState(func(s *status) { s.Encrypted, s.Trouble = false, plain(err) })
	}
}

// trySecret makes the encrypted line, unless there is one. Several things ask for it at the same moment. When two of them got one, Facebook
// ended the first, and both had taken from the same keys: messages came late or could not be read.
func (e *Engine) trySecret(ctx context.Context, client *messagix.Client) error {
	e.joining.Lock()
	defer e.joining.Unlock()
	e.lock.Lock()
	needless := e.secret != nil || e.barred || ctx.Err() != nil || e.client != client
	e.lock.Unlock()
	if needless {
		return nil
	}
	if e.makeLine != nil {
		secret := e.makeLine()
		e.lock.Lock()
		e.secret = secret
		e.lock.Unlock()
		return nil
	}
	device := e.device(ctx)
	if device == nil {
		e.lock.Lock()
		again := e.newDevice
		e.newDevice = true
		e.lock.Unlock()
		if again {
			return fmt.Errorf("Facebook does not accept this phone for encrypted chats")
		}
		device = e.devices.NewDevice()
		client.SetDevice(device)
		if err := client.RegisterE2EE(ctx, e.store.self.Load()); err != nil {
			if exhttp.IsNetworkError(err) { // Facebook has not heard of it
				e.lock.Lock()
				e.newDevice = false
				e.lock.Unlock()
			}
			return fmt.Errorf("could not register for encrypted chats: %w", err)
		}
		// Facebook may give out the number of a former device again, whose keys are no good any more.
		if old, err := e.devices.GetDevice(ctx, *device.ID); err != nil {
			return err
		} else if old != nil {
			if err = e.devices.DeleteDevice(ctx, old); err != nil {
				return err
			}
		}
		if err := device.Save(ctx); err != nil {
			return err
		}
		if err := e.store.setNote("device", strconv.Itoa(int(device.ID.Device))); err != nil {
			return err
		}
	} else {
		client.SetDevice(device)
	}
	secret, err := client.PrepareE2EEClient()
	if err != nil {
		return err
	}
	secret.SetMediaHTTPClient(carrier)
	// A message counts as delivered only once it is stored, because it is never sent again.
	secret.SynchronousAck = true
	secret.EnableDecryptedEventBuffer = true
	secret.AddEventHandlerWithSuccessStatus(func(event any) (done bool) {
		done = false
		e.guard("encrypted event", func() { done = e.handleSecret(ctx, client, secret, event) })
		return
	})
	e.lock.Lock()
	if ctx.Err() != nil {
		e.lock.Unlock()
		return ctx.Err()
	}
	e.secret = secret
	e.lock.Unlock()
	if err = secret.Connect(); err != nil { // no trouble with the network, that is tried again by the library
		e.lock.Lock()
		if e.secret == secret {
			e.secret = nil
		}
		e.lock.Unlock()
		secret.Disconnect()
		go e.guard("secret reconnect", func() { e.reconnectSecret(ctx, client, nil) })
	}
	return err
}

// current is false for a line that was replaced by another one. What it still has to say about itself is of no interest.
func (e *Engine) current(secret *whatsmeow.Client) bool {
	e.lock.Lock()
	defer e.lock.Unlock()
	return e.secret == secret
}

func (e *Engine) handleSecret(ctx context.Context, client *messagix.Client, secret *whatsmeow.Client, event any) bool {
	switch news := event.(type) {
	case *events.FBMessage:
		return e.takeSecret(news)
	case *events.FBCallEvent:
		return e.takeCall(news)
	case *events.GroupInfo:
		e.secretGroupNews(news)
	case *events.IdentityChange:
		e.newKey(news)
	case *events.ChatPresence, *events.Receipt:
		e.secretPresence(event)
	case *events.UndecryptableMessage:
		if news.DecryptFailMode == events.DecryptFailHide {
			return true
		}
		return e.keep(news.Info, message{ID: news.Info.ID, Kind: kindLocked})
	case *events.Connected:
		if !e.current(secret) {
			return true
		}
		e.lock.Lock()
		first := e.secretSince.IsZero()
		e.secretSince = time.Now()
		e.lock.Unlock()
		e.setState(func(s *status) { s.Encrypted, s.Trouble = true, "" })
		e.greetLater(ctx, secret)
		if !first { // it was only gone for a moment
			return true
		}
		go e.guard("history", func() {
			e.findSecretGroups(ctx, secret)
			e.lookForHistory(ctx, client)
		})
	case *events.Disconnected:
		if e.current(secret) {
			e.setState(func(s *status) { s.Encrypted = false })
		}
	case *events.CATRefreshError:
		if !e.current(secret) {
			return true
		}
		e.log.Err(news.Error).Msg("Encrypted connection token expired, reconnecting")
		e.setState(func(s *status) { s.Encrypted = false })
		go e.guard("secret reconnect", func() { e.reconnectSecret(ctx, client, secret) })
	case events.PermanentDisconnect:
		if !e.current(secret) {
			return true
		}
		reason := news.PermanentDisconnectDescription()
		e.setState(func(s *status) { s.Encrypted, s.Trouble = false, reason })
		switch p := news.(type) {
		case *events.LoggedOut:
			go e.guard("encryption", func() { e.renewDevice(ctx, client) })
		case *events.StreamReplaced: // Facebook saw another line with the same keys, which can only have been an older one of this phone
			go e.guard("secret reconnect", func() { e.reconnectSecret(ctx, client, secret) })
		case *events.TemporaryBan, *events.ClientOutdated:
			e.bar()
		case *events.ConnectFailure:
			if p.Reason == events.ConnectFailureNotFound || p.Reason == events.ConnectFailureClientUnknown {
				go e.guard("encryption", func() { e.renewDevice(ctx, client) })
			} else {
				go e.guard("secret reconnect", func() { e.reconnectSecret(ctx, client, secret) })
			}
		}
	}
	return true
}

// bar leaves the encrypted line closed until the next start.
func (e *Engine) bar() {
	e.lock.Lock()
	e.barred = true
	e.lock.Unlock()
}

// reconnectSecret makes a new encrypted line after Facebook has closed the old one, and waits longer each time.
func (e *Engine) reconnectSecret(ctx context.Context, client *messagix.Client, old *whatsmeow.Client) {
	e.lock.Lock()
	if e.client != client || ctx.Err() != nil || e.secret != old {
		e.lock.Unlock()
		return
	}
	wait := e.nextPause(time.Now())
	e.secret = nil
	e.lock.Unlock()
	old.Disconnect()
	e.log.Info().Msg("The encrypted line is made again in " + wait.String())
	pause(ctx, wait)
	e.connectSecret(ctx, client)
}

// nextPause tells how long to wait before the encrypted line is made again. The lock is held.
func (e *Engine) nextPause(now time.Time) time.Duration {
	if !e.secretSince.IsZero() && now.Sub(e.secretSince) > steady {
		e.secretTries = 0
	}
	e.secretTries = min(e.secretTries+1, len(secretPauses))
	return secretPauses[e.secretTries-1]
}

// renewDevice registers the phone again, once, after Facebook removed it from the encrypted chats.
func (e *Engine) renewDevice(ctx context.Context, client *messagix.Client) {
	e.lock.Lock()
	secret, again := e.secret, e.newDevice
	e.secret = nil
	e.lock.Unlock()
	secret.Disconnect()
	if again {
		e.bar()
	}
	if again || ctx.Err() != nil {
		return
	}
	if err := e.store.setNote("device", ""); err == nil {
		e.connectSecret(ctx, client)
	}
}

func (e *Engine) takeSecret(news *events.FBMessage) bool {
	e.whereItWent(news)
	payload := news.GetConsumerApplication().GetPayload()
	chatID, sender, at := chatOf(news.Info), number(news.Info.Sender.User), news.Info.Timestamp.UnixMilli()
	if revoked := payload.GetApplicationData().GetRevoke().GetKey().GetID(); revoked != "" {
		var err error
		done := e.alter(news.Info, func(tx *sql.Tx) error {
			err = takeBack(tx, chatID, revoked, sender, at)
			return err
		})
		if done && err == nil {
			e.forgetFiles([]place{{chatID, revoked}})
		}
		return done
	}
	if edit := payload.GetContent().GetEditMessage(); edit != nil {
		words, named, _ := e.heard(chatID, edit.GetMessage().GetText(), edit.GetMessage())
		id, when := edit.GetKey().GetID(), editedAt(edit, at)
		return e.alter(news.Info, func(tx *sql.Tx) error {
			if err := rewrite(tx, chatID, id, sender, words, when); err != nil {
				return err
			}
			_, err := tx.Exec(`UPDATE glassenger_messages SET mentions = ? WHERE chat = ? AND id = ? AND sender = ? AND text = ?`, writeMentions(named), chatID, id, sender, words)
			return err
		})
	}
	if notif := news.GetArmadillo().GetPayload().GetContent().GetRavenActionNotifMessage(); notif != nil {
		return e.looked(news.Info, chatID, sender, notif)
	}
	if read := news.GetArmadillo().GetPayload().GetApplicationData().GetMetadataSync(); read != nil {
		return e.readElsewhere(news.Info, read)
	}
	if r := payload.GetContent().GetReactionMessage(); r != nil {
		e.writing.Lock()
		err := e.store.writeForGood(func(tx *sql.Tx) error {
			return react(tx, chatID, r.GetKey().GetID(), sender, r.GetText(), at)
		})
		e.writing.Unlock()
		return e.told(news.Info, err)
	}
	setting := news.FBApplication.GetMetadata().GetChatEphemeralSetting()
	if seconds, changed := e.hearTimer(chatID, at, setting); changed && news.Message == nil {
		return e.keep(news.Info, message{ID: news.Info.ID, Kind: kindInfo, Text: e.calledHere(chatID, sender) + " " + timerWords(seconds)})
	}
	kind, text, isMessage := describeSecret(news)
	if !isMessage {
		return true
	}
	e.noteAnatomy(news)
	content := said(news)
	var replyID string
	if qm := news.FBApplication.GetMetadata().GetQuotedMessage(); qm != nil {
		replyID = qm.GetStanzaID()
	}
	m := message{Chat: chatID, Sender: sender, ID: news.Info.ID, Kind: kind, Text: text, Link: linkOf(news), ReplyID: replyID, Media: openMedia(content, nil), aside: answeredSecret(news),
		marks: secretMarks(news, at), choices: choicesOf(content)}
	m.read(news, nil)
	e.complete(&m)
	return e.keep(news.Info, m)
}

// whereItWent puts a message that was sent from another device of the person into the chat that it was sent to. Such a message comes from
// their own account and names that chat itself. Whoever else names a chat wants their words to stand where they were not said.
func (e *Engine) whereItWent(news *events.FBMessage) {
	named := news.Transport.GetProtocol().GetIntegral().GetDSM().GetDestinationJID()
	if named == "" || !news.Info.IsFromMe || number(news.Info.Sender.User) != e.store.self.Load() {
		return
	}
	if to, err := waTypes.ParseJID(named); err == nil && number(to.User) != 0 && number(news.Info.Chat.User) != number(to.User) {
		news.Info.Chat = to
	}
}

// describeSecret sums up an encrypted message. The last value is false for housekeeping and reactions.
func describeSecret(news *events.FBMessage) (kind, text string, isMessage bool) {
	if content := said(news); content != nil {
		return describeEncrypted(content)
	}
	s, isMessage := describeArmadillo(news.GetArmadillo().GetPayload().GetContent())
	return s.kind, s.text, isMessage
}

func (e *Engine) keep(info waTypes.MessageInfo, m message) bool {
	m.encrypted = true
	m.Chat = chatOf(info)
	m.Sender = number(info.Sender.User)
	m.TS = info.Timestamp.UnixMilli()
	kind := table.ENCRYPTED_OVER_WA_ONE_TO_ONE
	if info.Chat.Server == waTypes.GroupServer {
		kind = table.ENCRYPTED_OVER_WA_GROUP
	}
	e.writing.Lock()
	err := e.store.putForGood(m, kind)
	e.writing.Unlock()
	if m.Sender != e.store.self.Load() {
		e.pace.came(info.Timestamp)
		e.tellTyping(m.Chat, m.Sender, false, false) // they have said it
	}
	if m.Expires > 0 {
		go e.guard("disappearing", e.vanish)
	}
	if err == nil {
		e.fetchAhead(m)
		for _, part := range m.parts() {
			e.fetchAhead(part)
		}
	}
	return e.told(info, err)
}

func (e *Engine) told(info waTypes.MessageInfo, err error) bool {
	if errors.Is(err, errNotTheirs) {
		e.log.Warn().Msg("Somebody wanted to change a message of somebody else")
		return true
	} else if err != nil {
		e.log.Err(err).Msg("Could not store an encrypted message")
		return false
	}
	e.listener.Changed("messages", info.Chat.User)
	e.listener.Changed("chats", "")
	return true
}

func chatOf(info waTypes.MessageInfo) int64 { return number(info.Chat.User) }

// newKey says in the chat with somebody that the key of their encryption is another one, as after a new phone. It is told for each of
// their devices, and said once.
func (e *Engine) newKey(news *events.IdentityChange) {
	person := number(news.JID.User)
	self := e.store.self.Load()
	if person == 0 || person == self || news.JID.Server != waTypes.MessengerServer {
		return
	}
	var there bool
	if e.store.db.QueryRow(`SELECT EXISTS (SELECT 1 FROM glassenger_chats WHERE id = ? AND type = ? AND activity > 0)`, person, int64(table.ENCRYPTED_OVER_WA_ONE_TO_ONE)).Scan(&there) != nil || !there {
		return
	}
	now := time.Now().UnixMilli()
	words := fmt.Sprintf("%s's encryption key changed", e.calledHere(person, person))
	e.writing.Lock()
	defer e.writing.Unlock()
	var said bool
	if e.store.db.QueryRow(`SELECT EXISTS (SELECT 1 FROM glassenger_messages WHERE chat = ?1 AND id LIKE 'key:%' AND ts > ?2)
		OR coalesce((SELECT text = ?3 AND kind = ?4 FROM glassenger_messages WHERE chat = ?1 ORDER BY ts DESC, id DESC LIMIT 1), 0)`,
		person, now-int64(time.Hour/time.Millisecond), words, kindInfo).Scan(&said) != nil || said {
		return
	}
	// It is no news to be told of: the chat does not count as unread for it.
	m := message{Chat: person, ID: "key:" + strconv.FormatInt(now, 10), Sender: person, TS: now, Kind: kindInfo, Text: words, Past: true}
	if err := e.store.putMessage(m, table.ENCRYPTED_OVER_WA_ONE_TO_ONE); err != nil {
		e.log.Err(err).Msg("Could not note a new key")
		return
	}
	e.listener.Changed("messages", strconv.FormatInt(person, 10))
	e.listener.Changed("chats", "")
}
