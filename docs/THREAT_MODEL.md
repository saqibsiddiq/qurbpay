# Threat model

Protect the user's intended payee/amount, submission uniqueness, transaction evidence, key material and history. Assume SMS is observable and modifiable and the user controls the lab's enrolled endpoints. Production bank channels and operational requirements remain provisional.

| Threat | Design control | Residual risk / test |
| --- | --- | --- |
| SIM swap, sender spoofing | Cryptographic device identity independent of phone number; out-of-band lab enrollment and revocation | Availability loss and social engineering; test valid sender with wrong key. |
| SMS interception, MITM | End-to-end AEAD; authenticate headers and status evidence | Operator sees metadata and can suppress traffic; test bit flips and wrong-direction keys. |
| Replay, duplicate requests, double debits | Expiry, immutable request digest, persistent idempotency claim and atomic ledger posts; no automatic fallback | Clock skew and stale outcomes; test concurrent duplicates and crash recovery. |
| Malicious QR | Bounded parser, reject ambiguous fields and unsupported shapes, drop links and unknown fields, never present an unchecked signature as trust, show VPA and immutable amount before handoff | Replaced QR can be syntactically valid; partner payee verification remains necessary. |
| Device theft, credential theft | Keystore, app-private storage, backup exclusions, no PIN/OTP handling, revoke keys | Unlocked device still exposes UI/history; exercise restore and revoked-device recovery. |
| Rooted or compromised phone | Keep auth in trusted partner UI; treat on-device assertions as untrusted; check partner device requirements | Malware can alter review UI or use an unlocked key; no strong assurance on rooted test device. |
| Backend compromise, insider abuse | Least privilege, per-device key separation, audit trail, controlled config and data access | Laptop administrator can alter lab ledger and keys; production requires stronger key and audit custody. |
| DoS | Size limits, per-device/endpoint rate limits, bounded parsing and queues, status backoff | Carrier outage and unauthenticated floods still disrupt service; keep outcome unknown. |
| Data leakage | Redact logs, minimise retention, exclude backups, keep synthetic accounts and gateway relay blind | Phone numbers, timing and SMS metadata can remain visible to operators. |
