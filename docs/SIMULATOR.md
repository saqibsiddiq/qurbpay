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

## Connect a phone

The debug build installs a second icon, **QurbPay Demo**. It has its own database and keys, and is absent from release builds. With the phone connected over ADB and the bank running, start the relay in another terminal from `simulator/`:

```sh
go run ./relay -enrol data/enrolment-s23.json
```

`-enrol` installs the keys and erases the phone's earlier fake payments, so leave it out next time. A phone that ADB lists twice is recognised as one. With several phones, add `-serial`. Add `-loss 0.3 -duplicate 0.3 -delay 10s` to imitate a bad network. Scan the shops in [demo-codes.html](fixtures/demo-codes.html) to try the whole flow.

The app writes each encrypted message to its private storage. The relay moves it to the bank and puts the reply back, using ADB's access to debug builds. The app therefore needs no internet or SMS permission. Any phone network between the two is only imitated.

### Real SMS with one phone

With `-sms` the phone texts its own number, so each message crosses the operator's network.

1. Connect the phone by USB, because wireless ADB stops when Wi-Fi is off. Start the bank.
2. Turn off Wi-Fi and mobile data. This also stops the messaging app from using RCS chat instead of SMS.
3. Run `go run ./relay -sms` and type the phone's own number. It stays hidden and is not logged or stored.
4. Send a fake payment in QurbPay Demo. The messaging app opens with the encrypted text filled in. Tap Send.
5. When the text arrives, the bank's reply opens the same way. Tap Send again, wait for it to arrive, then return to QurbPay Demo.

Nothing is sent without a tap. The relay asks the phone only for texts that start with `QPSIM1:`, and the phone does the filtering. It looks in the inbox for arrivals and among sent texts to report progress. If it prints "NOT SENT AS SMS YET" after you tapped Send, the messaging app used RCS chat. Both directions come from the same number, so the relay offers each text to the bank first and then to the app. The encryption ensures that each accepts only messages meant for it. A text not seen within 3 minutes is treated as lost, and it still counts if it arrives later.

### Bluetooth through the shop

The phone needs no network at all. It hands the sealed message to the shop's device by Bluetooth Low Energy, and that device passes it to the bank over its own connection. Here the laptop plays both. Linux with BlueZ and PyGObject is needed, and Android 13 or later. The phone must have been linked once as described above.

1. Start the bank, then run `python3 simulator/shop/shop.py` from the project's main folder. Add `--loss 0.3` to lose messages on purpose.
2. Turn on airplane mode on the phone, then Bluetooth.
3. In QurbPay Demo, scan a demo shop and enter an amount. Tap the two arrows beside **1 SMS** to change it to **Shop, by Bluetooth**, and allow nearby devices.
4. Tap Send.

The phone looks for a device that offers service `7b1d0001-5f0a-4c57-9d5e-51b2a7c0e3f4` and connects without pairing. It writes the message to characteristic `7b1d0002-…` and gets the answer as a notification from `7b1d0003-…`. Both carry the same text as an SMS. The payment is saved only after the connection stands, so "No shop nearby" means that nothing was sent. After that it is never sent again. If the answer is lost, the user can ask the bank.

### Automated test

To repeat the automated test, install the debug and test APKs, start the bank with a fresh `-data` directory, then run:

```sh
go run ./relay -data DIR -dir simulation-test -enrol DIR/enrolment.json -loss 0.3 -duplicate 0.3 -delay 5s
adb shell am instrument -w -r -e relay true -e class qurbpay.app.simulation.SimulationRelayTest org.qurbpay.app.debug.test/androidx.test.runner.AndroidJUnitRunner
```

For Bluetooth, turn it on, let the relay above install the keys, start `shop.py` with `--data DIR --loss 0.3`, and use `-e shop true` with `SimulationShopTest`. The app needs the nearby devices permission first. Run `python3 -m unittest discover simulator/shop` for the shop's own tests.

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
