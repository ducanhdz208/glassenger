package engine

import (
	"bytes"
	"context"
	"crypto/sha256"
	"database/sql"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"image"
	_ "image/jpeg"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waCommon"
	"go.mau.fi/whatsmeow/proto/waConsumerApplication"
	"go.mau.fi/whatsmeow/proto/waMediaTransport"
	"google.golang.org/protobuf/proto"

	"go.mau.fi/mautrix-meta/pkg/messagix"
	"go.mau.fi/mautrix-meta/pkg/messagix/httpclient"
	"go.mau.fi/mautrix-meta/pkg/messagix/methods"
	"go.mau.fi/mautrix-meta/pkg/messagix/table"
)

const jpeg = "image/jpeg"

// pictureFile is where the opened picture of a message lies, whether it was fetched or is one's own.
func (e *Engine) pictureFile(chat, id string) string {
	name := sha256.Sum256([]byte(chat + "/" + id))
	return filepath.Join(e.pictures, hex.EncodeToString(name[:16]))
}

func (e *Engine) keepPicture(file string, data []byte) error {
	if err := os.MkdirAll(e.pictures, 0o700); err != nil {
		return err
	}
	// Under another name first, or a picture that was cut off would pass for a whole one.
	if err := os.WriteFile(file+".part", data, 0o600); err != nil {
		return err
	}
	return os.Rename(file+".part", file)
}

// SendPictures puts JPEG files, one per line, into a chat. They appear there at once and go out one after the other, so that they
// arrive in this order. The first one carries the answer to another message, if there is one.
func (e *Engine) SendPictures(chat, files, replyToID string) error {
	replyToID, _, _ = strings.Cut(replyToID, "#")
	id := number(chat)
	kind := e.kindOf(id)
	var ready []message
	now := time.Now().UnixMilli()
	for i, file := range strings.Split(files, "\n") {
		data, err := os.ReadFile(file)
		if err != nil {
			return errors.New("the picture could not be read")
		}
		shape, _, err := image.DecodeConfig(bytes.NewReader(data))
		if err != nil {
			return errors.New("the picture could not be read")
		}
		m := e.outgoing(id, kind, now+int64(i))
		m.Kind, m.URL, m.Width, m.Height = kindPhoto, secretURL+m.ID, int64(shape.Width), int64(shape.Height)
		if i == 0 {
			m.ReplyID = replyToID
		}
		if err = e.keepPicture(e.pictureFile(chat, m.ID), data); err != nil {
			return errors.New("there is no room for the picture")
		}
		e.writing.Lock()
		err = e.store.putMessage(m, kind)
		e.writing.Unlock()
		if err != nil {
			return fmt.Errorf("could not store the message: %w", err)
		}
		ready = append(ready, m)
	}
	e.listener.Changed("messages", chat)
	e.listener.Changed("chats", "")
	go e.guard("sending", func() {
		for _, m := range ready {
			e.deliver(m, kind)
		}
	})
	return nil
}

// uploadOpen gives a picture to Facebook and tells its number there.
func (e *Engine) uploadOpen(ctx context.Context, client *messagix.Client, m message) (int64, error) {
	data, err := os.ReadFile(e.pictureFile(strconv.FormatInt(m.Chat, 10), m.ID))
	if err != nil {
		return 0, errors.New("the picture is not on the phone any more")
	}
	answer, err := client.GetHTTP().SendMercuryUploadRequest(ctx, m.Chat, &httpclient.MercuryUploadMedia{Filename: "image.jpg", MimeType: jpeg, MediaData: data})
	if err != nil {
		return 0, fmt.Errorf("the picture was not taken: %w", err)
	}
	if answer.Payload.RealMetadata == nil || answer.Payload.RealMetadata.GetFbId() == 0 {
		return 0, errors.New("Facebook gave no number for the picture")
	}
	return answer.Payload.RealMetadata.GetFbId(), nil
}

// uploadSecret encrypts a picture and gives it to Facebook, which can't open it. The key goes into the message.
func (e *Engine) uploadSecret(ctx context.Context, secret *whatsmeow.Client, m message) (*waConsumerApplication.ConsumerApplication_Content, error) {
	chat := strconv.FormatInt(m.Chat, 10)
	data, err := os.ReadFile(e.pictureFile(chat, m.ID))
	if err != nil {
		return nil, errors.New("the picture is not on the phone any more")
	}
	up, err := secret.Upload(ctx, data, whatsmeow.MediaImage)
	if err != nil {
		return nil, fmt.Errorf("the picture was not taken: %w", err)
	}
	// Remembered, so that it can be fetched again when the phone has tidied it away.
	if text, err := json.Marshal(media{Kind: "image", Path: up.DirectPath, Object: up.ObjectID, Key: up.MediaKey, SHA: up.FileSHA256, Enc: up.FileEncSHA256}); err == nil {
		e.writing.Lock()
		_ = e.store.write(func(tx *sql.Tx) error {
			_, err := tx.Exec(`INSERT INTO orbit_media VALUES (?, ?, ?) ON CONFLICT (chat, id) DO UPDATE SET data = excluded.data`, m.Chat, m.ID, string(text))
			return err
		})
		e.writing.Unlock()
	}
	return imageContent(up, len(data), m.Width, m.Height)
}

func imageContent(up whatsmeow.UploadResponse, size int, width, height int64) (*waConsumerApplication.ConsumerApplication_Content, error) {
	small, low := width, height
	if longest := max(width, height); longest > 400 {
		small, low = max(1, width*400/longest), max(1, height*400/longest)
	}
	picture := &waConsumerApplication.ConsumerApplication_ImageMessage{Caption: &waCommon.MessageText{}}
	err := picture.Set(&waMediaTransport.ImageTransport{
		Integral: &waMediaTransport.ImageTransport_Integral{Transport: &waMediaTransport.WAMediaTransport{
			Integral: &waMediaTransport.WAMediaTransport_Integral{
				FileSHA256: up.FileSHA256, MediaKey: up.MediaKey, FileEncSHA256: up.FileEncSHA256, DirectPath: &up.DirectPath, MediaKeyTimestamp: proto.Int64(time.Now().Unix()),
			},
			Ancillary: &waMediaTransport.WAMediaTransport_Ancillary{
				FileLength: proto.Uint64(uint64(size)), Mimetype: proto.String(jpeg), ObjectID: &up.ObjectID,
				// Messenger on phones shows no picture without this, says mautrix-meta.
				Thumbnail: &waMediaTransport.WAMediaTransport_Ancillary_Thumbnail{ThumbnailWidth: proto.Uint32(uint32(small)), ThumbnailHeight: proto.Uint32(uint32(low))},
			},
		}},
		Ancillary: &waMediaTransport.ImageTransport_Ancillary{Width: proto.Uint32(uint32(width)), Height: proto.Uint32(uint32(height))},
	})
	if err != nil {
		return nil, err
	}
	return &waConsumerApplication.ConsumerApplication_Content{Content: &waConsumerApplication.ConsumerApplication_Content_ImageMessage{ImageMessage: picture}}, nil
}

// outgoing is a message that is about to be sent, still without anything in it.
func (e *Engine) outgoing(chat int64, kind table.ThreadType, at int64) message {
	otid := methods.GenerateEpochID()
	m := message{Chat: chat, Sender: e.store.self, TS: at, State: stateSending}
	if kind.IsWhatsApp() {
		m.ID = strconv.FormatInt(otid&^deviceKindBits, 10)
	} else {
		m.OTID = strconv.FormatInt(otid, 10)
		m.ID = "local:" + m.OTID
	}
	return m
}

// kindOf tells what kind of chat it is, and asks Facebook when it is not in the list.
func (e *Engine) kindOf(chat int64) table.ThreadType {
	kind, _ := e.store.chatType(chat)
	if kind == table.UNKNOWN_THREAD_TYPE {
		e.meet(chat)
		kind, _ = e.store.chatType(chat)
	}
	return kind
}
