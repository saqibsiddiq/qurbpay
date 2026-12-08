-- Synthetic money only. Amounts are integer paise.
CREATE TABLE account (
    id            INTEGER PRIMARY KEY,
    vpa           TEXT    NOT NULL UNIQUE,
    is_issuer     INTEGER NOT NULL DEFAULT 0 CHECK (is_issuer IN (0, 1)),
    balance_paise INTEGER NOT NULL DEFAULT 0,
    -- Only the issuer, which creates the synthetic money, may go below zero.
    CHECK (balance_paise >= 0 OR is_issuer = 1)
) STRICT;

INSERT INTO account (vpa, is_issuer) VALUES ('issuer@sandbox', 1);

CREATE TABLE device (
    id           INTEGER PRIMARY KEY,
    label        TEXT    NOT NULL UNIQUE,
    account_id   INTEGER NOT NULL REFERENCES account (id),
    to_bank_key  BLOB    NOT NULL CHECK (length(to_bank_key) = 32),
    to_phone_key BLOB    NOT NULL CHECK (length(to_phone_key) = 32),
    enrolled_at  INTEGER NOT NULL,
    revoked_at   INTEGER
) STRICT;

-- The primary key is the idempotency claim: one device can use a transaction ID once.
CREATE TABLE payment (
    device_id      INTEGER NOT NULL REFERENCES device (id),
    txn_id         BLOB    NOT NULL CHECK (length(txn_id) = 16),
    request_digest BLOB    NOT NULL CHECK (length(request_digest) = 32),
    payee_vpa      TEXT    NOT NULL,
    amount_paise   INTEGER NOT NULL CHECK (amount_paise > 0),
    outcome        INTEGER NOT NULL CHECK (outcome IN (1, 2, 3)),
    reason         INTEGER NOT NULL,
    version        INTEGER NOT NULL DEFAULT 1,
    created_at     INTEGER NOT NULL,
    updated_at     INTEGER NOT NULL,
    PRIMARY KEY (device_id, txn_id)
) STRICT, WITHOUT ROWID;

CREATE INDEX payment_by_time ON payment (device_id, created_at);

-- Double entry: each posting adds one negative and one positive row of equal size.
CREATE TABLE ledger_entry (
    id           INTEGER PRIMARY KEY AUTOINCREMENT,
    kind         TEXT    NOT NULL CHECK (kind IN ('OPENING', 'PAYMENT', 'REVERSAL')),
    device_id    INTEGER,
    txn_id       BLOB,
    account_id   INTEGER NOT NULL REFERENCES account (id),
    amount_paise INTEGER NOT NULL CHECK (amount_paise <> 0),
    at           INTEGER NOT NULL,
    FOREIGN KEY (device_id, txn_id) REFERENCES payment (device_id, txn_id)
) STRICT;

-- Even a defect in the idempotency logic cannot charge an account twice for one payment.
CREATE UNIQUE INDEX one_posting_per_payment ON ledger_entry (device_id, txn_id, kind, account_id)
    WHERE txn_id IS NOT NULL;

CREATE TABLE audit_event (
    id        INTEGER PRIMARY KEY AUTOINCREMENT,
    at        INTEGER NOT NULL,
    event     TEXT    NOT NULL,
    device_id INTEGER,
    txn_id    BLOB,
    detail    TEXT    NOT NULL DEFAULT ''
) STRICT;

CREATE TRIGGER ledger_no_update BEFORE UPDATE ON ledger_entry BEGIN SELECT RAISE (ABORT, 'ledger is append-only'); END;
CREATE TRIGGER ledger_no_delete BEFORE DELETE ON ledger_entry BEGIN SELECT RAISE (ABORT, 'ledger is append-only'); END;
CREATE TRIGGER audit_no_update BEFORE UPDATE ON audit_event BEGIN SELECT RAISE (ABORT, 'audit log is append-only'); END;
CREATE TRIGGER audit_no_delete BEFORE DELETE ON audit_event BEGIN SELECT RAISE (ABORT, 'audit log is append-only'); END;
