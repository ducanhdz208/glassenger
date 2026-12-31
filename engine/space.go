package engine

import (
	"errors"
	"io/fs"
	"os"
	"path/filepath"
	"strconv"
	"strings"
)

// How much of the phone Glassenger takes, and giving back what can be had again.

// Space is what is stored, in bytes: the messages, and the pictures and files that can be fetched again.
type Space struct {
	Messages int64 `json:"messages"`
	Files    int64 `json:"files"`
}

// Room tells as JSON how much the messages take, and how much ClearFiles would free.
func (e *Engine) Room() (string, error) {
	var space Space
	database := filepath.Join(filepath.Dir(e.pictures), "glassenger.db")
	for _, ending := range []string{"", "-wal", "-shm"} {
		if info, err := os.Stat(database + ending); err == nil {
			space.Messages += info.Size()
		}
	}
	files, err := e.fetchable()
	for _, size := range files {
		space.Files += size
	}
	return toJSON(space), err
}

// ClearFiles takes the pictures and files off the phone that Messenger still has. They are fetched again when somebody looks at them.
func (e *Engine) ClearFiles() error {
	files, err := e.fetchable()
	if err != nil {
		e.log.Err(err).Msg("Could not tell which files can go")
		return errors.New("The files could not be cleared")
	}
	for path := range files {
		if err := os.Remove(path); err != nil && !errors.Is(err, fs.ErrNotExist) {
			e.log.Err(err).Msg("Could not remove a file")
			return errors.New("Some files could not be cleared")
		}
	}
	return nil
}

// fetchable are the files that can be had again, with their sizes. Only what is named here is ever removed: the files of a message that has
// gone out or come in, and that says where Facebook keeps it. What is being sent or was not sent exists nowhere else, and what may be looked
// at one time is left alone.
func (e *Engine) fetchable() (map[string]int64, error) {
	rows, err := e.store.db.Query(`
		SELECT m.chat, m.id, m.url, m.play, m.thumb, m.reply_url, k.data IS NOT NULL, t.data IS NOT NULL FROM glassenger_messages m
			LEFT JOIN glassenger_media k ON k.chat = m.chat AND k.id = m.id
			LEFT JOIN glassenger_media t ON t.chat = m.chat AND t.id = m.id || ?1
		WHERE m.state = ?2 AND m.once = 0 AND (m.kind <> ?3 OR m.thumb <> '' OR m.reply_url <> '')`, thumbMark, stateSent, kindText)
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	there := func(address string) bool {
		return strings.HasPrefix(address, "https://") || strings.HasPrefix(address, detourPath)
	}
	gone := make(map[string]bool)
	for rows.Next() {
		var chat int64
		var id, url, play, thumb, reply string
		var sealed, sealedThumb bool
		if err = rows.Scan(&chat, &id, &url, &play, &thumb, &reply, &sealed, &sealedThumb); err != nil {
			return nil, err
		}
		in := strconv.FormatInt(chat, 10)
		if _, busy := e.under.Load(in + "/" + id); busy {
			continue
		}
		if sealed || there(url) {
			gone[e.pictureFile(in, id)] = true
		}
		if sealed || there(url) || play != "" {
			gone[e.wholeFile(in, id)] = true
		}
		if sealedThumb || there(thumb) {
			gone[e.pictureFile(in, id+thumbMark)] = true
		}
		if there(reply) {
			gone[e.pictureFile(in, id+replyMark)] = true
		}
	}
	if err = rows.Err(); err != nil {
		return nil, err
	}
	files := make(map[string]int64)
	found, err := os.ReadDir(e.pictures)
	if errors.Is(err, fs.ErrNotExist) {
		return files, nil
	} else if err != nil {
		return nil, err
	}
	for _, file := range found {
		path := filepath.Join(e.pictures, file.Name())
		if info, err := file.Info(); err == nil && gone[path] {
			files[path] = info.Size()
		}
	}
	return files, nil
}
