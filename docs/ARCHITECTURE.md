# Proposed architecture

Android flow: CameraX + bundled ZXing → Kotlin payment draft → Compose review → explicit channel selection → transport adapter → state machine and Room journal. Manual input enters the same draft validation path. Retain bounded fields only. Disable release backup of sensitive local history and avoid storing raw QR, message payloads or screenshots. QR rules form an explicit supported subset. Keep dynamic amount and reference together and avoid rewrites that invalidate signed content.

A transport reports availability with an observation time, reason and confidence, launches a user-authorised attempt and exposes permitted status queries. The domain records attempt identity before leaving the app. Local and external signals are typed by evidence origin. Rank eligible channels before initiation only. Keep one unresolved attempt per draft/order and surface its existing status rather than opening another channel. Separate lab and future production adapters through build configuration and trust roots.

Online handoff requires validated internet and an eligible handler. USSD opens the dialer for a constant code; IVR opens a vetted provider number only with confirmed eligibility. Simulation uses explicit simulation labels and isolated keys and state. SMS and 123PAY production implementations remain disabled.

## Implemented parser subset

The dependency-free JVM parser in `payment-core` accepts `upi://pay` URIs carrying a syntactically valid `pa` and optional `pn`, `am`, `cu`, `tr`, `tn` and `mc`. The draft defaults to INR when omitted. Percent encoding is decoded once and literal plus signs are preserved. Duplicate decoded keys, malformed escapes, control/bidi characters, unknown fields (including signatures) and amounts outside positive integer paise range are rejected. Syntactic checks leave payee identity and payment eligibility unverified. Keep confirmation and rail-specific limits in the future application/transport layer.

## Backend decision

Choose Go for the small single-host simulation. Its standard library covers HTTP, concurrency, AES-GCM and secure randomness, Go is already available, and tests can use a single executable/service. Rust offers memory safety and strong modelling but adds async/runtime and ecosystem decisions with modest benefit for this workload. Evaluate a maintained SQLite driver against pinning, build footprint, license and advisories before choosing it. SQLite is sufficient for one writer topology and modest throughput; choose PostgreSQL only if concurrency/availability evidence warrants it.

Keep HTTP/gateway ingress, message authentication, rate limiting, transaction service, ledger, migrations and health endpoints modular. Use a single SQLite transaction to claim the idempotency key, check available simulated balance, post balanced entries and record outcome/audit event. Bind keys to client and request digest; conflict on same ID with different content. Use protected localhost/boundary configuration, per-device limits, bounded payloads, synthetic payee allowlists, readiness checking and a separate status query. Keep the Android gateway as relay and let the backend validate end-to-end envelopes. Prefer USB relay in the lab to avoid any internet dependency on the S23 or paid gateway requirement.
