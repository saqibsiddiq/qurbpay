# Transaction state machine

Implemented in `PaymentStateMachine`. Changes by the app alone are limited to CREATED → AWAITING_AUTHORIZATION or CANCELLED, AWAITING_AUTHORIZATION → UNKNOWN or FAILED, and SUBMITTED or PENDING → UNKNOWN. All others need an authenticated payment authority, which does not exist yet. A test compares the code with the table below.

| From | Allowed next states |
| --- | --- |
| CREATED | AWAITING_AUTHORIZATION, CANCELLED |
| AWAITING_AUTHORIZATION | SUBMITTED, UNKNOWN, CANCELLED, FAILED |
| SUBMITTED | PENDING, UNKNOWN, SUCCESS, FAILED, REVERSED |
| PENDING | UNKNOWN, SUCCESS, FAILED, REVERSED |
| UNKNOWN | SUBMITTED, PENDING, SUCCESS, FAILED, REVERSED |
| SUCCESS | REVERSED |
| FAILED, REVERSED, CANCELLED | Terminal |

CREATED is a draft. AWAITING_AUTHORIZATION covers user interaction. SUBMITTED requires acceptance evidence; PENDING requires the authority to report processing. UNKNOWN includes returning from the dialer with no trustworthy result, timeout after possible submission, and interrupted launch with ambiguous outcome. FAILED requires authoritative negative evidence or a proven pre-submission failure. CANCELLED requires proof of no submission. REVERSED records an authoritative reversal linked to the original payment. SUCCESS requires the real PSP/bank's correlated evidence, or lab ledger authority displayed as **Simulation successful** for a synthetic payment.

Persist the attempt ID and a launch marker before invoking an external UI. Recover an ambiguous launch as UNKNOWN after process death. Reject illegal transitions, duplicate outcome events, old partner event versions and contradictions; log a bounded audit event and reconcile contradictions against the authoritative source. Persist state and journal atomically. Store evidence reference, source, observed time and prior/new state. Timeouts never become failure by default. When available, reconcile using the original reference without resubmitting. For manual handoff without an authoritative lookup, display **Outcome unknown. Check your bank before trying again.**
