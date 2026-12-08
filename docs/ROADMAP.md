# Implementation plan

Estimates are solo development effort in working days and exclude partner lead times. Local development assumes existing laptop, S23 and internet for dependency setup. Cash estimates are planning assumptions.

| Milestone | Dependencies and work | Acceptance | Effort / cost |
| --- | --- | --- | --- |
| 0. Research | Public documentation and environment inspection | Evidence, availability unknowns, production gates and first executable slice documented | 1–2 days, ₹0 |
| 1a. Parser and scan | Install SDK and matching JDK, pin AGP/Kotlin/Compose and verified wrapper, CameraX and ZXing core | Synthetic parser suite rejects malformed payloads; cold-start QR decode with radios off on S23 | 3–5 days, ₹0 |
| 1b. MVP UI | Compose, Room with migration tests, parser, synthetic data, safe dialer trial | Review shows original VPA and exact paise; history, logs and post-payment screens mask mobile-number-style VPAs; both themes; process death preserves history; dialer leaves status unknown; no SMS/phone permissions by default | 5–8 days, ₹0 |
| 2 and 5. Transports and state | Typed capability/evidence model, persistent attempt identity and journal; fake intent, USSD, IVR and SMS adapters; disabled 123PAY placeholder | Invalid and stale transitions rejected; unknown never triggers fallback; crash recovery and authority tests pass | 4–7 days, ₹0 |
| 3 and 6a. Local simulation | Go, SQLite and lab keys; fake SMS first, then wired remote test path | Authenticate responses and reject tampering, replays and expired requests; concurrent duplicates debit synthetic balance once | 5–9 days, ₹0 |
| 3 and 6b. Physical SMS | Two controlled SMS-capable endpoints, SIMs and reachable laptop from gateway | S23 mobile data and Wi-Fi off; authenticated request/status round trip; lost/reordered responses reconcile without replaying debit | 3–6 days, existing plans or actual SIM/SMS costs; second device loan target ₹0 |
| 4 and 7. Harden and validate | Threat review throughout; emulator/host and S23 matrix, spare operator SIMs where available | Automated fault tests pass; actual carrier/device observations captured; restore/security issues fixed before demo | 4–8 days, existing equipment or actual SIM charges |
| 8. Production readiness | PSP bank, NPCI route, 123PAY provider, communications provider and auditors | Written certification scope, sandbox acceptance, authenticated status, security review, dispute and operational ownership, approvals before enablement | Documentation 2–4 days; commercial/audit costs and timelines quote-dependent |

Prefer physical S23 testing to running an emulator concurrently with large builds on 16 GB. Start with command-line Android tools or Android Studio's SDK Manager. Select supported JDK/AGP/Gradle versions together using the [AGP compatibility table](https://developer.android.com/build/releases/gradle-plugin), then record installed platform/build-tools and wrapper checksum. Verify artifact fetching from an authorised environment and APK install over ADB. Existing Gradle cache does not establish a usable SDK.

Milestone 1a has a standalone parser and fixture suite. The JVM checks and S23 scanner remain open. For milestone 1a use synthetic unsigned static/dynamic `upi://pay` fixtures. Test duplicate fields, percent-encoding, unsupported schemes, signed or opaque variants, control/bidi characters, overlong inputs, exact INR decimal arithmetic and overflow. A signed or otherwise unsupported QR may still be displayed with clear limits, but the MVP will not edit and forward it. Scope the first build to this slice before adding adapters.

At each implementation milestone run the applicable build and unit, integration and end-to-end tests, inspect permissions, dependencies and input boundaries, fix findings, update the result record and checkpoint changes when Git is available. Hosted infrastructure begins at ₹0. Commercial messaging and audits require quotes and prior authorisation.
