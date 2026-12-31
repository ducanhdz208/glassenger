package engine

import (
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// The kinds of messages that Glassenger tells apart. Those it can't show yet appear by their name.
const (
	kindText    = "Text"
	kindPhoto   = "Photo"
	kindGIF     = "GIF"
	kindVideo   = "Video"
	kindVoice   = "Voice message"
	kindFile    = "File"
	kindSticker = "Sticker"
	kindLink    = "Link"
	kindCall    = "Call"
	kindAlbum   = "Photos"
	kindOnce    = "Photo to look at once"
	kindPayment = "Payment"
	kindPlace   = "Place"
	kindContact = "Contact"
	kindPoll    = "Poll"
	kindInfo    = "Info" // "Mai named the group", not said by anybody
	kindUnsent  = "Unsent message"
	kindOther   = "Message Glassenger can't show yet"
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
		if kind = kindOfBlob(blob); kind == kindFile {
			return kind, firstOf(m.Text, blob.Filename), ""
		}
		return kind, m.Text, pictureOfBlob(blob)
	case thumbs[m.StickerId]:
		return kindText, "👍", ""
	case len(m.Stickers) > 0:
		sticker := m.Stickers[0]
		if moving := sticker.PlayableUrlMimeType; moving == "image/webp" || moving == "image/gif" {
			return kindSticker, m.Text, anyAddress(sticker.PlayableUrl, sticker.PreviewUrl, sticker.ImageUrl)
		}
		return kindSticker, m.Text, anyAddress(sticker.PreviewUrl, sticker.ImageUrl, sticker.PlayableUrl)
	case m.StickerId != 0:
		return kindSticker, m.Text, ""
	case m.Text != "":
		return kindText, m.Text, ""
	case len(m.XMAAttachments) > 0:
		s := describeCard(m.XMAAttachments[0])
		return s.kind, s.text, s.picture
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
	case *waConsumerApplication.ConsumerApplication_Content_LocationMessage, *waConsumerApplication.ConsumerApplication_Content_LiveLocationMessage:
		words, _ := placed(content)
		return kindPlace, words, true
	case *waConsumerApplication.ConsumerApplication_Content_ContactMessage, *waConsumerApplication.ConsumerApplication_Content_ContactsArrayMessage:
		words, _ := introduced(content)
		return kindContact, words, true
	case *waConsumerApplication.ConsumerApplication_Content_PollCreationMessage:
		return kindPoll, c.PollCreationMessage.GetName(), true
	case *waConsumerApplication.ConsumerApplication_Content_ViewOnceMessage:
		return kindOnce, "", true
	case *waConsumerApplication.ConsumerApplication_Content_ReactionMessage,
		*waConsumerApplication.ConsumerApplication_Content_PollUpdateMessage,
		*waConsumerApplication.ConsumerApplication_Content_EditMessage:
		return "", "", false
	}
	return kindOther, "", true
}
