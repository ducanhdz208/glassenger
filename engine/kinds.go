package engine

import (
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// The kinds of messages that Orbit tells apart. Those it can't show yet appear by their name.
const (
	kindText    = "Text"
	kindPhoto   = "Photo"
	kindVideo   = "Video"
	kindVoice   = "Voice message"
	kindFile    = "File"
	kindSticker = "Sticker"
	kindLink    = "Link"
	kindInfo    = "Info" // "Mai named the group", not said by anybody
	kindUnsent  = "Unsent message"
	kindOther   = "Message Orbit can't show yet"
	kindLocked  = "Message that could not be decrypted"
)

// describe sums up a normal, not encrypted message.
func describe(m *table.WrappedMessage) (kind, text, url string) {
	switch {
	case m.IsUnsent:
		return kindUnsent, "", ""
	case m.IsAdminMessage:
		return kindInfo, m.Text, ""
	case len(m.BlobAttachments) > 0:
		blob := m.BlobAttachments[0]
		switch blob.AttachmentType {
		case table.AttachmentTypeImage, table.AttachmentTypeAnimatedImage:
			return kindPhoto, m.Text, firstOf(blob.PreviewUrl, blob.PlayableUrl)
		case table.AttachmentTypeVideo:
			return kindVideo, m.Text, blob.PreviewUrl
		case table.AttachmentTypeAudio:
			return kindVoice, m.Text, ""
		}
		return kindFile, firstOf(m.Text, blob.Filename), ""
	case len(m.Stickers) > 0:
		return kindSticker, m.Text, firstOf(m.Stickers[0].PreviewUrl, m.Stickers[0].ImageUrl, m.Stickers[0].PlayableUrl)
	case m.StickerId != 0:
		return kindSticker, m.Text, ""
	case m.Text != "":
		return kindText, m.Text, ""
	case len(m.XMAAttachments) > 0:
		return kindLink, m.XMAAttachments[0].TitleText, ""
	}
	return kindOther, "", ""
}

// describeEncrypted sums up the content of an encrypted message. The last value is false for
// things that are no messages of their own, such as reactions.
func describeEncrypted(content *waConsumerApplication.ConsumerApplication_Content) (kind, text string, isMessage bool) {
	switch c := content.GetContent().(type) {
	case *waConsumerApplication.ConsumerApplication_Content_MessageText:
		return kindText, c.MessageText.GetText(), true
	case *waConsumerApplication.ConsumerApplication_Content_ExtendedTextMessage:
		return kindText, c.ExtendedTextMessage.GetText().GetText(), true
	case *waConsumerApplication.ConsumerApplication_Content_ImageMessage:
		return kindPhoto, c.ImageMessage.GetCaption().GetText(), true
	case *waConsumerApplication.ConsumerApplication_Content_VideoMessage:
		return kindVideo, c.VideoMessage.GetCaption().GetText(), true
	case *waConsumerApplication.ConsumerApplication_Content_AudioMessage:
		return kindVoice, "", true
	case *waConsumerApplication.ConsumerApplication_Content_DocumentMessage:
		return kindFile, c.DocumentMessage.GetFileName(), true
	case *waConsumerApplication.ConsumerApplication_Content_StickerMessage:
		return kindSticker, "", true
	case *waConsumerApplication.ConsumerApplication_Content_ReactionMessage,
		*waConsumerApplication.ConsumerApplication_Content_PollUpdateMessage,
		*waConsumerApplication.ConsumerApplication_Content_EditMessage:
		return "", "", false
	}
	return kindOther, "", true
}
