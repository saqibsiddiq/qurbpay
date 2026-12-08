# Proposed security design

To report a weakness, use **Report a vulnerability** on the Security tab of the GitHub repository. Please do not open a public issue, and never send a PIN or bank details.

Trust boundaries are camera/manual input → Android app; app → dialer or payment handler; lab client → untrusted SMS → relay → authenticated backend; backend → ledger/audit; future PSP → partner status ingestion. All request fields start untrusted. Treat intent results, SMS sender IDs, delivery receipts and user reports as informational. Authoritative status must bind to the attempt and financial context.

Use Android Keystore for lab keys where supported and verify key origin and hardware backing on the actual device if relevant. Provision per-device keys through a physically controlled exchange. Use direction-separated keys and standard platform AES-GCM implementations with unique per-key nonces, full tags and a versioned canonical envelope. Confirm nonce strategy and key lifetime before implementing. Authenticate message type, client and key identity, transaction ID, timestamps and non-public content; encode using a bounded SMS-safe alphabet and measure real payload sizes. Use synthetic account identifiers and exact integer paise. Authenticated encryption supplies integrity; asymmetric signatures are required only where a chosen protocol specifies them. Keep test and production namespaces independent.

At receipt, authenticate before applying trusted fields, check expiry/skew and atomically handle replay, duplicate and idempotency records with ledger effects. Use authenticated status requests for the original ID when delivery is delayed; require fresh responses and reject rollback of a newer outcome. Limit retries of status queries. Keep private keys and credentials outside source, payload logs and backup. Support key revocation and fail closed on lost keys. Use [Android Keystore](https://developer.android.com/privacy-and-security/keystore) and standard Go crypto rather than a custom algorithm.

Store minimal local history in private app storage. Disable or explicitly exclude history from backup, redact logs and test exported components. Keystore and storage controls cannot protect data against every compromised unlocked device. Authorisation for real payments remains in partner-approved authentication. Never store banking credentials. Review the remaining risks in [THREAT_MODEL.md](THREAT_MODEL.md).

## Implemented controls (build 0.4.0)

- The user is asked for two permissions. Camera is for scanning. `CALL_PHONE`, since build 0.9.0, is for calling the bank menu, and the app also works without it. The permission would allow any call, so the code has one call site with a constant number, and a test passes a hostile payee to it. `ACCESS_NETWORK_STATE` shows whether the phone is online and is granted automatically. `INTERNET` is removed at manifest merge, so a library cannot add it, and the app process cannot open network connections.
- The emoji library's startup hook is removed because it can ask Google Play services for a font.
- Backup and device transfer are disabled. History is kept in app-private storage, protected by Android's own storage encryption and not encrypted again by the app.
- Only the launcher activity is exported for general use. AndroidX's profile installer receiver is also exported, but only to callers holding the system `DUMP` permission.
- The Gradle distribution, wrapper JAR and libraries are pinned by SHA-256. Pins record what was first downloaded and do not prove that version was safe.
- No accessibility service or overlay is used. Other apps fill in the bank's dialog that way, which would also let them see the PIN.
- The app's own code path cannot set SUBMITTED, PENDING, SUCCESS or REVERSED. Tests check every combination.
- History and result screens hide all but the last four digits of mobile numbers. The full UPI ID is stored, and shown before payment so the user can check it.
- Copying a UPI ID places it on the system clipboard, where the app in front can read it. This happens only when the user taps Copy or Pay.

## Implemented controls (simulated bank)

- The server listens only on loopback addresses and requires a random gateway token. It never receives phone numbers and does not log message text or keys.
- Device keys are stored unencrypted in a database readable only by the current user. Anyone with that access, including the laptop's administrator, can forge messages and alter the books. This is acceptable only for synthetic money.
- The ledger and audit log refuse updates and deletions through SQL triggers. This guards against defects, not against someone who can edit the database file.
- Limits apply per payment, per day and per device message rate. Status replies can be triggered by replaying a recent request, which reveals nothing readable and moves no money.
- There is no forward secrecy: someone who records messages and later obtains a key can read them.

## Implemented controls (phone side of the simulation)

- Keys are imported into Android Keystore. The app cannot read them back, and each works in one direction only. The enrolment file is deleted after import, but flash storage may keep traces, and the laptop keeps its own copy until the user deletes it.
- A reply is used only if it authenticates, answers a message this phone sent, and matches the transaction and amount. Contradictions are flagged and never applied.
- Enrolling again erases earlier fake payments. A new identity would be told that the bank never saw them, which would look like proof of failure.
- ADB can read a debug build's private storage, including its history. Use debug builds for testing only.
- The optional real SMS mode uses ADB's own access to stored SMS, limited to texts with the simulation's prefix. The app gets no SMS permission. Sent texts stay in the messaging app until the user deletes them, and contain only encrypted fake payments.
- With Bluetooth, any device nearby can pose as the shop. It holds no keys, so it can delay or drop messages but not read, change or invent them. A test on the S23 feeds the app its own message and rubbish, and the payment stays unknown.
- The sealed message shows the device ID, as it does by SMS. Someone nearby who listens can recognise the same demo phone again. A real design would need changing identifiers.
- The shop program accepts only text in the message format, at most four messages at a time, and sends the gateway token only to loopback addresses.
- The Bluetooth permissions exist only in debug builds and are declared as not used for location.

## Review of 2026-12-08

Scope: release and debug app, message protocol, simulated bank and relay. It covered the code, the release manifest, Git history and known advisories. The reviewer also wrote the code, so this is not an independent review.

| Finding | Severity | Result |
| --- | --- | --- |
| Text from a QR code was labelled only "Note" and "Reference", so a fake code could make a claim look like the app's own statement | Low | Fixed. Labels say that the text comes from the code |
| Recent apps list could show payees and amounts | Low | Fixed on Android 13 and later. Screenshots stay possible |
| Another app could cover the screen and trick the user into tapping | Low | Fixed for the main screen, which ignores taps while covered |
| Another app could place its screen in QurbPay's task | Low | Fixed with an empty task affinity |
| Deleted history could remain in database files | Low | Fixed and tested on the S23 |
| Relay created lab folders on the phone with open permissions, inside the app's private folder | Low | Fixed. Folders are private |
| Relay would send the gateway token to any address given to it | Low | Fixed. Only loopback addresses are accepted |
| Relay accepted `..` as a folder name | Low | Fixed |

No payment data is logged by the app, no secrets were found in Git history, and OSV lists no advisories for the 136 Android libraries or the 9 Go modules and standard library.

Accepted risks: a compromised phone, a replaced QR sticker with a valid UPI ID, keyboards that learn typed UPI IDs, and unencrypted lab keys on the laptop.
