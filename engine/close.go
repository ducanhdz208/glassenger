package engine

import (
	"math"
	"time"
)

const (
	closeDays = 35 // how far back it counts
	closeHalf = 7  // after so many days a message counts half
)

type closeness struct {
	at   time.Time
	list map[int64]float64
}

// closest tells how much was said lately in each chat. What one said oneself counts most, and what others say only as far as one
// takes part: a loud group is not a close one. It is counted anew once a minute.
func (s *archive) closest(now time.Time) map[int64]float64 {
	s.closeLock.Lock()
	defer s.closeLock.Unlock()
	if s.close.list != nil && now.Sub(s.close.at) < time.Minute {
		return s.close.list
	}
	rows, err := s.db.Query(`
		SELECT chat, sender = ?1, (?2 - ts) / 86400000 AS days, count(*) FROM glassenger_messages
		WHERE ts > ?2 - ?3 * 86400000 AND kind <> ?4 GROUP BY 1, 2, 3`, s.self.Load(), now.UnixMilli(), closeDays, kindInfo)
	if err != nil {
		return s.close.list
	}
	defer rows.Close()
	type sides struct{ mine, theirs float64 }
	said := make(map[int64]*sides)
	for rows.Next() {
		var chat int64
		var mine bool
		var days, count float64
		if rows.Scan(&chat, &mine, &days, &count) != nil {
			continue
		}
		if said[chat] == nil {
			said[chat] = &sides{}
		}
		if weight := count * faded(days); mine {
			said[chat].mine += weight
		} else {
			said[chat].theirs += weight
		}
	}
	list := make(map[int64]float64, len(said))
	for chat, one := range said {
		list[chat] = 2*one.mine + min(one.theirs, 2*one.mine+2)
	}
	s.close = closeness{now, list}
	return list
}

// faded is what something still counts after some days.
func faded(days float64) float64 { return math.Pow(0.5, max(0, days)/closeHalf) }
