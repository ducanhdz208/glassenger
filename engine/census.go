package engine

import (
	"context"
	"fmt"
	"sort"
	"strings"
	"time"
)

// census counts the chats that are shown and those that are not, and why, for finding out where one has gone.
func (e *Engine) census() string {
	list, err := e.store.chats()
	if err != nil {
		return "chats: " + plain(err)
	}
	rows, err := e.store.db.Query(`
		SELECT CASE WHEN activity = 0 THEN 'silent ' ELSE '' END || folder || ' type ' || type, count(*) FROM orbit_chats c
		WHERE activity = 0 OR (folder IN ` + hidden + ` AND NOT ` + lonely + `) OR type NOT IN (0, 1, 2, 3, 5, 7, 8, 13, 15, 16, 18, 21, 23, 27, 102, 150, 152, 154, 201) GROUP BY 1 ORDER BY 2 DESC LIMIT 14`)
	if err != nil {
		return "chats: " + plain(err)
	}
	defer rows.Close()
	var others []string
	for rows.Next() {
		var what string
		var count int
		if rows.Scan(&what, &count) == nil {
			others = append(others, fmt.Sprintf("%s: %d", what, count))
		}
	}
	// Whether Facebook names the colours of chats at all, and which one stands for none.
	colours := map[int64]int{}
	for _, chat := range list {
		colours[chat.ThemeColor&0xffffff]++
	}
	var told []string
	for colour, count := range colours {
		told = append(told, fmt.Sprintf("%06x: %d", colour, count))
	}
	sort.Strings(told)
	return fmt.Sprintf("chats shown: %d, others: %s, colors: %s", len(list), strings.Join(others, ", "), strings.Join(told, ", "))
}

// moreAtOnce asks for two more pages of the list by itself. The first page is short, and a chat that is not in it seems to be missing.
func (e *Engine) moreAtOnce(ctx context.Context) {
	for range 2 {
		select {
		case <-ctx.Done():
			return
		case <-time.After(4 * time.Second):
		}
		if e.isAway() || e.More() != nil {
			return
		}
	}
}
