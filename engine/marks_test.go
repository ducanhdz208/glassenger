package engine

import (
	"fmt"
	"strconv"
	"strings"
	"testing"
	"time"

	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"go.mau.fi/whatsmeow/proto/waMediaTransport"
	"go.mau.fi/whatsmeow/proto/waMsgApplication"
	waTypes "go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

var withTuan = waTypes.JID{User: strconv.Itoa(tuan), Server: waTypes.MessengerServer}

// lasting is an encrypted message that disappears after so many seconds.
func lasting(id, text string, at time.Time, seconds uint32, since int64) *events.FBMessage {
	news := encrypted(id, tuan, withTuan, at.Unix(), words(text))
	news.FBApplication = &waMsgApplication.MessageApplication{Metadata: &waMsgApplication.MessageApplication_Metadata{
		Ephemeral: ephemeral(int64(seconds), since),
	}}
	return news
}

func TestLabelsOfNormalMessages(t *testing.T) {
	e := open(t)
	fill(e)
	e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{
		{ThreadKey: mai, MessageId: "mid.1", SenderId: mai, TimestampMs: 6000, Text: "changed", EditCount: 2},
		{ThreadKey: mai, MessageId: "mid.2", SenderId: mai, TimestampMs: 7000, Text: "passed on", IsForwarded: true},
		{ThreadKey: mai, MessageId: "mid.3", SenderId: mai, TimestampMs: 8000, Text: "😍", HotEmojiSize: 3},
		{ThreadKey: mai, MessageId: "mid.4", SenderId: mai, TimestampMs: 9000, Text: "plain"},
	}})
	list := messages(t, e, mai)
	if len(list) != 4 || !list[0].Changed || list[0].Forwarded || !list[1].Forwarded || list[2].Big != 3 || list[3].marks != (marks{}) {
		t.Fatalf("%+v", list)
	}
	e.take(&table.LSTable{LSEditMessage: []*table.LSEditMessage{{MessageID: "mid.4", Text: "better", EditCount: 1}}})
	// A page of the past that comes again has nothing to say about what is known already.
	e.take(&table.LSTable{LSInsertMessage: []*table.LSInsertMessage{{ThreadKey: mai, MessageId: "mid.2", SenderId: mai, TimestampMs: 7000, Text: "passed on"}}})
	if list = messages(t, e, mai); !list[3].Changed || list[3].Text != "better" || !list[1].Forwarded {
		t.Errorf("%+v", list)
	}
	e.take(&table.LSTable{LSDeleteThenInsertMessage: []*table.LSDeleteThenInsertMessage{{ThreadKey: mai, MessageId: "mid.2", IsUnsent: true}}})
	if list = messages(t, e, mai); list[1].Forwarded || list[1].Kind != kindUnsent {
		t.Errorf("nothing may be left of what was taken back: %+v", list[1])
	}
}

func TestMessagesDisappear(t *testing.T) {
	e := open(t)
	fill(e)
	now := time.Now()
	e.takeSecret(lasting("1", "for ever", now.Add(-time.Hour), 0, 0))
	e.takeSecret(lasting("2", "not any more", now.Add(-2*time.Hour), 3600, 0))
	e.takeSecret(lasting("3", "for a day", now.Add(-time.Minute), 86400, 0))
	e.takeSecret(lasting("4", "nonsense", now.Add(-time.Hour), longestTimer+1, 0))
	list := messages(t, e, tuan)
	if len(list) != 3 || list[1].Text != "nonsense" || list[1].Expires != 0 || list[2].Expires != now.Add(-time.Minute).Unix()*1000+86400_000 {
		t.Fatalf("%+v", list)
	}
	if _, err := e.store.db.Exec(`UPDATE glassenger_messages SET expires = ? WHERE id = '3'`, now.UnixMilli()-1); err != nil {
		t.Fatal(err)
	}
	if list = messages(t, e, tuan); len(list) != 2 {
		t.Error("it is still shown", list)
	}
	chats(t, e)
	var left int
	if _ = e.store.db.QueryRow(`SELECT count(*) FROM glassenger_messages WHERE id = '3'`).Scan(&left); left != 0 {
		t.Error("it still lies on the phone")
	}
	// The backup still has it.
	if err := e.store.putMessage(message{Chat: tuan, ID: "3", Sender: tuan, TS: 1000, Kind: kindText, Text: "for a day", Past: true, marks: marks{Expires: now.UnixMilli() - 1}}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE); err != nil {
		t.Fatal(err)
	}
	if list = messages(t, e, tuan); len(list) != 2 {
		t.Error("it came back out of the backup", list)
	}
}

func TestTheTimerOfAChat(t *testing.T) {
	e := open(t)
	fill(e)
	timer := func() int64 {
		for _, c := range chats(t, e) {
			if c.ID == fmt.Sprint(tuan) {
				return c.Timer
			}
		}
		return -1
	}
	now := time.Now()
	set := lasting("5", "", now, 3600, 5000)
	set.Message = nil
	e.takeSecret(set)
	if list := messages(t, e, tuan); timer() != 3600 || len(list) != 1 || list[0].Kind != kindInfo || list[0].Text != "Tuan set messages to disappear after 1 hour" {
		t.Fatalf("%d %+v", timer(), list)
	}
	e.takeSecret(lasting("6", "an older phone", now, 86400, 4000))
	if timer() != 3600 {
		t.Error("what was set before counts", timer())
	}
	m := e.outgoing(tuan, table.ENCRYPTED_OVER_WA_ONE_TO_ONE, now.UnixMilli())
	if m.Expires != now.UnixMilli()+3600_000 || e.timerOf(tuan).ChatEphemeralSetting.GetEphemeralExpiration() != 3600 {
		t.Error("what is said here has to disappear as well", m.Expires)
	}
	if m = e.answered(tuan, "6", "so nice", "tired", now.UnixMilli()); m.Expires != now.UnixMilli()+3600_000 || e.lasts(tuan).GetChatEphemeralSetting().GetEphemeralExpiration() != 3600 {
		t.Error("an answer to a note as well", m.Expires)
	}
	if e.timerOf(mai) != nil || e.lasts(mai).Ephemeral != nil || e.outgoing(mai, table.ONE_TO_ONE, 5).Expires != 0 {
		t.Error("a normal chat has no timer")
	}
	off := lasting("7", "", now, 0, 9000)
	off.Message = nil
	e.takeSecret(off)
	if list := messages(t, e, tuan); timer() != 0 || e.timerOf(tuan) != nil || list[len(list)-1].Text != "Tuan turned off disappearing messages" {
		t.Errorf("%d %+v", timer(), list)
	}
	if err := e.SetTimer(fmt.Sprint(mai), 3600); err != errNoTimer {
		t.Error(err)
	}
	for seconds, words := range map[int64]string{86400: "24 hours", 2 * 86400: "2 days", 300: "5 minutes", 45: "45 seconds"} {
		if !strings.HasSuffix(timerWords(seconds), " after "+words) {
			t.Error(timerWords(seconds))
		}
	}
}

func TestHowFarAMessageHasCome(t *testing.T) {
	e := open(t)
	fill(e)
	mark := func(chat int64) string {
		for _, c := range chats(t, e) {
			if c.ID == fmt.Sprint(chat) {
				return c.Mark
			}
		}
		return "?"
	}
	say := func(state int) {
		_ = e.store.putMessage(message{Chat: tuan, ID: "9", Sender: me, TS: 9000, Kind: kindText, Text: "hi", State: state}, table.ENCRYPTED_OVER_WA_ONE_TO_ONE)
	}
	receipt := func(kind waTypes.ReceiptType) {
		e.secretPresence(&events.Receipt{MessageSource: waTypes.MessageSource{Chat: withTuan, Sender: withTuan}, MessageIDs: []string{"9"}, Timestamp: time.UnixMilli(9500), Type: kind})
	}
	for _, step := range []struct {
		do   func()
		want string
	}{
		{func() { say(stateSending) }, "sending"}, {func() { say(stateFailed) }, "failed"}, {func() { say(stateSent) }, "sent"},
		{func() { receipt(waTypes.ReceiptTypeDelivered) }, "delivered"}, {func() { receipt(waTypes.ReceiptTypeRead) }, "seen"},
	} {
		if step.do(); mark(tuan) != step.want {
			t.Error(step.want, "but it says", mark(tuan))
		}
	}
	heard := len(e.listener.(*quiet).heard)
	receipt(waTypes.ReceiptTypeDelivered) // from the other phone of the same person
	if len(e.listener.(*quiet).heard) != heard {
		t.Error("nothing has changed")
	}
	e.take(&table.LSTable{
		LSInsertMessage:         []*table.LSInsertMessage{{ThreadKey: mai, MessageId: "mid.1", SenderId: me, TimestampMs: 6000, Text: "hello"}},
		LSUpdateDeliveryReceipt: []*table.LSUpdateDeliveryReceipt{{ThreadKey: mai, ContactId: mai, DeliveredWatermarkTimestampMs: 6000}},
	})
	if got := readers(t, e, fmt.Sprint(mai)); mark(mai) != "delivered" || got[fmt.Sprint(mai)].Got != 6000 || got[fmt.Sprint(mai)].UpTo != 0 {
		t.Error(mark(mai), got)
	}
}

func TestPlacesAndContacts(t *testing.T) {
	e := open(t)
	fill(e)
	place := &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_LocationMessage{
		LocationMessage: &waConsumerApplication.ConsumerApplication_LocationMessage{
			Location: &waConsumerApplication.ConsumerApplication_Location{DegreesLatitude: proto.Float64(21.0285), DegreesLongitude: proto.Float64(105.8542), Name: proto.String("Lake")}, Address: proto.String("Hanoi"),
		},
	}}
	card := &waConsumerApplication.ConsumerApplication_ContactMessage{}
	if err := card.Set(&waMediaTransport.ContactTransport{Integral: &waMediaTransport.ContactTransport_Integral{Contact: &waMediaTransport.ContactTransport_Integral_Vcard{
		Vcard: "BEGIN:VCARD\r\nVERSION:3.0\r\nFN:Example Person\r\nitem1.TEL;type=CELL:+1 (555) 010-0199\r\nEND:VCARD",
	}}}); err != nil {
		t.Fatal(err)
	}
	e.takeSecret(encrypted("1", tuan, withTuan, 5, place))
	e.takeSecret(encrypted("2", tuan, withTuan, 6, &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_ContactMessage{ContactMessage: card}}))
	list := messages(t, e, tuan)
	if len(list) != 2 || list[0].Text != "Lake\nHanoi" || list[0].Link != "https://www.google.com/maps/search/?api=1&query=21.028500,105.854200" {
		t.Fatalf("%+v", list)
	}
	if list[1].Text != "Example Person\n+1 (555) 010-0199" || list[1].Link != "tel:+15550100199" {
		t.Errorf("%+v", list[1])
	}
}

func TestForwardedInAnEncryptedChat(t *testing.T) {
	e := open(t)
	fill(e)
	news := encrypted("1", tuan, withTuan, 5, words("look"))
	news.FBApplication = &waMsgApplication.MessageApplication{Metadata: &waMsgApplication.MessageApplication_Metadata{IsForwarded: proto.Bool(true)}}
	e.takeSecret(news)
	e.takeSecret(encrypted("2", tuan, withTuan, 6, &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_EditMessage{
		EditMessage: &waConsumerApplication.ConsumerApplication_EditMessage{Key: &waCommon.MessageKey{ID: proto.String("1")}, Message: &waCommon.MessageText{Text: proto.String("look here")}, TimestampMS: proto.Int64(7000)},
	}}))
	if list := messages(t, e, tuan); len(list) != 1 || !list[0].Forwarded || !list[0].Changed || list[0].Text != "look here" {
		t.Errorf("%+v", list)
	}
}
