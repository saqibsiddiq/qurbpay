package bank

import (
	"context"
	"crypto/rand"
	"database/sql"
	"encoding/binary"
	"errors"
	"fmt"

	"qurbpay/simulator/internal/message"
)

// Enrolment is what a phone needs to talk to the bank. The keys are secrets, even in the lab.
type Enrolment struct {
	Device     message.DeviceID `json:"deviceId"`
	ToBankKey  []byte           `json:"toBankKey"`
	ToPhoneKey []byte           `json:"toPhoneKey"`
}

// OpenAccount creates an account funded with synthetic money.
func (b *Bank) OpenAccount(ctx context.Context, vpa string, balancePaise int64) error {
	if !message.ValidPayee(vpa) {
		return errors.New("address must be lower case and end in @sandbox")
	}
	if balancePaise < 0 {
		return errors.New("opening balance must not be negative")
	}
	return inTx(ctx, b.db, func(tx *sql.Tx) error {
		inserted, err := tx.ExecContext(ctx, "INSERT INTO account (vpa) VALUES (?)", vpa)
		if err != nil {
			return err
		}
		account, err := inserted.LastInsertId()
		if err != nil || balancePaise == 0 {
			return err
		}
		var issuer int64
		if err := tx.QueryRowContext(ctx, "SELECT id FROM account WHERE is_issuer = 1").Scan(&issuer); err != nil {
			return err
		}
		return post(ctx, tx, "OPENING", nil, nil, issuer, account, balancePaise, b.now())
	})
}

// Enrol links a new device to an existing account and creates its keys.
func (b *Bank) Enrol(ctx context.Context, label, vpa string) (Enrolment, error) {
	random := make([]byte, 4+2*message.KeySize)
	rand.Read(random)
	e := Enrolment{
		Device:     message.DeviceID(binary.BigEndian.Uint32(random)),
		ToBankKey:  random[4 : 4+message.KeySize],
		ToPhoneKey: random[4+message.KeySize:],
	}
	err := inTx(ctx, b.db, func(tx *sql.Tx) error {
		result, err := tx.ExecContext(ctx,
			`INSERT INTO device (id, label, account_id, to_bank_key, to_phone_key, enrolled_at)
			 SELECT ?, ?, id, ?, ?, ? FROM account WHERE vpa = ? AND is_issuer = 0`,
			e.Device, label, e.ToBankKey, e.ToPhoneKey, b.now().Unix(), vpa)
		if err := expectOneRow(result, err, "account not found"); err != nil {
			return err
		}
		return audit(ctx, tx, b.now(), "DEVICE_ENROLLED", e.Device, message.TxnID{}, "")
	})
	return e, err
}

// Revoke stops a device from paying or asking for status. Its history stays.
func (b *Bank) Revoke(ctx context.Context, device message.DeviceID) error {
	return inTx(ctx, b.db, func(tx *sql.Tx) error {
		result, err := tx.ExecContext(ctx,
			"UPDATE device SET revoked_at = ? WHERE id = ? AND revoked_at IS NULL", b.now().Unix(), device)
		if err := expectOneRow(result, err, "active device not found"); err != nil {
			return err
		}
		return audit(ctx, tx, b.now(), "DEVICE_REVOKED", device, message.TxnID{}, "")
	})
}

// Reverse returns a successful payment in full, once.
func (b *Bank) Reverse(ctx context.Context, device message.DeviceID, txn message.TxnID) error {
	return inTx(ctx, b.db, func(tx *sql.Tx) error {
		var payer, payee, amount int64
		err := tx.QueryRowContext(ctx,
			`SELECT device.account_id, account.id, payment.amount_paise
			 FROM payment JOIN device ON device.id = payment.device_id JOIN account ON account.vpa = payment.payee_vpa
			 WHERE payment.device_id = ? AND payment.txn_id = ? AND payment.outcome = ?`,
			device, txn[:], message.Success).Scan(&payer, &payee, &amount)
		if errors.Is(err, sql.ErrNoRows) {
			return errors.New("no successful payment with this ID")
		}
		if err != nil {
			return err
		}
		if _, err := tx.ExecContext(ctx,
			"UPDATE payment SET outcome = ?, version = version + 1, updated_at = ? WHERE device_id = ? AND txn_id = ?",
			message.Reversed, b.now().Unix(), device, txn[:]); err != nil {
			return err
		}
		if err := post(ctx, tx, "REVERSAL", device, txn[:], payee, payer, amount, b.now()); err != nil {
			return fmt.Errorf("return the money: %w", err)
		}
		return audit(ctx, tx, b.now(), "PAYMENT_REVERSED", device, txn, "")
	})
}

func (b *Bank) Balance(ctx context.Context, vpa string) (paise int64, err error) {
	err = b.db.QueryRowContext(ctx, "SELECT balance_paise FROM account WHERE vpa = ?", vpa).Scan(&paise)
	return paise, err
}

// Verify recomputes the books from the ledger and reports the first kind of disagreement it finds.
func (b *Bank) Verify(ctx context.Context) error {
	checks := []struct{ problem, query string }{
		{"entries do not add up to zero", "SELECT count(*) FROM (SELECT sum(amount_paise) AS s FROM ledger_entry) WHERE s <> 0"},
		{"account balances differ from their entries", `SELECT count(*) FROM account WHERE balance_paise <>
			(SELECT coalesce(sum(amount_paise), 0) FROM ledger_entry WHERE account_id = account.id)`},
		// A payment must have a debit and a credit of exactly its amount if it ever succeeded, and nothing otherwise.
		{"payments differ from their entries", `SELECT count(*) FROM payment p WHERE
			(SELECT count(*) FROM ledger_entry e WHERE e.device_id = p.device_id AND e.txn_id = p.txn_id AND e.kind = 'PAYMENT'
				AND abs(e.amount_paise) = p.amount_paise) <> iif(p.outcome IN (1, 3), 2, 0)
			OR (SELECT count(*) FROM ledger_entry e WHERE e.device_id = p.device_id AND e.txn_id = p.txn_id AND e.kind = 'REVERSAL'
				AND abs(e.amount_paise) = p.amount_paise) <> iif(p.outcome = 3, 2, 0)`},
	}
	for _, check := range checks {
		var wrong int
		if err := b.db.QueryRowContext(ctx, check.query).Scan(&wrong); err != nil {
			return err
		}
		if wrong > 0 {
			return fmt.Errorf("%s (%d)", check.problem, wrong)
		}
	}
	return nil
}

func expectOneRow(result sql.Result, err error, otherwise string) error {
	if err != nil {
		return err
	}
	if n, err := result.RowsAffected(); err != nil {
		return err
	} else if n != 1 {
		return errors.New(otherwise)
	}
	return nil
}
