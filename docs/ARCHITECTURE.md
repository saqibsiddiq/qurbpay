# Proposed architecture

Android flow: CameraX + bundled ZXing → Kotlin payment draft → Compose review → explicit channel selection → transport adapter → state machine and Room journal. Manual input enters the same draft validation path. Retain bounded fields only. Disable release backup of sensitive local history and avoid storing raw QR, message payloads or screenshots. QR rules form an explicit supported subset. Keep dynamic amount and reference together and avoid rewrites that invalidate signed content.

A transport reports availability with an observation time, reason and confidence, launches a user-authorised attempt and exposes permitted status queries. The domain records attempt identity before leaving the app. Local and external signals are typed by evidence origin. Rank eligible channels before initiation only. Keep one unresolved attempt per draft/order and surface its existing status rather than opening another channel. Separate lab and future production adapters through build configuration and trust roots.

Online handoff requires validated internet and an eligible handler. USSD opens the dialer for a constant code; IVR opens a vetted provider number only with confirmed eligibility. Simulation uses explicit simulation labels and isolated keys and state. SMS and 123PAY production implementations remain disabled.

## Implemented modules

`payment-core` is plain Kotlin with no Android or third-party dependency, so payment rules are tested on the JVM in seconds. `app` holds the camera, decoder and Compose screens. The flow is CameraX frame → `QrDecoder` (ZXing) → `PaymentViewModel` → `UpiDraftParser` → review → choose a channel → `SystemHandoff`. A typed UPI ID joins at the review step. The first code read wins, so a later frame cannot replace details under review. Drafts live in memory only. They include the exact scanned text, which is never logged or stored.

### Payment history

Room stores two tables: `attempt` holds the current state and `state_change` is an append-only audit trail. Both are written in one database transaction, and every change passes through `PaymentStateMachine`. Room was chosen over raw SQLite because it checks queries at build time and exports the schema, which later versions need for migration tests.

### Handoff to `*99#`

1. The attempt is saved as AWAITING_AUTHORIZATION before the phone app opens. If saving fails, the phone app does not open.
2. `ACTION_DIAL` fills in the code. The user decides whether to call, so no phone permission is needed.
3. Returning to the app, or restarting it after it was killed, changes the attempt to UNKNOWN.
4. The user may add a note saying they paid or did not. It is stored apart from the state and never shown as a confirmed result.
5. Starting the same payee and amount again while an earlier attempt has no note shows a warning that must be acknowledged.

The option is not offered above ₹5,000, the [per-payment limit in bank FAQs](https://www.punjabandsind.bank.in/content/faq-nuup), or when the QR has a `tr` reference, because the menu cannot carry it.

### Choosing a channel

`ChannelRules` lists the channels for a payment that has not started. Usable ones come first, and among those another UPI app leads when Android reports working internet, otherwise `*99#`. Unusable ones are shown with the reason. The user always chooses. A started payment never moves to another channel, and starting the same payment through a second channel triggers the duplicate warning.

### Handoff to another UPI app

1. Installed apps that accept `upi://pay` are listed by name. The chosen app is addressed directly, so no other app receives the code.
2. The scanned text is passed on unchanged, because any edit would invalidate a shop's signature. If the code has no amount, the user enters it in the other app.
3. The attempt is saved first and becomes UNKNOWN on return, as with `*99#`. Results that UPI apps return to the caller are not requested, because they are not proof of payment.

This channel is on in debug builds and off in release builds (`UPI_APP_HANDOFF`), following the rule in AGENTS.md on live payment routes. Release builds also leave out the manifest entry needed to find UPI apps.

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
| `url`, `mode`, `orgid` and unknown fields | Checked for form and not used | Issuers add fields. They remain only in the scanned text passed to a UPI app. Links are never opened |
| Repeated fields, including different letter case | Rejected | Two apps could read different payees |
| Control, bidi and invisible characters | Rejected, except joiners after Indic or Arabic letters in `pn` and `tn` | Blocks spoofed text without refusing valid names |

The specification also asks apps to read a bare `%` as a space for old codes. We do not, because it is ambiguous with percent-encoding.

## Backend decision

Choose Go for the small single-host simulation. Its standard library covers HTTP, concurrency, AES-GCM and secure randomness, Go is already available, and tests can use a single executable/service. Rust offers memory safety and strong modelling but adds async/runtime and ecosystem decisions with modest benefit for this workload. The SQLite driver is modernc.org/sqlite: maintained, BSD-licensed and free of C code, so the server builds with the Go toolchain alone. It links 8 modules in total. SQLite is sufficient for one writer topology and modest throughput; choose PostgreSQL only if concurrency/availability evidence warrants it.

Keep HTTP/gateway ingress, message authentication, rate limiting, transaction service, ledger, migrations and health endpoints modular. Use a single SQLite transaction to claim the idempotency key, check available simulated balance, post balanced entries and record outcome/audit event. Bind keys to client and request digest; conflict on same ID with different content. Use protected localhost/boundary configuration, per-device limits, bounded payloads, synthetic payee allowlists, readiness checking and a separate status query. Keep the Android gateway as relay and let the backend validate end-to-end envelopes. Prefer USB relay in the lab to avoid any internet dependency on the S23 or paid gateway requirement.

The implementation is in `simulator/`. See [SIMULATOR.md](SIMULATOR.md) for the protocol and its rules.
