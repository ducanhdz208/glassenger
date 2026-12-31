package engine

import (
	"database/sql"
	"slices"
	"testing"
)

// A phone that is updated brings the database of 1.9.0 with it.
func TestTheDatabaseOfTheLastVersionOpens(t *testing.T) {
	dir := t.TempDir()
	old, err := sql.Open("sqlite3", "file:"+dir+"/glassenger.db")
	if err != nil {
		t.Fatal(err)
	}
	run := func(query string) {
		if _, err := old.Exec(query); err != nil {
			t.Fatal(query, err)
		}
	}
	run(schema + changes)
	for _, c := range laterColumns {
		if c.table != "glassenger_messages" || !slices.Contains([]string{"mentions", "edits", "once", "lasting"}, c.column) {
			run("ALTER TABLE " + c.table + " ADD COLUMN " + c.column + " " + c.kind)
		}
	}
	run(`INSERT INTO glassenger_chats (id, type, folder, activity) VALUES (200, 15, 'inbox', 5000)`)
	run(`INSERT INTO glassenger_messages (chat, id, sender, ts, kind, text) VALUES (200, '7', 200, 5000, 'Text', 'from before')`)
	_ = old.Close()
	e, err := Open(dir, &quiet{})
	if err != nil {
		t.Fatal(err)
	}
	defer e.store.shut()
	e.store.self.Store(me)
	if list := messages(t, e, mai); len(list) != 1 || list[0].Text != "from before" || list[0].Once != 0 || len(list[0].Mentions) != 0 {
		t.Fatalf("%+v", list)
	}
	if kept(t, e, "glassenger_once") != 0 {
		t.Error("there is nothing to look at once")
	}
}
