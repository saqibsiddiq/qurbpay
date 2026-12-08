package bank

import (
	"errors"
	"math/rand/v2"
	"testing"
	"time"

	"qurbpay/simulator/internal/message"
)

// fakePhone follows the rules the Android client must follow: it sends each payment once, then only asks for status.
type fakePhone struct {
	*lab
	pay     message.Pay
	sent    map[message.Nonce]bool
	outcome message.Outcome // Zero while unknown.
	version uint32
}

func (p *fakePhone) receive(text string) {
	sealed, err := message.Parse(text)
	if err != nil {
		return
	}
	r, err := sealed.OpenResult(p.phone.ToPhoneKey)
	if err != nil || r.Txn != p.pay.Txn || !p.sent[r.InReplyTo] {
		return
	}
	switch r.Outcome {
	case message.NotFound:
		if p.outcome == 0 && int64(r.IssuedAt) > p.pay.ExpiresAt() {
			p.outcome = message.Failed
		}
	case message.Success, message.Failed, message.Reversed:
		if r.AmountPaise == p.pay.AmountPaise && r.Version > p.version {
			if p.outcome == message.Failed && r.Outcome != message.Failed {
				p.Error("user was told the payment failed, but it went through")
			}
			p.outcome, p.version = r.Outcome, r.Version
		}
	}
}

type sms struct {
	text    string
	toBank  bool
	phone   *fakePhone
	arrives time.Time
}

// TestUnreliableNetwork loses 30% of messages, duplicates 30% and delays each by up to 20 minutes,
// which is longer than a payment stays valid.
func TestUnreliableNetwork(t *testing.T) {
	const payments, amount = 400, 10
	l := newLab(t)
	l.bank.limiter = newLimiter(1_000_000, time.Second)
	random := rand.New(rand.NewPCG(1, 2))
	var inFlight []sms
	var lost, duplicated, delivered int
	post := func(m sms) {
		copies := 1
		switch n := random.IntN(10); {
		case n < 3:
			copies = 0
			lost++
		case n < 6:
			copies = 2
			duplicated++
		}
		for range copies {
			m.arrives = l.now().Add(time.Duration(random.IntN(1200)) * time.Second)
			inFlight = append(inFlight, m)
		}
	}

	var phones []*fakePhone
	for range payments {
		p := &fakePhone{lab: l, pay: l.pay(amount), sent: map[message.Nonce]bool{}}
		phones = append(phones, p)
		text, nonce, err := p.pay.Seal(l.phone.ToBankKey, l.phone.Device)
		l.must(err)
		p.sent[nonce] = true
		post(sms{text: text, toBank: true, phone: p})
	}
	unknown := payments
	for round := 0; unknown > 0; round++ {
		if round == 500 {
			t.Fatalf("%d payments never resolved", unknown)
		}
		l.advance(time.Minute)
		var waiting []sms
		arrived := inFlight
		inFlight = nil
		for _, m := range arrived {
			if m.arrives.After(l.now()) {
				waiting = append(waiting, m)
				continue
			}
			delivered++
			if !m.toBank {
				m.phone.receive(m.text)
				continue
			}
			reply, err := l.bank.Handle(t.Context(), m.text)
			if errors.Is(err, ErrDiscarded) {
				continue // A status request that arrived too late.
			}
			l.must(err)
			post(sms{text: reply, phone: m.phone})
		}
		inFlight = append(inFlight, waiting...)
		unknown = 0
		for _, p := range phones {
			if p.outcome != 0 {
				continue
			}
			unknown++
			if round%4 == 3 {
				s := message.Status{Txn: p.pay.Txn, IssuedAt: uint32(l.now().Unix()), TTLSeconds: 1200}
				text, nonce, err := s.Seal(l.phone.ToBankKey, l.phone.Device)
				l.must(err)
				p.sent[nonce] = true
				post(sms{text: text, toBank: true, phone: p})
			}
		}
	}

	// Deliver everything still on its way, so that late copies get their chance to do harm.
	l.advance(time.Hour)
	for _, m := range inFlight {
		if m.toBank {
			if _, err := l.bank.Handle(t.Context(), m.text); err != nil && !errors.Is(err, ErrDiscarded) {
				t.Fatal(err)
			}
		} else {
			m.phone.receive(m.text)
		}
	}
	var paid int64
	for _, p := range phones {
		if p.outcome == message.Success {
			paid++
		}
		truth := l.status(p.pay.Txn)
		if (truth.Outcome == message.Success) != (p.outcome == message.Success) {
			t.Errorf("phone believes %d but bank says %d", p.outcome, truth.Outcome)
		}
	}
	t.Logf("%d paid, %d failed; %d messages delivered, %d lost, %d duplicated", paid, payments-paid, delivered, lost, duplicated)
	if paid == 0 || paid == payments {
		t.Error("the network should have caused both outcomes")
	}
	l.expectShop(paid * amount)
}
