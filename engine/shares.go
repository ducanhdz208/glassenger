package engine

import (
	"context"
	"net/url"
	"strconv"
	"strings"
	"time"

	"go.mau.fi/whatsmeow/proto/waArmadilloApplication"
	"go.mau.fi/whatsmeow/proto/waArmadilloXMA"
	"go.mau.fi/whatsmeow/types/events"

	"go.mau.fi/mautrix-meta/pkg/messagix/socket"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

// Whatever Messenger shows as a card: posts, reels, places, calls. Glassenger shows its words, its picture and where it leads.

const unknownCard = "Shared something"

// share is what a card says. Its picture is only known in chats that are not encrypted.
type share struct {
	kind, text, link, picture string
	width, height             int64
}

func describeCard(card *table.WrappedXMA) share {
	s := share{kind: kindLink, width: card.PreviewWidth, height: card.PreviewHeight}
	s.text = twoLines(firstOf(card.TitleText, card.CaptionBodyText, card.DescriptionText, card.AccessibilitySummaryText), firstOf(card.SubtitleText, card.SourceText, card.AttributionAppName))
	real, detour := sorted(card.PreviewUrl, card.PreviewUrlFallback, card.ImageUrl, card.ImageUrlFallback)
	s.picture = firstOf(real, detour)
	s.link = cleanLink(card.ActionUrl)
	if card.CTA != nil {
		s.link = firstOf(cleanLink(card.CTA.ActionUrl), cleanLink(card.CTA.NativeUrl), s.link)
		if strings.HasPrefix(card.CTA.Type_, "xma_rtc_") {
			s.kind, s.picture, s.link = kindCall, "", ""
			s.text = firstOf(card.TitleText, callName(strings.Contains(card.CTA.Type_, "video"), strings.Contains(card.CTA.Type_, "_missed_")))
		}
	}
	return s
}

func callName(video, missed bool) string {
	name := "Voice call"
	if video {
		name = "Video call"
	}
	if missed {
		name = "Missed " + strings.ToLower(name)
	}
	return name
}

func twoLines(first, second string) string {
	first, second = strings.TrimSpace(first), strings.TrimSpace(second)
	if second == "" || second == first {
		return first
	}
	return strings.TrimSpace(first + "\n" + second)
}

// mostDetours is how often a link may be wrapped into Facebook's detour. Once is what happens.
const mostDetours = 3

// cleanLink leaves out the detour over Facebook that tells it who follows a link, and everything that is no web address.
func cleanLink(address string) string {
	for range mostDetours + 1 {
		if strings.HasPrefix(address, "/") && !strings.HasPrefix(address, "//") {
			address = site + address
		}
		to, err := url.Parse(address)
		if err != nil || to.Host == "" || (to.Scheme != "https" && to.Scheme != "http") {
			return ""
		}
		if to.Path != "/l.php" || !isFacebookHost(to.Hostname()) {
			return to.String()
		}
		address = to.Query().Get("u")
	}
	return ""
}

// describeArmadillo names those messages of the encrypted chats that only Messenger has.
func describeArmadillo(content *waArmadilloApplication.Armadillo_Content) (share, bool) {
	switch c := content.GetContent().(type) {
	case nil:
		return share{}, false
	case *waArmadilloApplication.Armadillo_Content_NoteReplyMessage_:
		if words := c.NoteReplyMessage.GetTextContent().GetText(); words != "" {
			return share{kind: kindText, text: words}, true
		}
		return share{kind: kindSticker}, true
	case *waArmadilloApplication.Armadillo_Content_ExtendedContentMessage:
		return describeExtended(c.ExtendedContentMessage), true
	case *waArmadilloApplication.Armadillo_Content_ExtendedMessageContentWithSear:
		_, words, _ := describeEncrypted(unwrap(c.ExtendedMessageContentWithSear.GetSearAssociatedMessage()))
		return share{kind: kindLink, text: twoLines(words, "Shared from Facebook"), link: cleanLink(c.ExtendedMessageContentWithSear.GetNativeURL())}, true
	case *waArmadilloApplication.Armadillo_Content_ImageGalleryMessage_:
		return share{kind: kindAlbum}, true
	case *waArmadilloApplication.Armadillo_Content_RavenMessage_, *waArmadilloApplication.Armadillo_Content_RavenMessageMsgr:
		return share{kind: kindOnce}, true
	case *waArmadilloApplication.Armadillo_Content_CommonSticker_:
		return share{kind: kindSticker}, true
	case *waArmadilloApplication.Armadillo_Content_PaymentsTransactionMessage_:
		return share{kind: kindPayment}, true
	case *waArmadilloApplication.Armadillo_Content_RavenActionNotifMessage_, *waArmadilloApplication.Armadillo_Content_NetworkVerificationMessage_:
		return share{}, false // "somebody has looked at it" and other housekeeping
	case *waArmadilloApplication.Armadillo_Content_ScreenshotAction_:
		if c.ScreenshotAction.GetScreenshotType() == waArmadilloApplication.Armadillo_Content_ScreenshotAction_SCREEN_RECORDING {
			return share{kind: kindInfo, text: "Recorded the screen"}, true
		}
		return share{kind: kindInfo, text: "Took a screenshot"}, true
	case *waArmadilloApplication.Armadillo_Content_BumpExistingMessage_:
		return share{kind: kindInfo, text: "Brought up an older message"}, true
	}
	return share{kind: kindOther}, true
}

func describeExtended(c *waArmadilloXMA.ExtendedContentMessage) share {
	s := share{kind: kindLink}
	for _, button := range c.GetCtas() {
		if s.link = firstOf(cleanLink(button.GetActionURL()), cleanLink(button.GetNativeURL())); s.link != "" {
			break
		}
	}
	if about := answers[c.GetTargetType()]; about != "" { // the words are inside, see said; these are for when they can't be opened
		return share{kind: kindText, text: firstOf(c.GetMessageText(), "Answered a "+about), link: s.link}
	}
	for _, button := range c.GetCtas() { // a place is named by an address that only Messenger itself opens
		if address := button.GetNativeURL(); strings.HasPrefix(address, "messenger://location_share") {
			if latitude, longitude, ok := coordinates(address); ok {
				return share{kind: kindPlace, text: firstOf(twoLines(c.GetTitleText(), c.GetSubtitleText()), "A place"), link: mapOf(latitude, longitude)}
			}
		}
	}
	name := ""
	switch target := c.GetTargetType(); target {
	case waArmadilloXMA.ExtendedContentMessage_RTC_AUDIO_CALL, waArmadilloXMA.ExtendedContentMessage_RTC_GROUP_AUDIO_CALL, waArmadilloXMA.ExtendedContentMessage_RTC_ONGOING_AUDIO_CALL:
		return share{kind: kindCall, text: callName(false, false)}
	case waArmadilloXMA.ExtendedContentMessage_RTC_VIDEO_CALL, waArmadilloXMA.ExtendedContentMessage_RTC_GROUP_VIDEO_CALL, waArmadilloXMA.ExtendedContentMessage_RTC_ONGOING_VIDEO_CALL:
		return share{kind: kindCall, text: callName(true, false)}
	case waArmadilloXMA.ExtendedContentMessage_RTC_MISSED_AUDIO_CALL, waArmadilloXMA.ExtendedContentMessage_RTC_MISSED_GROUP_AUDIO_CALL:
		return share{kind: kindCall, text: callName(false, true)}
	case waArmadilloXMA.ExtendedContentMessage_RTC_MISSED_VIDEO_CALL, waArmadilloXMA.ExtendedContentMessage_RTC_MISSED_GROUP_VIDEO_CALL:
		return share{kind: kindCall, text: callName(true, true)}
	case waArmadilloXMA.ExtendedContentMessage_FB_STORY_SHARE:
		name = "A story on Facebook"
	case waArmadilloXMA.ExtendedContentMessage_FB_STORY_MENTION, waArmadilloXMA.ExtendedContentMessage_IG_STORY_PHOTO_MENTION, waArmadilloXMA.ExtendedContentMessage_IG_STORY_VIDEO_MENTION:
		name = "Mentioned in a story"
	case waArmadilloXMA.ExtendedContentMessage_MSG_NOTE_MENTION:
		s.text = twoLines("Mentioned in a note", firstOf(c.GetMessageText(), c.GetTitleText(), c.GetSubtitleText(), c.GetHeaderTitle()))
		return s
	case waArmadilloXMA.ExtendedContentMessage_FB_FEED_SHARE, waArmadilloXMA.ExtendedContentMessage_FB_GROUP_POST:
		name = "A post on Facebook"
	case waArmadilloXMA.ExtendedContentMessage_FB_SHORT:
		name = "A reel on Facebook"
	case waArmadilloXMA.ExtendedContentMessage_FB_FEED_VIDEO_SHARE:
		name = "A video on Facebook"
	case waArmadilloXMA.ExtendedContentMessage_FB_EVENT:
		name = "An event on Facebook"
	case waArmadilloXMA.ExtendedContentMessage_MSG_LOCATION_SHARING, waArmadilloXMA.ExtendedContentMessage_MSG_LOCATION_SHARING_V2:
		name = "A place"
	case waArmadilloXMA.ExtendedContentMessage_MSG_CONTACT, waArmadilloXMA.ExtendedContentMessage_MSG_PHONE_NUMBER:
		name = "A contact"
	case waArmadilloXMA.ExtendedContentMessage_MSG_P2P_PAYMENT, waArmadilloXMA.ExtendedContentMessage_MSG_OPG_P2P_PAYMENT:
		return share{kind: kindPayment, text: twoLines(c.GetTitleText(), c.GetSubtitleText())}
	default:
		if strings.HasPrefix(target.String(), "IG_") || target == waArmadilloXMA.ExtendedContentMessage_MSG_IG_MEDIA_SHARE {
			name = "Shared from Instagram"
		}
	}
	host := ""
	if to, err := url.Parse(s.link); err == nil {
		host = strings.TrimPrefix(to.Hostname(), "www.")
	}
	s.text = twoLines(firstOf(c.GetMessageText(), c.GetTitleText(), c.GetHeaderTitle(), name, unknownCard), firstOf(c.GetSubtitleText(), c.GetHeaderSubtitle(), host))
	return s
}

// linkOf is where the card in an encrypted message leads.
func linkOf(news *events.FBMessage) string {
	if s, ok := describeArmadillo(news.GetArmadillo().GetPayload().GetContent()); ok {
		return s.link
	}
	return linkIn(news)
}

// lookAgain reads the messages around empty cards once more, for they were stored without words up to 0.9.0, and those around
// stickers, which may have been thumbs.
func (e *Engine) lookAgain(chat int64) {
	client, _ := e.clients()
	if _, done := e.seenAgain.LoadOrStore(chat, true); client == nil || done {
		return
	}
	var at int64
	// Answers to notes and stories were stored up to 1.2.0 as empty cards, or with the number of the story as if it were a message.
	const empty = `SELECT max(ts) FROM glassenger_messages WHERE chat = ? AND (kind = 'Link' AND text = '' OR kind = 'Sticker' OR about = '' AND reply_id <> '' AND reply_id NOT LIKE 'mid.%') AND id LIKE 'mid.%'`
	looked := "looked again " + strconv.FormatInt(chat, 10)
	if e.store.note(looked) != "" || e.store.db.QueryRow(empty, chat).Scan(&at) != nil || at == 0 {
		return
	}
	thread := chat
	if kind, _ := e.store.chatType(chat); kind.IsWhatsApp() {
		_ = e.store.db.QueryRow(`SELECT open_id FROM glassenger_chats WHERE id = ?`, chat).Scan(&thread)
	}
	var task socket.Task = &socket.CreateThreadTask{ThreadFBID: thread, SyncGroup: 1} // gives the latest ones
	var next string
	var nextAt int64
	if e.store.db.QueryRow(`SELECT id, ts FROM glassenger_messages WHERE chat = ? AND ts > ? AND id LIKE 'mid.%' ORDER BY ts LIMIT 1`, chat, at).Scan(&next, &nextAt) == nil {
		task = &socket.FetchMessagesTask{ThreadKey: thread, ReferenceTimestampMs: nextAt, ReferenceMessageId: next, SyncGroup: 1, Cursor: client.GetCursor(1)}
	}
	ctx, cancel := context.WithTimeout(e.log.WithContext(context.Background()), 30*time.Second)
	defer cancel()
	if news, err := client.ExecuteTasks(ctx, task); err != nil {
		e.log.Err(err).Msg("Could not look at shared things again")
	} else {
		e.take(news)
		_ = e.store.setNote(looked, "1") // what is still empty then stays so
	}
}
