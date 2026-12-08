// Package bank is a simulated bank that holds synthetic money only.
package bank

import (
	"bytes"
	"context"
	"crypto/sha256"
	"database/sql"
	"errors"
	"fmt"
	"time"

	"qurbpay/simulator/internal/message"
)

type Limits struct {
	PerPaymentPaise int64
	PerDayPaise     int64
	// ClockSkew is how far ahead of the bank a phone's clock may be.
	ClockSkew time.Duration
	// Burst messages are allowed at once, then one more per Refill.
	Burst  int
	Refill time.Duration
}

var DefaultLimits = Limits{
	PerPaymentPaise: 5_000_00,
	PerDayPaise:     20_000_00,
	ClockSkew:       2 * time.Minute,
	Burst:           20,
	Refill:          3 * time.Second,
}

// ErrDiscarded means the message was not authentic, or too old to answer. The sender must get no reply.
var ErrDiscarded = errors.New("message discarded")

// ErrRateLimited means an authentic message was dropped without any effect.
var ErrRateLimited = errors.New("device sent too many messages")

type Bank struct {
	db      *sql.DB
	now     func() time.Time
	limits  Limits
	limiter *limiter
}

func Open(ctx context.Context, path string, limits Limits, now func() time.Time) (*Bank, error) {
	db, err := openDatabase(ctx, path)
	if err != nil {
		return nil, fmt.Errorf("open database: %w", err)
	}
	return &Bank{db: db, now: now, limits: limits, limiter: newLimiter(limits.Burst, limits.Refill)}, nil
}

func (b *Bank) Close() error { return b.db.Close() }

// Ready reports whether the database can be read.
func (b *Bank) Ready(ctx context.Context) error {
	var accounts int
	return b.db.QueryRowContext(ctx, "SELECT count(*) FROM account").Scan(&accounts)
}

// Handle processes one SMS text and returns the encrypted reply.
func (b *Bank) Handle(ctx context.Context, text string) (string, error) {
	sealed, err := message.Parse(text)
	if err != nil {
		return "", ErrDiscarded
	}
	var toBank, toPhone []byte
	err = b.db.QueryRowContext(ctx,
		"SELECT to_bank_key, to_phone_key FROM device WHERE id = ? AND revoked_at IS NULL", sealed.Device,
	).Scan(&toBank, &toPhone)
	if errors.Is(err, sql.ErrNoRows) {
		return "", ErrDiscarded
	}
	if err != nil {
		return "", err
	}
	request, plaintext, err := sealed.OpenRequest(toBank)
	if err != nil {
		return "", ErrDiscarded
	}
	now := b.now()
	if !b.limiter.allow(sealed.Device, now) {
		return "", ErrRateLimited
	}

	var result message.Result
	switch r := request.(type) {
	case message.Pay:
		result, err = b.pay(ctx, sealed.Device, r, sha256.Sum256(plaintext), now)
	case message.Status:
		result, err = b.status(ctx, sealed.Device, r, now)
	default:
		return "", ErrDiscarded
	}
	if err != nil {
		return "", err
	}
	result.InReplyTo = sealed.Nonce
	result.IssuedAt = uint32(now.Unix())
	return result.Seal(toPhone, sealed.Device)
}

// pay claims the transaction ID, decides the outcome and moves the money in one database transaction.
//
// Refusals are recorded too. Otherwise a copy of a refused message could be delivered again later,
// once the clock or balance had changed, and succeed after the user was told it had failed.
func (b *Bank) pay(
	ctx context.Context, device message.DeviceID, p message.Pay, digest [32]byte, now time.Time,
) (result message.Result, err error) {
	err = inTx(ctx, b.db, func(tx *sql.Tx) error {
		var known []byte
		result, known, err = findPayment(ctx, tx, device, p.Txn)
		if err == nil {
			event := "PAY_REPEATED"
			if !bytes.Equal(known, digest[:]) {
				event = "PAY_CONFLICT"
				result = message.Result{Txn: p.Txn, Outcome: message.Conflict, AmountPaise: p.AmountPaise}
			}
			return audit(ctx, tx, now, event, device, p.Txn, "")
		}
		if !errors.Is(err, sql.ErrNoRows) {
			return err
		}

		// Read again under the write lock, in case the device was revoked since its key was loaded.
		var payer int64
		err := tx.QueryRowContext(ctx,
			"SELECT account_id FROM device WHERE id = ? AND revoked_at IS NULL", device).Scan(&payer)
		if errors.Is(err, sql.ErrNoRows) {
			return ErrDiscarded
		}
		if err != nil {
			return err
		}
		payee, reason, err := b.decide(ctx, tx, device, payer, p, now)
		if err != nil {
			return err
		}
		result = message.Result{
			Txn: p.Txn, Outcome: message.Success, Reason: reason, AmountPaise: p.AmountPaise, Version: 1,
		}
		if reason != message.NoReason {
			result.Outcome = message.Failed
		}
		if _, err := tx.ExecContext(ctx,
			`INSERT INTO payment (device_id, txn_id, request_digest, payee_vpa, amount_paise, outcome, reason, created_at, updated_at)
			 VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)`,
			device, p.Txn[:], digest[:], p.Payee, p.AmountPaise, result.Outcome, reason, now.Unix(), now.Unix(),
		); err != nil {
			return err
		}
		if result.Outcome == message.Success {
			if err := post(ctx, tx, "PAYMENT", device, p.Txn[:], payer, payee, int64(p.AmountPaise), now); err != nil {
				return err
			}
		}
		return audit(ctx, tx, now, "PAY_DECIDED", device, p.Txn, fmt.Sprintf("outcome=%d reason=%d", result.Outcome, reason))
	})
	return result, err
}

// decide returns the payee's account, or the reason to refuse.
func (b *Bank) decide(
	ctx context.Context, tx *sql.Tx, device message.DeviceID, payer int64, p message.Pay, now time.Time,
) (payee int64, reason message.Reason, err error) {
	if now.Unix() > p.ExpiresAt() {
		return 0, message.Expired, nil
	}
	if int64(p.IssuedAt) > now.Add(b.limits.ClockSkew).Unix() {
		return 0, message.ClockAhead, nil
	}
	err = tx.QueryRowContext(ctx, "SELECT id FROM account WHERE vpa = ? AND is_issuer = 0", p.Payee).Scan(&payee)
	if errors.Is(err, sql.ErrNoRows) || (err == nil && payee == payer) {
		return 0, message.InvalidPayee, nil
	}
	if err != nil {
		return 0, 0, err
	}
	var spent, balance int64
	if err := tx.QueryRowContext(ctx,
		"SELECT coalesce(sum(amount_paise), 0) FROM payment WHERE device_id = ? AND outcome = ? AND created_at > ?",
		device, message.Success, now.Add(-24*time.Hour).Unix()).Scan(&spent); err != nil {
		return 0, 0, err
	}
	amount := int64(p.AmountPaise)
	if amount > b.limits.PerPaymentPaise || spent+amount > b.limits.PerDayPaise {
		return 0, message.LimitExceeded, nil
	}
	if err := tx.QueryRowContext(ctx, "SELECT balance_paise FROM account WHERE id = ?", payer).Scan(&balance); err != nil {
		return 0, 0, err
	}
	if amount > balance {
		return 0, message.InsufficientBalance, nil
	}
	return payee, message.NoReason, nil
}

func (b *Bank) status(
	ctx context.Context, device message.DeviceID, s message.Status, now time.Time,
) (message.Result, error) {
	if now.Unix() > s.ExpiresAt() || int64(s.IssuedAt) > now.Add(b.limits.ClockSkew).Unix() {
		return message.Result{}, ErrDiscarded
	}
	result, _, err := findPayment(ctx, b.db, device, s.Txn)
	if errors.Is(err, sql.ErrNoRows) {
		return message.Result{Txn: s.Txn, Outcome: message.NotFound}, nil
	}
	return result, err
}

type queryer interface {
	QueryRowContext(ctx context.Context, query string, args ...any) *sql.Row
}

func findPayment(
	ctx context.Context, q queryer, device message.DeviceID, txn message.TxnID,
) (result message.Result, digest []byte, err error) {
	result.Txn = txn
	err = q.QueryRowContext(ctx,
		"SELECT outcome, reason, amount_paise, version, request_digest FROM payment WHERE device_id = ? AND txn_id = ?",
		device, txn[:]).Scan(&result.Outcome, &result.Reason, &result.AmountPaise, &result.Version, &digest)
	return result, digest, err
}

// post moves money between two accounts. device and txn are nil for opening balances.
func post(ctx context.Context, tx *sql.Tx, kind string, device, txn any, from, to, amount int64, now time.Time) error {
	for _, side := range []struct{ account, amount int64 }{{from, -amount}, {to, amount}} {
		if _, err := tx.ExecContext(ctx,
			"UPDATE account SET balance_paise = balance_paise + ? WHERE id = ?", side.amount, side.account); err != nil {
			return err
		}
		if _, err := tx.ExecContext(ctx,
			"INSERT INTO ledger_entry (kind, device_id, txn_id, account_id, amount_paise, at) VALUES (?, ?, ?, ?, ?, ?)",
			kind, device, txn, side.account, side.amount, now.Unix()); err != nil {
			return err
		}
	}
	return nil
}

func audit(
	ctx context.Context, tx *sql.Tx, now time.Time, event string, device message.DeviceID, txn message.TxnID, detail string,
) error {
	_, err := tx.ExecContext(ctx,
		"INSERT INTO audit_event (at, event, device_id, txn_id, detail) VALUES (?, ?, ?, ?, ?)",
		now.Unix(), event, device, txn[:], detail)
	return err
}
