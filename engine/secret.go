package engine

import (
	"context"
	"database/sql"
	"fmt"
	"strconv"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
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
	if err != nil || e.store.self == 0 {
		return nil
	}
	device, err := e.devices.GetDevice(ctx, waTypes.JID{
		User: strconv.FormatInt(e.store.self, 10), Device: uint16(known), Server: waTypes.MessengerServer,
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

func (e *Engine) trySecret(ctx context.Context, client *messagix.Client) error {
	if _, running := e.clients(); running != nil {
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
		if err := client.RegisterE2EE(ctx, e.store.self); err != nil {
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
	return secret.Connect()
}

func (e *Engine) handleSecret(ctx context.Context, client *messagix.Client, secret *whatsmeow.Client, event any) bool {
	switch news := event.(type) {
	case *events.FBMessage:
		return e.takeSecret(news)
	case *events.FBCallEvent:
		return e.takeCall(news)
	case *events.ChatPresence, *events.Receipt:
		e.secretPresence(event)
	case *events.UndecryptableMessage:
		if news.DecryptFailMode == events.DecryptFailHide {
			return true
		}
		return e.keep(news.Info, message{ID: news.Info.ID, Kind: kindLocked})
	case *events.Connected:
		e.setState(func(s *status) { s.Encrypted, s.Trouble = true, "" })
		go e.guard("presence", func() { e.greet(ctx, secret) })
		go e.guard("history", func() {
			e.findSecretGroups(ctx, secret)
			e.lookForHistory(ctx, client)
		})
	case *events.Disconnected:
		e.setState(func(s *status) { s.Encrypted = false })
	case events.PermanentDisconnect:
		reason := news.PermanentDisconnectDescription()
		e.setState(func(s *status) { s.Encrypted, s.Trouble = false, reason })
		if _, gone := news.(*events.LoggedOut); gone {
			go e.guard("encryption", func() { e.renewDevice(ctx, client) })
		}
	}
	return true
}

// renewDevice registers the phone again, once, after Facebook removed it from the encrypted chats.
func (e *Engine) renewDevice(ctx context.Context, client *messagix.Client) {
	e.lock.Lock()
	secret, again := e.secret, e.newDevice
	e.secret = nil
	e.lock.Unlock()
	secret.Disconnect()
	if again || ctx.Err() != nil {
		return
	}
	if err := e.store.setNote("device", ""); err == nil {
		e.connectSecret(ctx, client)
	}
}

func (e *Engine) takeSecret(news *events.FBMessage) bool {
	payload := news.GetConsumerApplication().GetPayload()
	if revoked := payload.GetApplicationData().GetRevoke().GetKey().GetID(); revoked != "" {
		_, _ = e.store.db.Exec(`DELETE FROM orbit_media WHERE chat = ? AND id = ?`, chatOf(news.Info), revoked)
		return e.change(news.Info, `UPDATE orbit_messages SET kind = ?, text = '', url = '' WHERE chat = ? AND id = ?`, kindUnsent, chatOf(news.Info), revoked)
	}
	if edit := payload.GetContent().GetEditMessage(); edit != nil {
		// No server looks into an encrypted chat, so it is checked here that nobody changes the words of somebody else.
		return e.change(news.Info, `UPDATE orbit_messages SET text = ? WHERE chat = ? AND id = ? AND sender = ?`, edit.GetMessage().GetText(), chatOf(news.Info), edit.GetKey().GetID(), number(news.Info.Sender.User))
	}
	if r := payload.GetContent().GetReactionMessage(); r != nil {
		e.writing.Lock()
		err := e.store.write(func(tx *sql.Tx) error {
			return react(tx, chatOf(news.Info), r.GetKey().GetID(), number(news.Info.Sender.User), r.GetText(), news.Info.Timestamp.UnixMilli())
		})
		e.writing.Unlock()
		return e.told(news.Info, err)
	}
	kind, text, isMessage := describeSecret(news)
	if !isMessage {
		return true
	}
	chatID := chatOf(news.Info)
	if jids := secretMentionedJIDs(payload.GetContent()); len(jids) > 0 {
		text = e.resolveSecretMentions(chatID, text, jids)
	}
	var replyID string
	if qm := news.FBApplication.GetMetadata().GetQuotedMessage(); qm != nil {
		replyID = qm.GetStanzaID()
	}
	return e.keep(news.Info, message{ID: news.Info.ID, Kind: kind, Text: text, Quote: quoteOf(news), Link: linkOf(news), ReplyID: replyID, Media: openMedia(payload.GetContent(), nil)})
}

func secretMentionedJIDs(content *waConsumerApplication.ConsumerApplication_Content) []string {
	if content == nil {
		return nil
	}
	switch c := content.GetContent().(type) {
	case *waConsumerApplication.ConsumerApplication_Content_MessageText:
		return c.MessageText.GetMentionedJID()
	case *waConsumerApplication.ConsumerApplication_Content_ExtendedTextMessage:
		return c.ExtendedTextMessage.GetText().GetMentionedJID()
	}
	return nil
}

// describeSecret sums up an encrypted message. The last value is false for housekeeping and reactions.
func describeSecret(news *events.FBMessage) (kind, text string, isMessage bool) {
	content := news.GetConsumerApplication().GetPayload().GetContent()
	if content != nil {
		return describeEncrypted(content)
	}
	s, isMessage := describeArmadillo(news.GetArmadillo().GetPayload().GetContent())
	return s.kind, s.text, isMessage
}

// quoteOf is the note that a message answers.
func quoteOf(news *events.FBMessage) string {
	return news.GetArmadillo().GetPayload().GetContent().GetNoteReplyMessage().GetNoteText().GetText()
}

func (e *Engine) keep(info waTypes.MessageInfo, m message) bool {
	m.Chat = chatOf(info)
	m.Sender = number(info.Sender.User)
	m.TS = info.Timestamp.UnixMilli()
	kind := table.ENCRYPTED_OVER_WA_ONE_TO_ONE
	if info.Chat.Server == waTypes.GroupServer {
		kind = table.ENCRYPTED_OVER_WA_GROUP
	}
	e.writing.Lock()
	err := e.store.putMessage(m, kind)
	e.writing.Unlock()
	return e.told(info, err)
}

func (e *Engine) change(info waTypes.MessageInfo, query string, args ...any) bool {
	e.writing.Lock()
	_, err := e.store.db.Exec(query, args...)
	e.writing.Unlock()
	return e.told(info, err)
}

func (e *Engine) told(info waTypes.MessageInfo, err error) bool {
	if err != nil {
		e.log.Err(err).Msg("Could not store an encrypted message")
		return false
	}
	e.listener.Changed("messages", info.Chat.User)
	e.listener.Changed("chats", "")
	return true
}

func chatOf(info waTypes.MessageInfo) int64 { return number(info.Chat.User) }
