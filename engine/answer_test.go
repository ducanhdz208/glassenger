package engine

import (
	"encoding/json"
	"testing"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waMsgApplication"
	waTypes "go.mau.fi/whatsmeow/types"
	"google.golang.org/protobuf/proto"
)

func TestAnAnswerKeepsItsNote(t *testing.T) {
	packed, err := proto.Marshal(secretAnswer("me too", "tired", 5))
	if err != nil {
		t.Fatal(err)
	}
	news, err := whatsmeow.DecodeFBApplication(&waMsgApplication.MessageApplication{Payload: &waMsgApplication.MessageApplication_Payload{
		Content: &waMsgApplication.MessageApplication_Payload_SubProtocol{SubProtocol: &waMsgApplication.MessageApplication_SubProtocolPayload{
			SubProtocol: &waMsgApplication.MessageApplication_SubProtocolPayload_Armadillo{Armadillo: &waCommon.SubProtocol{Payload: packed, Version: proto.Int32(whatsmeow.FBArmadilloMessageVersion)}},
		}},
	}})
	if err != nil {
		t.Fatal(err)
	}
	e := open(t)
	chat := waTypes.JID{User: "200", Server: waTypes.MessengerServer}
	news.Info = encrypted("9", mai, chat, 7, words("")).Info
	if !e.takeSecret(&news) {
		t.Fatal("was not stored")
	}
	if list := messages(t, e, mai); len(list) != 1 || list[0].Text != "me too" || list[0].Quote != "tired" || list[0].Kind != kindText {
		t.Errorf("%+v", list)
	}
}

func TestOnlyNotesThatTakeAnswersGetOne(t *testing.T) {
	e := open(t)
	e.take(people())
	_ = e.keepPeople([]trayPerson{{id: mai, bucket: 1, up: true}, {id: tuan, bucket: 2, up: true}}, map[int64]note{1: {text: "hi"}, 2: {text: "hey", story: "x"}}, true)
	for _, person := range []string{"200", "300", "999"} { // the second one could, but there is no connection
		if e.AnswerNote(person, "hello", false) == nil {
			t.Error(person)
		}
	}
	text, _ := json.Marshal(storyAnswer("x", "❤️", true))
	if string(text) != `{"lightweight_reaction_actions":{"offsets":[0],"reaction":"❤️"},"message":"❤️","story_id":"x","story_reply_type":"LIGHT_WEIGHT"}` {
		t.Error(string(text))
	}
}
