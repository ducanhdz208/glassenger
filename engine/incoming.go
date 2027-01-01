package engine

import (
	"fmt"
	"slices"
	"strconv"
	"strings"

	"go.mau.fi/whatsmeow/proto/waArmadilloApplication"
	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"go.mau.fi/whatsmeow/types/events"

	"go.mau.fi/mautrix-meta/pkg/messagix/securehistory"
)

// What an encrypted message holds beyond its kind and its words. It comes the same way live and out of the backup.

// mostParts is how many pictures or contacts of one message are shown. Whoever sends them chooses how many there are.
const mostParts = 50

// read completes a message out of what arrived. files are newer addresses that came with the backup.
func (m *message) read(news *events.FBMessage, files []securehistory.ArchiveAttachment) {
	m.spoken = spokenText(said(news))
	m.readContacts(said(news))
	m.readPreview(said(news).GetExtendedTextMessage(), files)
	m.readCard(news.GetArmadillo().GetPayload().GetContent(), files)
	content, once := raven(news)
	if content == nil {
		return
	}
	found := openMedia(content, files)
	if found == nil {
		return // it stays a note that there is something to look at
	}
	m.Kind = kindPhoto
	if content.GetVideoMessage() != nil {
		m.Kind = kindVideo
	}
	if !once {
		m.Media = found
		return
	}
	found.Still, found.Poster = nil, nil // no small copy of it is kept either
	m.Once, m.secret = onceNew, &onceKey{media: *found}
	m.Width, m.Height, m.details = found.Width, found.Height, details{Duration: found.Duration, Size: found.Size, Mime: found.Mime}
}

// parts are the further rows of a message with several things in it. Their IDs are its own with a number behind, as those of several
// pictures in a normal chat, so that they go with it when it is taken back.
func (m message) parts() []message {
	rows := make([]message, len(m.more))
	width := len(strconv.Itoa(len(m.more))) // so that the tenth does not come before the second
	for i, part := range m.more {
		part.Chat, part.Sender, part.Past = m.Chat, m.Sender, m.Past
		part.ID = fmt.Sprintf("%s#%0*d", m.ID, width, i+1)
		part.TS += m.TS
		part.Forwarded, part.Expires, part.Lasting = m.Forwarded, m.Expires, m.Lasting
		rows[i] = part
	}
	return rows
}

// readContacts gives each of several contacts a row of its own, which can be called.
func (m *message) readContacts(content *waConsumerApplication.ConsumerApplication_Content) {
	words, links := contacts(content)
	if len(words) == 0 {
		return
	}
	m.Text, m.Link = words[0], links[0]
	for i := 1; i < len(words); i++ {
		m.more = append(m.more, message{Kind: kindContact, Text: words[i], Link: links[i]})
	}
}

// readPreview shows what a link in a message leads to, with the title, the words and the picture that its sender has put beside it. Where
// the message is nothing but the link, the card stands for it. Otherwise it stands above the words.
func (m *message) readPreview(said *waConsumerApplication.ConsumerApplication_ExtendedTextMessage, files []securehistory.ArchiveAttachment) {
	if said == nil {
		return
	}
	link := cleanLink(firstOf(said.GetCanonicalURL(), said.GetMatchedText()))
	title := twoLines(said.GetTitle(), said.GetDescription())
	picture := thumbnailOf(said, files)
	if link == "" || title == "" && picture == nil {
		return
	}
	card := message{Kind: kindLink, Text: firstOf(title, link), Link: link, Media: picture}
	if words := strings.TrimSpace(said.GetText().GetText()); words != "" && words != said.GetMatchedText() && words != said.GetCanonicalURL() {
		card.TS = -1 // a moment before the words
		m.more = append(m.more, card)
		return
	}
	m.Kind, m.Text, m.Link, m.Media, m.spoken = card.Kind, card.Text, card.Link, card.Media, nil
}

func thumbnailOf(said *waConsumerApplication.ConsumerApplication_ExtendedTextMessage, files []securehistory.ArchiveAttachment) *media {
	if said.GetThumbnail() == nil {
		return nil
	}
	picture, err := said.DecodeThumbnail()
	if err != nil {
		return nil
	}
	transport := picture.GetIntegral().GetTransport()
	whole := transport.GetIntegral()
	found := &media{Kind: mediaImage, Path: whole.GetDirectPath(), Key: whole.GetMediaKey(), SHA: whole.GetFileSHA256(), Enc: whole.GetFileEncSHA256(),
		Object: transport.GetAncillary().GetObjectID(), Width: int64(picture.GetAncillary().GetWidth()), Height: int64(picture.GetAncillary().GetHeight())}
	found.fresher(files)
	if found.Path != "" && len(found.Key) > 0 {
		return found
	}
	if small := transport.GetAncillary().GetThumbnail().GetJPEGThumbnail(); len(small) > 0 { // only a small one that came with it
		return &media{Kind: mediaFile, Still: small, Width: found.Width, Height: found.Height}
	}
	return nil
}

// readCard reads what only Messenger has: cards with their picture, several pictures in one message, and the big thumb.
func (m *message) readCard(content *waArmadilloApplication.Armadillo_Content, files []securehistory.ArchiveAttachment) {
	switch c := content.GetContent().(type) {
	case *waArmadilloApplication.Armadillo_Content_ExtendedContentMessage:
		if m.Kind != kindLink || answers[c.ExtendedContentMessage.GetTargetType()] != "" {
			return
		}
		if picture := previewOf(c.ExtendedContentMessage); picture != nil {
			picture.fresher(files)
			m.Media = picture
		}
	case *waArmadilloApplication.Armadillo_Content_ImageGalleryMessage_:
		for _, image := range c.ImageGalleryMessage.GetImages() {
			picture := openMedia(&waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_ImageMessage{
				ImageMessage: &waConsumerApplication.ConsumerApplication_ImageMessage{Image: image},
			}}, files)
			switch {
			case picture == nil || len(m.more) >= mostParts:
			case m.Media == nil:
				m.Kind, m.Text, m.Media = kindPhoto, "", picture
			default:
				m.more = append(m.more, message{Kind: kindPhoto, Media: picture})
			}
		}
	case *waArmadilloApplication.Armadillo_Content_ScreenshotAction_:
		m.screen = 1
		if c.ScreenshotAction.GetScreenshotType() == waArmadilloApplication.Armadillo_Content_ScreenshotAction_SCREEN_RECORDING {
			m.screen = 2
		}
	case *waArmadilloApplication.Armadillo_Content_CommonSticker_: // Messenger's thumb, in three sizes
		m.Kind, m.Text = kindText, "👍"
		m.Big = int(min(max(c.CommonSticker.GetStickerType(), 1), 3))
	}
}

// raven is the picture or video of a message that is meant to be looked at: one time, or once more, or kept in the chat. It comes in two
// shapes, that of WhatsApp and that of Messenger.
func raven(news *events.FBMessage) (content *waConsumerApplication.ConsumerApplication_Content, once bool) {
	var picture, video *waCommon.SubProtocol
	once = true
	if wrapped := said(news).GetViewOnceMessage(); wrapped != nil {
		if image := wrapped.GetImageMessage(); image != nil {
			return &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_ImageMessage{ImageMessage: image}}, true
		}
		if film := wrapped.GetVideoMessage(); film != nil {
			return &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_VideoMessage{VideoMessage: film}}, true
		}
		return nil, false
	}
	armadillo := news.GetArmadillo().GetPayload().GetContent()
	message := armadillo.GetRavenMessage()
	if message == nil {
		message = armadillo.GetRavenMessageMsgr()
	}
	if message == nil {
		return nil, false
	}
	picture, video, once = message.GetImageMessage(), message.GetVideoMessage(), message.GetEphemeralType() != waArmadilloApplication.Armadillo_Content_RavenMessage_KEEP_IN_CHAT
	if picture != nil {
		return &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_ImageMessage{
			ImageMessage: &waConsumerApplication.ConsumerApplication_ImageMessage{Image: picture},
		}}, once
	}
	if video != nil {
		return &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_VideoMessage{
			VideoMessage: &waConsumerApplication.ConsumerApplication_VideoMessage{Video: video},
		}}, once
	}
	return nil, false
}

// sawIt notes out of the backup who has looked at what may be looked at once.
func (m *message) sawIt(change *events.FBMessage, who int64) {
	notif := change.GetArmadillo().GetPayload().GetContent().GetRavenActionNotifMessage()
	if notif != nil && notif.GetActionType() == waArmadilloApplication.Armadillo_Content_RavenActionNotifMessage_PLAYED && who != m.Sender {
		m.seenBy = append(m.seenBy, who)
	}
}

// complete adds what only the engine knows about a message: names, and whose it is.
func (e *Engine) complete(m *message) {
	if m.Edited > 0 && m.Kind == kindLink && m.spoken != nil { // the card was made of words that have been changed since
		m.Kind, m.Link, m.Media = kindText, "", nil
	}
	e.name(m)
	if m.theme != nil {
		e.nameTheme(m)
	}
	self := e.store.self.Load()
	switch m.screen {
	case 1:
		m.Text = fmt.Sprintf("%s took a screenshot", e.calledHere(m.Chat, m.Sender))
	case 2:
		m.Text = fmt.Sprintf("%s recorded the screen", e.calledHere(m.Chat, m.Sender))
	}
	if m.Once == 0 {
		return
	}
	if m.Sender == self { // who has sent it can't look at it, as in Messenger
		m.secret = nil
	}
	if slices.Contains(m.seenBy, self) || m.Sender == self && len(m.seenBy) > 0 {
		m.Once, m.secret = onceSeen, nil
	}
}

// spokenText is the part of a message in which somebody can be named.
func spokenText(content *waConsumerApplication.ConsumerApplication_Content) *waCommon.MessageText {
	switch c := content.GetContent().(type) {
	case *waConsumerApplication.ConsumerApplication_Content_MessageText:
		return c.MessageText
	case *waConsumerApplication.ConsumerApplication_Content_ExtendedTextMessage:
		return c.ExtendedTextMessage.GetText()
	case *waConsumerApplication.ConsumerApplication_Content_ImageMessage:
		return c.ImageMessage.GetCaption()
	case *waConsumerApplication.ConsumerApplication_Content_VideoMessage:
		return c.VideoMessage.GetCaption()
	}
	return nil
}

// name puts the names of people in the place of their addresses, and notes whether the person is among them.
func (e *Engine) name(m *message) {
	if m.spoken == nil {
		return
	}
	words, named, silent := e.heard(m.Chat, m.Text, m.spoken)
	m.Text, m.mentionsJSON = words, writeMentions(named)
	if silent || m.Sender == e.store.self.Load() {
		return
	}
	m.namesMe = mentionsIn(e.store.self.Load(), m.spoken.GetMentionedJID())
	for _, one := range named {
		m.namesMe = m.namesMe || number(one.ID) == e.store.self.Load()
	}
	for _, command := range m.spoken.GetCommands() {
		m.namesMe = m.namesMe || command.GetCommandType() == waCommon.Command_EVERYONE
	}
}
