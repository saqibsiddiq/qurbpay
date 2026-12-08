# From fake money to real payments

Researched 2026-12-08. This is engineering research, not legal advice. QurbPay has no sponsor, approval, certification or production access, and nobody has been contacted.

## Summary

1. QurbPay cannot process real payments alone. A UPI app takes part only through a sponsoring bank, and NPCI approves each participant.
2. **No approved product found covers QurbPay's main idea.** NPCI's Consolidated Circular defines 123PAY as calls, missed calls and an app *pre-installed on feature phones*. It does not mention SMS as a way to pay, and neither permits nor forbids it for an app installed on a smartphone. NPCI would have to say whether it can be approved.
3. SMS payments probably do not qualify for RBI's relaxed offline rules, so full two-factor authentication would apply.
4. **Passing a scanned code to another UPI app will not work for most people.** UPI rules bar person-to-person payments and small shops from this route. See below.
5. The protocol in `simulator/` is for learning and testing. A real service must use the partner's approved protocol and NPCI's authentication.

Ask question 2 before spending money on a company, audits or lawyers.

## What the rules say

Evidence: **A** official text read. **C** secondary source.

| Topic | Finding | Evidence | Meaning for QurbPay |
| --- | --- | --- | --- |
| Taking part in UPI | NPCI approves banks, PSPs and app providers (TPAPs). A TPAP is a service provider to a PSP bank and takes part through it. | A, [NPCI roles as published by Google Pay](https://pay.google.com/intl/en_in/about/external/npci/) | A sponsoring bank is unavoidable for making payments in the app |
| Audits | The PSP must ensure that the TPAP's app and systems are audited. RBI, NPCI and their nominees may inspect them. | A, same | Budget for an independent security audit |
| Complaints | Users complain to the TPAP first, then the PSP, their bank and NPCI. The app must offer a way to do so. | A, same | Needs staffed support, not just an app |
| Data location | Payment data must be stored only in India, including names, mobile numbers, references and amounts. This reaches service providers and vendors. | A, [RBI FAQ](https://rbi.org.in/scripts/FS_FAQs.aspx?Id=130) | No foreign hosting, crash reporting or analytics that receive payment data |
| Authentication | Since 1 April 2026 domestic digital payments need two distinct factors, one of them unique to the transaction, unless exempt. The issuer must fully compensate losses caused by non-compliance. | A, [RBI Directions 2025](https://www.rbi.org.in/Scripts/NotificationUser.aspx?Id=12898&Mode=0) | Banks will be strict. A device key alone is one factor |
| Offline exemption | Small offline payments are exempt, but "offline" means needing neither internet **nor telecom connectivity**, face to face. Limits are ₹500 per payment, or ₹1,000 for UPI Lite. | A, [RBI offline framework](https://www.rbi.org.in/Scripts/NotificationUser.aspx?Id=12215&Mode=0) | SMS uses telecom, so our reading is that the exemption does not apply |
| 123PAY scope | IVR, missed calls and a "pre-installed application in feature phone". The introduction says that 123PAY and the voice service Hello! UPI together serve feature phones and smartphones. | A, [UPI Consolidated Circular](https://www.npci.org.in/uploads/UPI_Consolidated_Circular_0641e910f7.pdf) section 19 | A smartphone can use the call routes. An installed app paying by SMS is not among the listed forms |
| 123PAY authentication | Feature phone and voice payments must use NPCI's Server-Side Common Library. | A, sections 5.21 and 19.1.1 | The PIN flow belongs to NPCI and the bank. QurbPay must never design its own |
| Opening UPI apps with a payment link (intent) | Not allowed for person-to-person payments or for offline merchants that are not "verified". Verified merchants are in listed sectors or have a turnover of at least ₹50 crore. | A, sections 7.8 and 7.9 | The duty falls on the banks, so payments handed over by QurbPay would be refused for most shops and all individuals |
| Changing a code | Apps must not alter the values in a QR or link unless expressly permitted. | A, section 2.8 | QurbPay already passes codes on unchanged |
| Names | The name in a QR must not be shown as the beneficiary's name. The bank-verified name must be shown before payment. | A, sections 2.13 to 2.15 | QurbPay labels it as unverified, but uses it as the heading in History. Change this |
| Masking | Mobile numbers, UPI IDs containing them and account numbers show only the last four digits on all user-facing screens. | A, section 4.7 | Done in History. QurbPay shows the full ID before payment so that it can be checked, which a UPI app could not do |
| QR types | A UPI app must read UPI QR and Bharat QR codes. | A, section 2.4 | Bharat QR support would be required |
| Asking for status | At most 3 requests per payment, the first after 60 seconds. If UPI answers "not found" in the first two hours, the PSP must check settlement records instead of assuming failure. | A, sections 12.4 and 12.5 and the API usage table | Supports the simulator's rule that "not found" is not proof of failure |
| 123PAY limit | ₹10,000 per payment, raised from ₹5,000. | C, [Business Standard](https://business-standard.com/industry/banking/upi-123-pay-rbi-extends-transaction-limits-here-are-key-changes-124112100913_1.html) | Confirm with the partner |
| Failed payments | Reversal deadlines and compensation apply when money is debited but not credited. | A, recorded in [FEASIBILITY.md](FEASIBILITY.md) | Needs daily reconciliation with the partner |
| Privacy law | The Digital Personal Data Protection Rules were notified in November 2025. Most duties, such as notice, consent, security and breach reporting, are reported to start in May 2027. | C, [India Briefing](https://www.india-briefing.com/news/dpdp-rules-2025-india-data-protection-law-compliance-40769.html) | Confirm dates with counsel and plan for them |

The circular is version 1.0, issued 18 September 2026, covering operating circulars up to 31 July 2026. Sections relevant to QurbPay were read from a copy the developer downloaded. It is addressed to banks, UPI app providers and other participants. QurbPay is none of these today, but its users depend on apps that are. OC-209 and OC-215, cited in FEASIBILITY.md, are not in its list of withdrawn circulars. Other NPCI documents that it refers to, such as the Procedural Guidelines and the app provider checklist, were not read.

## What exists and what is missing

| Area | Lab today | Needed for real payments |
| --- | --- | --- |
| Authority to pay | Pretend bank on a laptop | Sponsoring PSP bank, NPCI approval and certification |
| User authentication | Device key only | Partner's registration, device and SIM binding, and UPI PIN through NPCI's library |
| SMS route | Phone texts itself, user taps Send | Partner's receiving number with delivery commitments, and registration under TRAI's commercial SMS rules for replies |
| SMS on Android | No SMS permission | Manual sending, or Google Play approval for restricted SMS permissions |
| Keys | Unencrypted on the laptop | Hardware-protected keys at the operator, with rotation and revocation |
| Uncertain outcomes | Tested state machine, idempotency and status rules | The same rules against the partner's status service, plus reconciliation and refunds |
| Operations | None | Monitoring, incident response, support, fraud handling and audit logs in India |
| Legal entity | Individual developer | Probably a company, with contracts and insurance. Confirm with the partner |

The handling of uncertain outcomes is the part of this project most likely to carry over.

## Who to approach, and what to ask

Work from top to bottom and stop if an answer rules the idea out.

### 1. NPCI, or a bank or provider already live on 123PAY

NPCI publishes its [123PAY partner banks and voice service providers](https://www.npci.org.in/what-we-do/upi-123pay/live-members). The page was unavailable when checked.

- Section 19 of the Consolidated Circular lists IVR, missed calls and apps pre-installed on feature phones. Does any approved UPI product allow payment by SMS from an app the user installs on a smartphone?
- If not, is there a process for proposing one?
- Is an SMS specification available to prospective partners, and on what terms?
- May a smartphone app scan a merchant QR and start a 123PAY payment with it?

### 2. Sponsoring PSP bank

- Do you sponsor new TPAPs, and what company size, capital and track record do you need?
- Which part could an open-source project supply: the app, a software library or only the idea?
- Who performs registration, device binding and PIN entry?
- How do we get authoritative status for our own transaction reference, and what happens when it is unknown?
- What are the fees, minimum volumes, liabilities, insurance needs and expected timeline?

### 3. 123PAY solution provider

- Which phones, banks and operators are supported, and is there a test environment?
- How are duplicate, late and lost messages handled?
- How are replies authenticated to the phone?
- Can you license your service to another app?

### 4. SMS provider

- Can users send to a receiving number on every operator, and what does each message cost the user?
- What are the measured delivery times and loss rates by operator?
- Can reply templates registered under TRAI's rules carry encrypted text that changes every time? If not, the design must change.

### 5. Security auditor

- Are you CERT-In empanelled and accepted by the sponsoring bank?
- What is the scope and price for the Android app, server, key handling and SMS protocol?
- What evidence should we collect during development?

## Realistic routes for a solo developer

| Route | Cost and effort | Outcome |
| --- | --- | --- |
| A. Keep QurbPay as a helper | Lowest. No partner for processing | Offline scanner, safety checks, history and handoff to `*99#`. When online, users scan shop codes in their own UPI app. Get a legal view before public release |
| B. Offer the work to an existing 123PAY provider or bank | Low. Needs a clear demonstration | They hold the approvals and use the design, tests or code |
| C. RBI [Regulatory Sandbox](https://www.rbi.org.in/Scripts/BS_PressReleaseDisplay.aspx?prid=61033) | Medium. Accepts applications at any time. RBI names companies, LLPs, partnership firms and financial institutions as applicants, so an individual probably needs a registered entity | Supervised live testing if accepted. Sandbox entry is not an approval to operate |
| D. Become a TPAP | Highest. Vendor guides estimate 3 to 9 months after finding a bank (C). No official fee was found | Full UPI app with continuing compliance duties |

**Recommendation:** continue with A, and ask the questions in step 1 to see whether B is possible. Consider C only with a bank's interest. D is unrealistic without funding and a team.

Hackathons are another low-cost way to meet banks. No open call for offline payments was found. RBI lists its own on the [HaRBInger page](https://www.rbi.org.in/scripts/FS_RBIHackathon.aspx).

## Draft first message

Not sent. The developer should review it, add contact details and decide whom to send it to.

> Subject: Question about SMS-based UPI payments from smartphones
>
> I am an independent developer in India. I have built an open-source laboratory prototype that shows how a smartphone without mobile data could exchange encrypted payment messages by SMS. It uses synthetic money only and is not connected to UPI or any bank.
>
> Section 19 of the UPI Consolidated Circular (version 1.0, 18 September 2026) describes UPI 123PAY as covering IVR, missed calls and apps pre-installed on feature phones. Could you tell me:
>
> 1. whether any approved UPI product allows SMS-based payment from an app installed on a smartphone, and
> 2. if not, whom I should contact to propose or discuss one?
>
> I can share the design, the test results and a short demonstration. I am not asking for production access.

## Conditions before any real payment

All of these are required, in writing where they involve another party:

- Confirmation that the product and channel are permitted
- A signed agreement with the sponsoring bank and NPCI approval through it
- The partner's authentication and protocol in place of the laboratory protocol
- Authoritative status, reconciliation and refunds tested in the partner's test environment
- An independent security audit with serious findings fixed
- Payment data stored only in India, and a working complaints process
- The developer's explicit decision to enable it

Until then `UPI_APP_HANDOFF` stays off in release builds, and the simulation stays out of them.
