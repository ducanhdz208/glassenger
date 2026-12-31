package engine

import (
	"database/sql"
	"encoding/json"
	"fmt"
	"strings"

	"go.mau.fi/whatsmeow/proto/armadilloutil"
	"go.mau.fi/whatsmeow/proto/waArmadilloXMA"
	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"go.mau.fi/whatsmeow/proto/waMediaTransport"
	"go.mau.fi/whatsmeow/proto/waMsgApplication"
	"go.mau.fi/whatsmeow/types/events"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// Answers to notes, stories and posts. They are messages with words of their own, and what they answer is no message: it stands above
// them. Whose it is follows from who has sent the answer, so that is left to the app.

const (
	aboutNote  = "note"
	aboutStory = "story"
	aboutPost  = "post"

	// thumbMark sets the picture of a story apart from a picture in the answer itself.
	thumbMark = "#story"
)

// answers knows those kinds of cards in encrypted chats that stand for an answer.
var answers = map[waArmadilloXMA.ExtendedContentMessage_ExtendedContentType]string{
	waArmadilloXMA.ExtendedContentMessage_MSG_NOTE_REPLY:                          aboutNote,
	waArmadilloXMA.ExtendedContentMessage_MSG_STATUS_REPLY:                        aboutNote, // as notes were called at first
	waArmadilloXMA.ExtendedContentMessage_FB_STORY_REPLY:                          aboutStory,
	waArmadilloXMA.ExtendedContentMessage_FB_PRODUCER_STORY_REPLY:                 aboutStory,
	waArmadilloXMA.ExtendedContentMessage_IG_STORY_REPLY:                          aboutStory,
	waArmadilloXMA.ExtendedContentMessage_IG_STORY_REACTION:                       aboutStory,
	waArmadilloXMA.ExtendedContentMessage_IG_STORY_HIGHLIGHT_REPLY:                aboutStory,
	waArmadilloXMA.ExtendedContentMessage_IG_STORY_HIGHLIGHT_REACTION:             aboutStory,
	waArmadilloXMA.ExtendedContentMessage_FB_FEED_POST_PRIVATE_REPLY:              aboutPost,
	waArmadilloXMA.ExtendedContentMessage_FB_FEED_POST_REACTION_REPLY:             aboutPost,
	waArmadilloXMA.ExtendedContentMessage_MSG_HIGHLIGHTS_TAB_FRIEND_UPDATES_REPLY: aboutPost,
	waArmadilloXMA.ExtendedContentMessage_MSG_HIGHLIGHTS_TAB_LOCAL_EVENT_REPLY:    aboutPost,
	waArmadilloXMA.ExtendedContentMessage_MSG_SHARED_ALBUM_REPLY:                  aboutPost,
	waArmadilloXMA.ExtendedContentMessage_FB_QUICKSNAP_REPLY:                      aboutPost,
	waArmadilloXMA.ExtendedContentMessage_FB_QUICKSNAP_REACTION_REPLY:             aboutPost,
}

// sources does the same for normal chats. The library has names up to 17; the page of Messenger (LSMessageReplySourceTypeV2) knows more.
var sources = map[table.ReplySourceTypeV2]string{
	table.ReplySourceTypeStory:              aboutStory,
	table.ReplySourceTypeFBStoryShare:       aboutStory,
	table.ReplySourceTypeIGStoryShare:       aboutStory,
	table.ReplySourceTypeStoryBase64Encoded: aboutStory,
	23:                                      aboutStory, // EXPIRED_STORY
	24:                                      aboutStory, // FB_PRODUCER_STORY_REPLY
	table.ReplySourceTypeLightweightStatus:  aboutNote,  // "lightweight status" is what the page calls a note
	table.ReplySourceTypeLightweightStatusReaction: aboutNote,
	table.ReplySourceTypeIGNote:                    aboutNote,
	table.ReplySourceTypeCloseFriendsNoteReply:     aboutNote,
	18:                              aboutNote, // NOTE_REPLY_ARMADILLO
	table.ReplySourceTypeFBFeedPost: aboutPost,
	table.ReplySourceTypeHighlightsTabPostReply:       aboutPost,
	table.ReplySourceTypeHighlightsTabLocalEventReply: aboutPost,
	table.ReplySourceTypeSharedAlbum:                  aboutPost,
}

// aside is what stands above an answer.
type aside struct {
	about, quote, link, thumb string
	picture                   *media // the same as thumb, in an encrypted chat
}

// answeredOpen finds out what a message in a normal chat answers. Without any words it is no answer but a card.
func answeredOpen(m *table.WrappedMessage) aside {
	a := aside{about: sources[m.ReplySourceTypeV2]}
	if a.about == "" || m.IsUnsent || m.IsAdminMessage {
		return aside{}
	}
	pictures := []string{m.ReplyMediaUrl, m.ReplyMediaUrlFallback}
	a.quote = m.ReplyMessageText
	if len(m.XMAAttachments) > 0 {
		card := m.XMAAttachments[0]
		s := describeCard(card)
		if s.kind == kindCall {
			return aside{}
		}
		a.link = s.link
		a.quote = firstOf(a.quote, card.TitleText, card.BodyText, card.CaptionBodyText, card.SubtitleText)
		pictures = append(pictures, card.PreviewUrl, card.PreviewUrlFallback, card.ImageUrl, card.ImageUrlFallback)
	}
	if m.Text == "" && len(m.BlobAttachments)+len(m.Stickers) == 0 && m.StickerId == 0 && a.about != aboutNote {
		return aside{} // the story itself was sent on
	}
	a.trim(m.Text)
	if a.about != aboutNote {
		real, detour := sorted(pictures...)
		a.thumb = firstOf(real, detour)
	}
	return a
}

// answeredSecret does the same in an encrypted chat.
func answeredSecret(news *events.FBMessage) aside {
	content := news.GetArmadillo().GetPayload().GetContent()
	if reply := content.GetNoteReplyMessage(); reply != nil {
		return aside{about: aboutNote, quote: reply.GetNoteText().GetText()}
	}
	card := content.GetExtendedContentMessage()
	a := aside{about: answers[card.GetTargetType()]}
	if a.about == "" {
		return aside{}
	}
	a.link = describeExtended(card).link
	a.quote = firstOf(card.GetTitleText(), card.GetSubtitleText(), card.GetOverlayTitle(), card.GetOverlayDescription(), card.GetHeaderTitle(), card.GetHeaderSubtitle())
	a.trim(firstOf(associated(card).GetMessageText().GetText(), card.GetMessageText()))
	if a.about != aboutNote {
		a.picture = previewOf(card)
	}
	return a
}

// trim leaves out what would stand there twice. A story is shown by its picture: the words of its card only say that it is one.
func (a *aside) trim(words string) {
	a.quote = strings.TrimSpace(a.quote)
	if a.about == aboutStory || a.quote == strings.TrimSpace(words) {
		a.quote = ""
	}
}

// associated is what somebody said to a story: a message inside of the card.
func associated(card *waArmadilloXMA.ExtendedContentMessage) *waConsumerApplication.ConsumerApplication_Content {
	return unwrap(card.GetAssociatedMessage())
}

func unwrap(packed *waCommon.SubProtocol) *waConsumerApplication.ConsumerApplication_Content {
	if packed == nil {
		return nil
	}
	outer, err := armadilloutil.Unmarshal(&waMsgApplication.MessageApplication{}, packed, 2)
	if err != nil {
		return nil
	}
	inner, err := armadilloutil.Unmarshal(&waConsumerApplication.ConsumerApplication{}, outer.GetPayload().GetSubProtocol().GetConsumerMessage(), 1)
	if err != nil {
		return nil
	}
	return inner.GetPayload().GetContent()
}

// said is what somebody says with an encrypted message, also when it is wrapped into the card of what it answers.
func said(news *events.FBMessage) *waConsumerApplication.ConsumerApplication_Content {
	if content := news.GetConsumerApplication().GetPayload().GetContent(); content != nil {
		return content
	}
	card := news.GetArmadillo().GetPayload().GetContent().GetExtendedContentMessage()
	if answers[card.GetTargetType()] == "" {
		return nil
	}
	if content := associated(card); content != nil {
		if kind, text, isMessage := describeEncrypted(content); isMessage && kind != kindOther && (kind != kindText || text != "") {
			return content
		}
	}
	return nil
}

// previewOf finds the picture of a story. It is encrypted as those in the chat are, and brings its own key.
func previewOf(card *waArmadilloXMA.ExtendedContentMessage) *media {
	for _, packed := range card.GetPreviews() {
		var picture waMediaTransport.ImageTransport
		if len(packed.GetPayload()) == 0 || proto.Unmarshal(packed.GetPayload(), &picture) != nil {
			continue
		}
		whole := picture.GetIntegral().GetTransport().GetIntegral()
		if whole.GetDirectPath() == "" || len(whole.GetMediaKey()) == 0 {
			continue
		}
		return &media{
			Kind: "image", Path: whole.GetDirectPath(), Key: whole.GetMediaKey(), SHA: whole.GetFileSHA256(), Enc: whole.GetFileEncSHA256(),
			Object: picture.GetIntegral().GetTransport().GetAncillary().GetObjectID(),
			Width:  int64(picture.GetAncillary().GetWidth()), Height: int64(picture.GetAncillary().GetHeight()),
		}
	}
	return nil
}

// put writes down what stands above a message that was just stored.
func (a aside) put(tx *sql.Tx, m message) error {
	if a.about == "" && a.quote == "" {
		return nil
	}
	if a.picture != nil {
		text, err := json.Marshal(a.picture)
		if err != nil {
			return err
		}
		if _, err = tx.Exec(`INSERT INTO glassenger_media VALUES (?, ?, ?) ON CONFLICT (chat, id) DO UPDATE SET data = excluded.data`, m.Chat, m.ID+thumbMark, string(text)); err != nil {
			return err
		}
		a.thumb = secretURL + m.ID + thumbMark
	}
	// Up to 1.2.0 the number of a story was taken for that of a message.
	_, err := tx.Exec(`UPDATE glassenger_messages SET about = ?, quote = ?, reply_id = '', reply_sender = '', reply_text = '',
		thumb = CASE WHEN ?3 = '' THEN thumb ELSE ?3 END WHERE chat = ? AND id = ?`, a.about, a.quote, a.thumb, m.Chat, m.ID)
	return err
}

// mostCards is how many makings of cards are told apart. Whoever sends a card chooses what it is made of.
const mostCards = 100

// noteAnatomy writes each kind once into the journal. How these cards are filled was learned from others, not from Facebook.
func (e *Engine) noteAnatomy(news *events.FBMessage) {
	if parts := anatomy(news); parts != "" && e.cardsNoted.Load() < mostCards {
		if _, again := e.cards.LoadOrStore(parts, true); !again {
			e.cardsNoted.Add(1)
			e.log.Info().Msg("A card: " + parts)
		}
	}
}

// anatomy tells what a card consists of, and nothing of what it says. It is empty for cards that are known well.
func anatomy(news *events.FBMessage) string {
	card := news.GetArmadillo().GetPayload().GetContent().GetExtendedContentMessage()
	if card == nil {
		return ""
	}
	if answers[card.GetTargetType()] == "" && !strings.HasPrefix(describeExtended(card).text, unknownCard) {
		return ""
	}
	inner := "none"
	if packed := card.GetAssociatedMessage(); packed != nil {
		inner = fmt.Sprintf("of version %d, opened: %v", packed.GetVersion(), associated(card) != nil)
	}
	return fmt.Sprintf("%s, message inside %s, words %v, title %v %v, header %v %v, overlay %v %v, %d pictures, one can be opened: %v, %d buttons, link: %v",
		card.GetTargetType(), inner, card.GetMessageText() != "", card.GetTitleText() != "", card.GetSubtitleText() != "", card.GetHeaderTitle() != "", card.GetHeaderSubtitle() != "",
		card.GetOverlayTitle() != "", card.GetOverlayDescription() != "", len(card.GetPreviews()), previewOf(card) != nil, len(card.GetCtas()), describeExtended(card).link != "")
}
