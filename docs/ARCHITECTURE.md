# Proposed architecture

Android flow: CameraX + bundled ZXing → Kotlin payment draft → Compose review → explicit channel selection → transport adapter → state machine and Room journal. Manual input enters the same draft validation path. Retain bounded fields only. Disable release backup of sensitive local history and avoid storing raw QR, message payloads or screenshots. QR rules form an explicit supported subset. Keep dynamic amount and reference together and avoid rewrites that invalidate signed content.

A transport reports availability with an observation time, reason and confidence, launches a user-authorised attempt and exposes permitted status queries. The domain records attempt identity before leaving the app. Local and external signals are typed by evidence origin. Rank eligible channels before initiation only. Keep one unresolved attempt per draft/order and surface its existing status rather than opening another channel. Separate lab and future production adapters through build configuration and trust roots.

Online handoff requires validated internet and an eligible handler. USSD opens the dialer for a constant code; IVR opens a vetted provider number only with confirmed eligibility. Simulation uses explicit simulation labels and isolated keys and state. SMS and 123PAY production implementations remain disabled.

## Implemented modules

`payment-core` is plain Kotlin with no Android or third-party dependency, so payment rules are tested on the JVM in seconds. `app` holds the camera, decoder and Compose screens. The flow is CameraX frame → `QrDecoder` (ZXing) → `PaymentViewModel` → `UpiDraftParser` → review → confirm → `SystemHandoff`. A typed UPI ID joins at the review step. The first code read wins, so a later frame cannot replace details under review. Drafts live in memory only and raw QR text is not kept.

### Payment history

Room stores two tables: `attempt` holds the current state and `state_change` is an audit trail that only grows until the user deletes the payment. Both are written in one database transaction, and every change passes through `PaymentStateMachine`. Room was chosen over raw SQLite because it checks queries at build time and exports the schema, which later versions need for migration tests.

### Handoff to `*99#`

1. The attempt is saved as AWAITING_AUTHORIZATION before the phone app opens. If saving fails, the phone app does not open.
2. `ACTION_DIAL` fills in the code. The user decides whether to call, so no phone permission is needed.
3. Returning to the app, or restarting it after it was killed, changes the attempt to UNKNOWN.
4. The user may add a note saying they paid or did not. It is stored apart from the state and never shown as a confirmed result.
5. Starting the same payee and amount again while an earlier attempt has no note shows a warning that must be acknowledged.

The option is not offered above ₹5,000, the [per-payment limit in bank FAQs](https://www.punjabandsind.bank.in/content/faq-nuup), or when the QR has a `tr` reference, because the menu cannot carry it.

### Paying with internet

The payment screen advises using the user's own UPI app to scan the code, and puts this first when Android reports working internet. Build 0.3.0 could pass the code to another app. This was removed because NPCI bars such payments to individuals and most shops. Old test entries keep the channel name `UPI_APP` in the database.

### Deleting history

The user can delete one payment or all of them, including the audit trail. SQLite overwrites deleted rows, and the write-ahead log is cleared straight away. The app warns if an unknown outcome is included, because the duplicate check would no longer find it.

### Appearance

QurbPay follows the design direction of QurbSpace, the owner's other product: complex system underneath, simple truth on top. Each screen has one state, one action and as few words as possible.

- **Home** shows a mark, two or three words and one button. The mark turns amber when a payment needs checking.
- **Steps in the bank menu** are a row of chips. Full instructions and caveats are behind the info button.
- **Sentences remain** where a decision needs them: paying twice, a code that cannot be used, and deleting.
- **Colours, sizes, the status mark, the background light and Inter** are QurbSpace's. Two values differ for readability: small print is darker, and buttons are deeper in dark mode.
- **Colours have meanings** and always come with a symbol and words. The healthy look is for a payment authority's confirmation and for Home. A user's own note is neutral.
- **Motion** is one thing only: a green light travels round the mark while a demo message can still be accepted. It stands still if the user has turned animations off.

The demo app uses the same screens in amber light, with a **Fake money** chip that is always visible. Codes for addresses outside `@sandbox` are refused before an amount can be entered.

`ScreenRenderTest` draws every screen on the computer and saves the pictures in `app/build/screens`. The font and icons are bundled, with their licences in `app/src/main/assets/licenses`.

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
