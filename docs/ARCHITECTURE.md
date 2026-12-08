# Proposed architecture

Android flow: CameraX + bundled ZXing → Kotlin payment draft → Compose review → explicit channel selection → transport adapter → state machine and Room journal. Manual input enters the same draft validation path. Retain bounded fields only. Disable release backup of sensitive local history and avoid storing raw QR, message payloads or screenshots. QR rules form an explicit supported subset. Keep dynamic amount and reference together and avoid rewrites that invalidate signed content.

A transport reports availability with an observation time, reason and confidence, launches a user-authorised attempt and exposes permitted status queries. The domain records attempt identity before leaving the app. Local and external signals are typed by evidence origin. Rank eligible channels before initiation only. Keep one unresolved attempt per draft/order and surface its existing status rather than opening another channel. Separate lab and future production adapters through build configuration and trust roots.

Online handoff requires validated internet and an eligible handler. USSD calls a constant code or opens the dialer for one; IVR opens a vetted provider number only with confirmed eligibility. Simulation uses explicit simulation labels and isolated keys and state. SMS and 123PAY production implementations remain disabled.

## Implemented modules

`payment-core` is plain Kotlin with no Android or third-party dependency, so payment rules are tested on the JVM in seconds. `app` holds the camera, decoder and Compose screens. The flow is CameraX frame → `QrDecoder` (ZXing) → `PaymentViewModel` → `UpiDraftParser` → review → confirm → `SystemHandoff`. A typed UPI ID joins at the review step. The first code read wins, so a later frame cannot replace details under review. Drafts live in memory only and raw QR text is not kept.

### Payment history

Room stores two tables: `attempt` holds the current state and `state_change` is an audit trail that only grows until the user deletes the payment. Both are written in one database transaction, and every change passes through `PaymentStateMachine`. Room was chosen over raw SQLite because it checks queries at build time and exports the schema, which later versions need for migration tests.

### Handoff to `*99#`

1. The attempt is saved as AWAITING_AUTHORIZATION before anything is called or opened. If saving fails, nothing happens.
2. **Pay** copies the UPI ID and asks Android to call `*99*1*3#`, which leads straight to the question for a UPI ID. Android's own dialog asks the questions. The user pastes the UPI ID and types the amount and PIN there. QurbPay cannot read or fill that dialog.
   - One tap is enough. A further screen appears only if calls are not allowed yet, an obvious problem such as airplane mode was seen, the same payment is unresolved, or the user chose the phone app.
   - The dialog cannot be replaced by QurbPay's own screen. Android has no public way to answer a bank menu. Details cannot safely go into the code either: on the standard route, [Android's dialling code](https://android.googlesource.com/platform/frameworks/opt/telephony/+/refs/heads/main/src/java/com/android/internal/telephony/GsmCdmaPhone.java) removes letters, `@` and the decimal point, so ₹12.50 could become ₹1250. The PIN belongs in the bank's dialog in any case.
   - This needs the `CALL_PHONE` permission, which is asked for at that moment. The number is a constant, and nothing from a QR code can reach it.
   - The details stay on screen behind the dialog until the user taps **Done**, and the attempt then becomes UNKNOWN. If the app is killed first, the payment is shown as unknown on the next start.
3. If the permission is refused, or the user prefers it, `ACTION_DIAL` fills in `*99#` in the phone app and the user decides whether to call. Returning to QurbPay, or restarting it after it was killed, changes the attempt to UNKNOWN. A failed call never moves to the phone app by itself.
4. In History the user may add a note saying they paid or did not. It is stored apart from the state and never shown as a confirmed result.
5. Starting the same payee and amount again while an earlier attempt has no note shows a warning that must be acknowledged.

The option is not offered above ₹5,000, the [per-payment limit in bank FAQs](https://www.punjabandsind.bank.in/content/faq-nuup), or when the QR has a `tr` reference, because the menu cannot carry it.

### Paying with internet

Help advises using the user's own UPI app to scan the code. So does the screen for codes that cannot be paid through `*99#`. Build 0.3.0 could pass the code to another app. This was removed because NPCI bars such payments to individuals and most shops. Old test entries keep the channel name `UPI_APP` in the database.

### Two routes in the demo

The demo sends the same sealed message by SMS or by Bluetooth through the shop. The user chooses before paying. A sent payment is never repeated on either route. Only the question about its result may take the other one, because it moves no money.

### Deleting history

The user can delete one payment or all of them, including the audit trail. SQLite overwrites deleted rows, and the write-ahead log is cleared straight away. The app warns if an unknown outcome is included, because the duplicate check would no longer find it.

### Appearance

Approved by the owner on 2026-12-08. Complex system underneath, simple truth on top: each screen has one state, one main action and as few words as possible. The look is QurbPay's own and dark only.

- Near-black and warm white. Colour appears only for meaning: amber for unknown, green for a payment authority's confirmation, red for refused. Words always say the same.
- A display of 13 by 13 dots shows the state, after QR codes and the screens of basic phones. It moves only while a demo message can still be accepted, and not if the user has turned animations off.
- The payment screen is a script for the bank menu: what to choose and what to type, in order. Full help is behind the info button.
- Sentences remain where a decision needs them: paying twice, a code that cannot be used, and deleting.
- Anek, by Ek Type, sets both Latin and Devanagari. It is cut down to the needed characters and two weights, with changed line heights. Its licence and that of the Phosphor icons are in `app/src/main/assets/licenses`.

The demo uses the same screens under an amber band with warning tape that says **Fake money**. Codes for addresses outside `@sandbox` are refused before an amount can be entered.

`ScreenRenderTest` draws every screen on the computer and saves the pictures in `app/build/screens`.

### Simulation

`simulation-protocol` is plain Kotlin and holds the message format and the rules for judging replies. The client, its Room database and its screen live in the app's debug source set, so the release build cannot contain them. Simulated payments use the same state machine as real ones, with the pretend bank as the payment authority.

## Implemented parser rules

The parser follows the NPCI UPI Linking Specification 1.6 (draft, November 2017), read from a [third-party mirror](https://www.labnol.org/files/linking.pdf). Check it against a current official copy before any real integration.

| Input | Rule | Reason |
| --- | --- | --- |
| `pa` | Required and strictly checked | It decides who is paid |
| `am` | Exact positive paise. Fixed by the QR when present | No rounding and no silent edits |
| `mam` | Minimum amount. Rejected if above `am` | Contradictory codes are unsafe |
| Empty or `null` optional fields, `&&` | Treated as absent | Allowed or used by the specification |
| Unencoded spaces | Accepted | Specification wants `%20`; we tolerate printed codes that omit it |
| `sign` | Accepted and reported as unchecked | Checking needs NPCI-distributed public keys |
| `url`, `mode`, `orgid` and unknown fields | Checked for form, then dropped | Issuers add fields. Links are never kept or opened |
| Repeated fields, including different letter case | Rejected | Two apps could read different payees |
| Control, bidi and invisible characters | Rejected, except joiners after Indic or Arabic letters in `pn` and `tn` | Blocks spoofed text without refusing valid names |

The specification also asks apps to read a bare `%` as a space for old codes. We do not, because it is ambiguous with percent-encoding.

## Backend decision

Choose Go for the small single-host simulation. Its standard library covers HTTP, concurrency, AES-GCM and secure randomness, Go is already available, and tests can use a single executable/service. Rust offers memory safety and strong modelling but adds async/runtime and ecosystem decisions with modest benefit for this workload. The SQLite driver is modernc.org/sqlite: maintained, BSD-licensed and free of C code, so the server builds with the Go toolchain alone. It links 8 modules in total. SQLite is sufficient for one writer topology and modest throughput; choose PostgreSQL only if concurrency/availability evidence warrants it.

Keep HTTP/gateway ingress, message authentication, rate limiting, transaction service, ledger, migrations and health endpoints modular. Use a single SQLite transaction to claim the idempotency key, check available simulated balance, post balanced entries and record outcome/audit event. Bind keys to client and request digest; conflict on same ID with different content. Use protected localhost/boundary configuration, per-device limits, bounded payloads, synthetic payee allowlists, readiness checking and a separate status query. Keep the Android gateway as relay and let the backend validate end-to-end envelopes. Prefer USB relay in the lab to avoid any internet dependency on the S23 or paid gateway requirement.

The implementation is in `simulator/`. See [SIMULATOR.md](SIMULATOR.md) for the protocol and its rules.
