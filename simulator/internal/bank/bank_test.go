package bank

import (
	"context"
	"crypto/rand"
	"errors"
	"os"
	"path/filepath"
	"sync"
	"testing"
	"time"

	"qurbpay/simulator/internal/message"
)

type lab struct {
	*testing.T
	bank  *Bank
	phone Enrolment
	path  string
	mu    sync.Mutex
	time  time.Time
}

func (l *lab) now() time.Time {
	l.mu.Lock()
	defer l.mu.Unlock()
	return l.time
}

func (l *lab) advance(d time.Duration) {
	l.mu.Lock()
	defer l.mu.Unlock()
	l.time = l.time.Add(d)
}

// newLab gives payer@sandbox 1,000 rupees and shop@sandbox nothing.
func newLab(t *testing.T) *lab {
	l := &lab{T: t, time: time.Unix(1_800_000_000, 0), path: filepath.Join(t.TempDir(), "test.db")}
	limits := DefaultLimits
	limits.Burst = 1000
	l.open(limits)
	l.must(l.bank.OpenAccount(t.Context(), "payer@sandbox", 1_000_00))
	l.must(l.bank.OpenAccount(t.Context(), "shop@sandbox", 0))
	var err error
	l.phone, err = l.bank.Enrol(t.Context(), "phone", "payer@sandbox")
	l.must(err)
	t.Cleanup(func() { l.bank.Close() })
	return l
}

func (l *lab) open(limits Limits) {
	l.Helper()
	var err error
	l.bank, err = Open(context.Background(), l.path, limits, l.now)
	l.must(err)
}

func (l *lab) must(err error) {
	l.Helper()
	if err != nil {
		l.Fatal(err)
	}
}

func newTxn() (id message.TxnID) {
	rand.Read(id[:])
	return id
}

func (l *lab) pay(amount uint32) message.Pay {
	return message.Pay{
		Txn: newTxn(), IssuedAt: uint32(l.now().Unix()), TTLSeconds: 600, AmountPaise: amount, Payee: "shop@sandbox",
	}
}

func (l *lab) seal(p message.Pay) string {
	l.Helper()
	text, _, err := p.Seal(l.phone.ToBankKey, l.phone.Device)
	l.must(err)
	return text
}

func (l *lab) send(text string) message.Result {
	l.Helper()
	reply, err := l.bank.Handle(context.Background(), text)
	l.must(err)
	sealedReply, err := message.Parse(reply)
	l.must(err)
	result, err := sealedReply.OpenResult(l.phone.ToPhoneKey)
	l.must(err)
	request, _ := message.Parse(text)
	if result.InReplyTo != request.Nonce {
		l.Fatal("reply is not tied to its request")
	}
	return result
}

func (l *lab) status(txn message.TxnID) message.Result {
	l.Helper()
	s := message.Status{Txn: txn, IssuedAt: uint32(l.now().Unix()), TTLSeconds: 60}
	text, _, err := s.Seal(l.phone.ToBankKey, l.phone.Device)
	l.must(err)
	return l.send(text)
}

func (l *lab) expect(got message.Result, outcome message.Outcome, reason message.Reason) {
	l.Helper()
	if got.Outcome != outcome || got.Reason != reason {
		l.Fatalf("got outcome %d reason %d, want %d %d", got.Outcome, got.Reason, outcome, reason)
	}
}

func (l *lab) expectShop(want int64) {
	l.Helper()
	got, err := l.bank.Balance(context.Background(), "shop@sandbox")
	l.must(err)
	if got != want {
		l.Fatalf("shop has %d paise, want %d", got, want)
	}
	l.must(l.bank.Verify(context.Background()))
}

func TestPaymentAndStatus(t *testing.T) {
	l := newLab(t)
	p := l.pay(1050)
	l.expect(l.status(p.Txn), message.NotFound, 0)
	l.expect(l.send(l.seal(p)), message.Success, 0)
	l.expect(l.status(p.Txn), message.Success, 0)
	l.expectShop(1050)
}

func TestSameSMSDeliveredManyTimesAtOnceChargesOnce(t *testing.T) {
	l := newLab(t)
	p := l.pay(100)
	text := l.seal(p)
	var wg sync.WaitGroup
	for i := range 50 {
		wg.Go(func() {
			// Half are exact copies and half are the same payment encrypted again.
			if i%2 == 0 {
				text := l.seal(p)
				l.expect(l.send(text), message.Success, 0)
				return
			}
			l.expect(l.send(text), message.Success, 0)
		})
	}
	wg.Wait()
	l.expectShop(100)
}

func TestConcurrentPaymentsCannotOverspend(t *testing.T) {
	l := newLab(t)
	var wg sync.WaitGroup
	for range 30 {
		wg.Go(func() { l.send(l.seal(l.pay(90_00))) })
	}
	wg.Wait()
	l.expectShop(11 * 90_00) // 1,000 rupees covers eleven payments of 90.
}

// The command-line tool may run while the server does.
func TestTwoProgramsCanShareTheBooks(t *testing.T) {
	l := newLab(t)
	other, err := Open(t.Context(), l.path, l.bank.limits, l.now)
	l.must(err)
	defer other.Close()
	var wg sync.WaitGroup
	for i := range 60 {
		b := l.bank
		if i%2 == 0 {
			b = other
		}
		text := l.seal(l.pay(90_00))
		wg.Go(func() {
			if _, err := b.Handle(context.Background(), text); err != nil {
				t.Error(err)
			}
		})
	}
	wg.Wait()
	l.expectShop(11 * 90_00)
}

func TestReusedIDWithDifferentContentIsAConflict(t *testing.T) {
	l := newLab(t)
	p := l.pay(100)
	l.send(l.seal(p))
	p.AmountPaise = 200
	l.expect(l.send(l.seal(p)), message.Conflict, 0)
	l.expect(l.status(p.Txn), message.Success, 0)
	l.expectShop(100)
}

func TestLateMessageIsRefusedForGood(t *testing.T) {
	l := newLab(t)
	onTime, late := l.pay(100), l.pay(100)
	l.advance(600 * time.Second)
	l.expect(l.send(l.seal(onTime)), message.Success, 0)
	l.advance(time.Second)
	l.expect(l.send(l.seal(late)), message.Failed, message.Expired)
	l.expect(l.send(l.seal(onTime)), message.Success, 0) // A late copy of a finished payment repeats its answer.
	l.expectShop(100)
}

func TestRefusedMessageCannotSucceedWhenReplayedLater(t *testing.T) {
	l := newLab(t)
	early := l.pay(100)
	early.IssuedAt += 300
	text := l.seal(early)
	l.expect(l.send(text), message.Failed, message.ClockAhead)
	l.advance(5 * time.Minute)
	l.expect(l.send(text), message.Failed, message.ClockAhead)
	l.expectShop(0)
}

func TestNotFoundAfterExpiryIsFinal(t *testing.T) {
	l := newLab(t)
	p := l.pay(100)
	l.advance(601 * time.Second)
	answer := l.status(p.Txn)
	l.expect(answer, message.NotFound, 0)
	if int64(answer.IssuedAt) <= p.ExpiresAt() {
		t.Fatal("phone could not tell that this answer is final")
	}
	l.expect(l.send(l.seal(p)), message.Failed, message.Expired)
	l.expectShop(0)
}

func TestRefusals(t *testing.T) {
	l := newLab(t)
	for payee, reason := range map[string]message.Reason{
		"nobody@sandbox": message.InvalidPayee,
		"payer@sandbox":  message.InvalidPayee,
		"issuer@sandbox": message.InvalidPayee,
	} {
		p := l.pay(100)
		p.Payee = payee
		l.expect(l.send(l.seal(p)), message.Failed, reason)
	}
	l.expect(l.send(l.seal(l.pay(1_000_01))), message.Failed, message.InsufficientBalance)
	l.expect(l.send(l.seal(l.pay(5_000_01))), message.Failed, message.LimitExceeded)
	l.expectShop(0)
}

func TestDailyLimitResetsAfterADay(t *testing.T) {
	l := newLab(t)
	l.bank.limits.PerDayPaise = 500_00
	l.expect(l.send(l.seal(l.pay(500_00))), message.Success, 0)
	l.expect(l.send(l.seal(l.pay(1))), message.Failed, message.LimitExceeded)
	l.advance(24*time.Hour + time.Second)
	l.expect(l.send(l.seal(l.pay(1))), message.Success, 0)
	l.expectShop(500_01)
}

func TestReversalReturnsMoneyOnce(t *testing.T) {
	l := newLab(t)
	p := l.pay(100)
	before := l.send(l.seal(p))
	l.must(l.bank.Reverse(t.Context(), l.phone.Device, p.Txn))
	after := l.status(p.Txn)
	l.expect(after, message.Reversed, 0)
	if after.Version <= before.Version {
		t.Fatal("phone could not tell which answer is newer")
	}
	if l.bank.Reverse(t.Context(), l.phone.Device, p.Txn) == nil {
		t.Fatal("reversed twice")
	}
	l.expect(l.send(l.seal(p)), message.Reversed, 0)
	l.expectShop(0)
}

func TestReversalFailsCleanlyWhenTheMoneyIsGone(t *testing.T) {
	l := newLab(t)
	p := l.pay(100)
	l.send(l.seal(p))
	shop, err := l.bank.Enrol(t.Context(), "shop phone", "shop@sandbox")
	l.must(err)
	spend := l.pay(60)
	spend.Payee = "payer@sandbox"
	text, _, err := spend.Seal(shop.ToBankKey, shop.Device)
	l.must(err)
	_, err = l.bank.Handle(t.Context(), text)
	l.must(err)
	if l.bank.Reverse(t.Context(), l.phone.Device, p.Txn) == nil {
		t.Fatal("reversed without funds")
	}
	l.expect(l.status(p.Txn), message.Success, 0)
	l.expectShop(40)
}

func TestUnauthenticMessagesGetNoAnswer(t *testing.T) {
	l := newLab(t)
	p := l.pay(100)
	wrongKey, _, err := p.Seal(l.phone.ToPhoneKey, l.phone.Device)
	l.must(err)
	unknownDevice, _, err := p.Seal(l.phone.ToBankKey, l.phone.Device+1)
	l.must(err)
	stale := message.Status{Txn: p.Txn, IssuedAt: uint32(l.now().Unix()) - 61, TTLSeconds: 60}
	staleStatus, _, err := stale.Seal(l.phone.ToBankKey, l.phone.Device)
	l.must(err)
	for name, text := range map[string]string{
		"not ours": "hello", "empty": "", "wrong key": wrongKey, "unknown device": unknownDevice, "stale status": staleStatus,
	} {
		if reply, err := l.bank.Handle(t.Context(), text); !errors.Is(err, ErrDiscarded) || reply != "" {
			t.Errorf("%s: got %q, %v", name, reply, err)
		}
	}
	l.must(l.bank.Revoke(t.Context(), l.phone.Device))
	fresh := message.Status{Txn: p.Txn, IssuedAt: uint32(l.now().Unix()), TTLSeconds: 60}
	freshStatus, _, err := fresh.Seal(l.phone.ToBankKey, l.phone.Device)
	l.must(err)
	for name, text := range map[string]string{"payment": l.seal(p), "status": freshStatus} {
		if _, err := l.bank.Handle(t.Context(), text); !errors.Is(err, ErrDiscarded) {
			t.Errorf("%s from revoked device: got %v", name, err)
		}
	}
	l.expectShop(0)
}

func TestOneDeviceCannotSeeAnothersPayment(t *testing.T) {
	l := newLab(t)
	p := l.pay(100)
	l.send(l.seal(p))
	other, err := l.bank.Enrol(t.Context(), "other", "shop@sandbox")
	l.must(err)
	l.phone = other
	l.expect(l.status(p.Txn), message.NotFound, 0)
}

func TestRateLimitDropsWithoutEffectAndRecovers(t *testing.T) {
	l := newLab(t)
	l.bank.limiter = newLimiter(2, 3*time.Second)
	l.send(l.seal(l.pay(1)))
	l.send(l.seal(l.pay(1)))
	dropped := l.pay(1)
	if _, err := l.bank.Handle(t.Context(), l.seal(dropped)); !errors.Is(err, ErrRateLimited) {
		t.Fatalf("got %v", err)
	}
	l.expectShop(2)
	l.advance(3 * time.Second)
	l.expect(l.send(l.seal(dropped)), message.Success, 0)
	l.expectShop(3)
}

func TestReopeningKeepsOutcomesAndPrivateFile(t *testing.T) {
	l := newLab(t)
	p := l.pay(100)
	l.send(l.seal(p))
	for _, suffix := range []string{"", "-wal", "-shm"} {
		info, err := os.Stat(l.path + suffix)
		l.must(err)
		if info.Mode().Perm() != 0o600 {
			t.Errorf("%q has permissions %o", suffix, info.Mode().Perm())
		}
	}
	l.must(l.bank.Close())
	l.open(DefaultLimits)
	l.expect(l.send(l.seal(p)), message.Success, 0)
	l.expectShop(100)
}

func TestHistoryCannotBeRewritten(t *testing.T) {
	l := newLab(t)
	l.send(l.seal(l.pay(100)))
	for _, query := range []string{
		"UPDATE ledger_entry SET amount_paise = 1", "DELETE FROM ledger_entry",
		"UPDATE audit_event SET event = ''", "DELETE FROM audit_event",
	} {
		if _, err := l.bank.db.Exec(query); err == nil {
			t.Errorf("allowed: %s", query)
		}
	}
}

func TestVerifyNoticesTampering(t *testing.T) {
	for name, query := range map[string]string{
		"balance": "UPDATE account SET balance_paise = balance_paise + 1 WHERE vpa = 'shop@sandbox'",
		"outcome": "UPDATE payment SET outcome = 2",
		"amount":  "UPDATE payment SET amount_paise = 1",
	} {
		l := newLab(t)
		l.send(l.seal(l.pay(100)))
		_, err := l.bank.db.Exec(query)
		l.must(err)
		if l.bank.Verify(t.Context()) == nil {
			t.Errorf("%s: not noticed", name)
		}
	}
}
