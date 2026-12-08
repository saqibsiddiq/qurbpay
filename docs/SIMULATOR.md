# Simulated bank and SMS protocol

This is a laboratory for testing unreliable SMS. It holds synthetic money, accepts only `@sandbox` addresses and has no connection to UPI. It must never carry PINs, OTPs, bank credentials or real payment instructions. A real service would use its partner's approved protocol instead of this one.

## Run it

From `simulator/`, with Go 1.27:

```sh
go run . open-account payer@sandbox 100000
go run . open-account shop@sandbox 0
go run . enrol s23 payer@sandbox data/enrolment-s23.json
go run . serve
```

Amounts are in paise. `data/` holds the database, gateway token and keys, and is ignored by Git. Run `go test -race ./...` for the tests and `go run . verify` to recompute the books.

## Message format

Each message is one SMS of at most 160 basic GSM-7 characters: `QPSIM1:` followed by unpadded base64url of device ID (4 bytes), nonce (12) and AES-256-GCM output. The prefix, direction and device ID are authenticated. Numbers are big-endian.

| Message | Fields in order |
| --- | --- |
| Pay (1) | kind 1, transaction ID 16, issued at 4, lifetime in seconds 2, paise 4, payee up to 55 |
| Status (2) | kind 1, transaction ID 16, issued at 4, lifetime in seconds 2 |
| Result (3) | kind 1, transaction ID 16, nonce of the request 12, outcome 1, reason 1, paise 4, version 4, issued at 4 |

Each device has two independent random keys, one per direction. Nonces are random. [vectors.json](../simulator/internal/message/testdata/vectors.json) pins the format for the Android client. The longest payment uses 159 characters.

## Rules at the bank

1. A message that fails authentication, or comes from an unknown or revoked device, gets no reply.
2. A transaction ID can be claimed once per device. The claim, money movement and audit record are saved in one database transaction.
3. A repeat with identical content gets the recorded outcome. Different content under the same ID gets Conflict and has no effect.
4. Refusals are recorded as well. Otherwise a refused message could be replayed later and succeed.
5. A payment arriving after it expires is refused. The maximum lifetime is one hour.
6. A unique database index also prevents a second charge for one payment, in case the logic above has a defect.

## Rules for the phone

1. Send a payment once. If no answer comes, ask for its status and never send a new payment for the same purchase automatically.
2. Accept a result only if it authenticates, answers a message this phone sent, and matches the transaction and amount.
3. Ignore a result whose version is not newer than the last one accepted.
4. Not Found means the payment failed **only if the bank issued that answer after the payment expired**. Before then a delayed SMS may still arrive and succeed.
5. Conflict leaves the outcome unknown.

Rule 4 relies on the bank's clock not moving backwards.
