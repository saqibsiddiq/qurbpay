package bank

import (
	"sync"
	"time"

	"qurbpay/simulator/internal/message"
)

// limiter is a token bucket per enrolled device. Only authenticated devices get an entry, so it cannot be flooded.
type limiter struct {
	mu      sync.Mutex
	burst   float64
	perSec  float64
	buckets map[message.DeviceID]bucket
}

type bucket struct {
	tokens float64
	at     time.Time
}

func newLimiter(burst int, refill time.Duration) *limiter {
	return &limiter{
		burst:   float64(burst),
		perSec:  1 / refill.Seconds(),
		buckets: map[message.DeviceID]bucket{},
	}
}

func (l *limiter) allow(device message.DeviceID, now time.Time) bool {
	l.mu.Lock()
	defer l.mu.Unlock()
	b, seen := l.buckets[device]
	if !seen {
		b = bucket{tokens: l.burst, at: now}
	}
	if elapsed := now.Sub(b.at).Seconds(); elapsed > 0 {
		b.tokens = min(l.burst, b.tokens+elapsed*l.perSec)
		b.at = now
	}
	allowed := b.tokens >= 1
	if allowed {
		b.tokens--
	}
	l.buckets[device] = b
	return allowed
}
