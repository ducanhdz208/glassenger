package engine

import (
	"fmt"
	"slices"
	"sync"
	"time"
)

// pace remembers how long the last messages took, for the technical log: "slow" is hard to look into without a number.
type pace struct {
	lock     sync.Mutex
	out, in  []time.Duration
	late     int // how many came in more than a minute after they were said, which is so for all that were waiting
	received int
	lifts    []time.Duration // of pictures, videos and files, with how many bytes each second
	speeds   []int64
}

const paceOf = 40 // the latest ones count

func (p *pace) sent(took time.Duration) {
	p.lock.Lock()
	defer p.lock.Unlock()
	p.out = latest(p.out, took)
}

// came takes a live message of somebody else. Its time has whole seconds, so this is no more exact than that.
func (p *pace) came(said time.Time) {
	took := max(0, time.Since(said))
	p.lock.Lock()
	defer p.lock.Unlock()
	p.received++
	if took > time.Minute {
		p.late++
		return
	}
	p.in = latest(p.in, took)
}

func latest[T any](list []T, one T) []T {
	list = append(list, one)
	return list[max(0, len(list)-paceOf):]
}

// lifted takes something that was uploaded.
func (p *pace) lifted(size int64, took time.Duration) {
	p.lock.Lock()
	defer p.lock.Unlock()
	p.lifts = latest(p.lifts, took)
	p.speeds = latest(p.speeds, int64(float64(size)/max(took.Seconds(), 0.001)))
}

func (p *pace) String() string {
	p.lock.Lock()
	defer p.lock.Unlock()
	speed := ""
	if len(p.speeds) > 0 {
		speed = fmt.Sprintf(" with %d KB each second", slices.Sorted(slices.Values(p.speeds))[len(p.speeds)/2]/1000)
	}
	return fmt.Sprintf("pace: sending %s; uploading %s%s; coming in %s, %d of %d had waited for longer than a minute", middle(p.out), middle(p.lifts), speed, middle(p.in), p.late, p.received)
}

func middle(list []time.Duration) string {
	if len(list) == 0 {
		return "not measured"
	}
	sorted := slices.Sorted(slices.Values(list))
	return fmt.Sprintf("%d ms in the middle, %d at most", sorted[len(sorted)/2].Milliseconds(), sorted[len(sorted)-1].Milliseconds())
}
