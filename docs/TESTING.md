# Verification plan and result record

## Actual results for Phase 0

| Check | Observation |
| --- | --- |
| Host | CachyOS x86_64; ~15 GiB usable RAM reported, 15 GiB swap and 311 GiB free in workspace filesystem |
| Android toolchain | ADB 37.0.0 present; Gradle 8.14.3 distribution cached. Java/Javac, Gradle and sdkmanager absent from PATH. No JDK or Android SDK confirmed in checked locations; Android environment variables unset. |
| Backend tools | Go 1.27.1-X:nodwarf5, Rust/Cargo 1.98.0 reported by local binaries |
| Device access (re-inspected 2026-12-08) | S23 reachable over wireless ADB (android-tools 37.0.0); not listed by `adb devices` after the later host reboot. Model SM-S911B, Android 17 / API 37, One UI 9, build `S911BXXSAGZK4`. DSDS dual-SIM: slot 1 Airtel (loaded), slot 2 empty. Installed UPI handlers observed: BHIM, Google Pay, Kotak 811. Only `getprop` and package listing were run; no calls, SMS or app launches. |
| Git (re-inspected 2026-12-08) | No `.git` directory present; earlier read-only stub no longer exists. |
| JDK | Absent at first inspection. OpenJDK 21.0.13.1 installed later on 2026-12-08 with a full system upgrade (kernel 7.3.8). Android SDK installed the same day: platform 37.1, build-tools 36.0.0. |
| App, bank and carrier tests | No app or backend exists to build or test. No carrier calls, SMS or real financial operations were executed. |

## Actual results for the first parser version

Observed 2026-12-08 on OpenJDK 21.0.13.1 with the Kotlin 2.0.21 compiler bundled in the cached Gradle 8.14.3 distribution. The `kotlinc` command in the README was not itself run.

| Check | Observation |
| --- | --- |
| Compile with `-Werror` | Failed at first: the generated `UpiDraft.copy()` exposed the internal constructor. Clean after adding `@ConsistentCopyVisibility`. |
| Synthetic fixtures (`ParserChecks.kt`) | 46 of 46 passed, before and after the fix. |
| Draft tampering from another module | Before the fix, `copy(payeeVpa = "not validated")` compiled and ran. After it, the same code is a compile error. Manual check, not yet in the automated suite. |
| Random input | 1,000,000 generated strings, fixed seed, no exceptions. Ad hoc run, not in the repository. Only 3 inputs were accepted, so this exercises rejection paths and says little about accepted ones. |
| Compatibility probe (synthetic URIs) | Rejected: `mode`/`purpose`/`orgid`, `sign`, an unencoded space in `pn`, empty `am` or `mc`, `am=0`, a trailing `&`, and a zero-width joiner in an Indic name. No real merchant QR was tested. |

An earlier attempt the same day could not compile because no JDK was installed.

## Actual results for the scanner build 0.1.0

Observed 2026-12-08. Gradle 9.6.1, Android Gradle Plugin 9.5.3, Kotlin 2.4.21, JDK 21. This parser replaces the first version, and its fixtures moved to JUnit.

| Check | Observation |
| --- | --- |
| JVM tests | 20 of 20 passed: parser 10 (one runs 200,000 generated links), amount format 1, QR decoder 7, scan state 2. |
| Lint, debug and release builds | Passed with warnings treated as errors. The release APK is unsigned and was not run. |
| APK permissions | `CAMERA`, plus AndroidX's app-private receiver permission. No `INTERNET`. |
| Known advisories | OSV reported one: CVE-2026-102554 in Guava 33.2.1, a memory exhaustion flaw in deserialization, brought in by CameraX 1.7.0. App code does not deserialize untrusted data. The build now requires 33.7.2-android, the first fixed version, and a repeat OSV check of all 128 release libraries found none. |
| S23 launch | Debug build installed over wireless ADB. Cold start 698 ms, permission prompt shown, live back-camera preview visible, no crash. |
| S23 QR scan | Passed, reported by the user: all five fixture codes gave the expected result. |
| S23 offline | Passed, reported by the user. Whether airplane mode was also tried was not stated. No real merchant QR result was reported. |

### Scanner check to run

1. Open [the test codes](fixtures/test-qr-codes.html) on the laptop and scan each one. The expected result is printed under each code.
2. Force-stop the app, turn off Wi-Fi and mobile data, open it and scan code 2 again. Wireless ADB disconnects at this point, which is expected.
3. Repeat step 2 in airplane mode.

## Actual results for build 0.2.0 (amount, manual entry, history, `*99#`)

Observed 2026-12-08.

| Check | Observation |
| --- | --- |
| JVM tests | 38 of 38 passed: parser 10, payment rules 6, state machine 3, amount format 1, QR decoder 7, payment flow 11. |
| Database tests on the S23 | 5 of 5 passed on Android 17, using a separate database file. They cover reopening the database with an attempt in progress, refused state changes, duplicate lookup and ordering. |
| Lint, debug and release builds | Passed with warnings treated as errors. The release APK is unsigned and was not run. |
| APK permissions | Unchanged: `CAMERA` and AndroidX's app-private receiver permission. |
| Known advisories | OSV found none in 136 release libraries. |
| S23 launch | Starts without a crash. |
| Handoff and return on the S23 | Passed, from the app's own database after the user's test. Two attempts with fixture addresses were saved before the handoff, and both became UNKNOWN on return. |
| App closed during a payment on the S23 | Passed. Android logged the app's removal from recent apps 3 seconds after an attempt started. The attempt survived and became UNKNOWN when the app was reopened. |
| User note on the S23 | Passed. An attempt marked as paid kept the state UNKNOWN. |
| Crashes during the user's test | None in the Android crash log. |
| Number shown in the phone app, duplicate warning, reference message, masking and themes on the S23 | The user reported testing as done without giving individual results. These leave no record in the app, so they are **not confirmed**. |
| `*99#` menu on Airtel, 2026-12-08 | The menu opened on the S23 with an Airtel SIM and recognised the linked bank. Options in English: 1 Send Money, 3 Check Balance, 4 My Profile, 5 Pending Requests, 6 Transactions, 7 UPI PIN. Read from the screen with the user's permission. Whether Wi-Fi and mobile data were off was not recorded. |
| `*99#` Send Money submenu, 2026-12-08 | Options in English: 1 Mobile No., 3 UPI ID, 4 Saved Beneficiary, 5 IFSC and A/C No., 00 Back. This matches the steps shown in the app. The app does not give option numbers, because other banks may number them differently. |
| `*99#` steps after choosing UPI ID, including whether the payee name is shown before the PIN | **Not tested.** Project rules exclude real payments during development. |
| `*99#` with Wi-Fi and mobile data off | Worked through the direct code `*99*1*3#`, called from QurbPay 0.9.0 and confirmed by the owner on 2026-12-08. |

### Payment flow check to run

Use fixture codes and made-up addresses only. Do not enter a UPI PIN.

1. Scan code 1, enter 10.50 and tap Next. The next screen shows ₹10.50 and the full UPI ID.
2. Tap **Open phone app**. It shows `*99#` and has not called. Return to QurbPay without calling. The payment shows **Outcome unknown**.
3. Repeat step 1 with the same amount. A warning appears and the button stays disabled until the box is ticked. Go back.
4. Open History, choose the payment and mark it as not paid. Repeat step 1. The warning is gone.
5. Open the phone app again, then close QurbPay from recent apps. Reopen it. The interrupted payment appears as **Outcome unknown**.
6. Scan code 2. The app explains that its reference cannot be sent through `*99#`.
7. Choose **Enter UPI ID** and try `fixture`, then `9000000001@sandbox`. The first is refused. After starting a payment with the second, History shows `••••••0001@sandbox`.
8. Check the screens in light and dark themes.
9. Optional: call `*99#`, note whether a menu appears and what its options are, then cancel.

## Actual results for the simulated bank

Observed 2026-12-08 on the laptop with Go 1.27.4 and modernc.org/sqlite 1.64.0. All messages were simulated. No SMS was sent and no phone was involved.

| Check | Observation |
| --- | --- |
| Go tests with race detection | 30 of 30 top-level tests passed. |
| Unreliable network | 400 payments with 30% of messages lost, 30% duplicated and delays up to 20 minutes. Every payment resolved, phone and bank agreed on each one, and no account was charged twice. Passed with 7 random seeds. |
| Server killed during payments | The real program was killed 8 times while handling 18 payments. In one round the bank had made 13 payments but only 12 answers got out. After resending everything, each payment was charged once and the books balanced. This covers a killed process, not a power failure. |
| Altered messages | Every single-character change to a sample payment, and every truncation, was rejected. |
| Fuzzing | 30 seconds on each of 2 targets without a failure. |
| Deliberate faults | 8 safety rules were broken one at a time. Three first went unnoticed and one attempt did not compile. After tests were added or tightened, all 8 were detected. |
| Known advisories | OSV found none in the 8 linked modules or the Go 1.27.4 standard library. |

## Actual results for the phone side of the simulation

Observed 2026-12-08 with the S23 connected over wireless ADB. Messages travelled through the relay, **not by SMS**, and the phone's Wi-Fi was on.

| Check | Observation |
| --- | --- |
| JVM tests | 50 of 50 passed, including 12 new ones. The Kotlin client produces the Go bank's sample requests byte for byte and reads its sample reply. |
| End to end on the S23 | 3 of 3 runs passed with 15 payments each, 30% of messages lost, 30% of the rest duplicated and delays up to 5 or 12 seconds. The client was closed and reopened from storage while payments were in flight. |
| Phone compared with bank | Equal in every run: 9, 7 and 11 payments of ₹1 counted on the phone, and 900, 700 and 1100 paise received by the shop. The books balanced each time. |
| Android Keystore | Importing, encrypting and decrypting worked on the S23. Whether the keys are held in secure hardware was not checked. |
| Release APK | Contains none of the simulation's activity, strings or protocol prefix. Permissions are unchanged in both builds. |
| History database tests on the S23 | 5 of 5 passed again. |
| Simulation screen, used by the user | Passed for steps 1 to 3 below, from the records of both sides. Payments of ₹10 and ₹200 succeeded and ₹2,000 was refused for insufficient balance. Phone and bank agree on all three, each settled about 1 second after sending, and the books balance. Steps 4 and 5 are **not confirmed**. |

### Simulation screen check to run

1. Start the bank and the relay as described in [SIMULATOR.md](SIMULATOR.md), then open **QurbPay Simulation**. A payment form appears.
2. Send 10 to `shop@sandbox`. It changes from waiting to **Simulation successful** within a few seconds.
3. Send 2000. It fails, because the pretend account holds ₹1,000.
4. Stop the relay and send 5. It keeps waiting. Start the relay again without `-enrol`. It succeeds.
5. Open the normal QurbPay. Its history shows none of these payments.

## Actual results for build 0.3.0 (handoff to other UPI apps)

Observed 2026-12-08. No UPI app was opened and no payment was made.

| Check | Observation |
| --- | --- |
| JVM tests | 55 of 55 passed. New ones cover channel order and reasons, unchanged handoff of the scanned text, and no automatic switch between channels. |
| Tests on the S23 | 9 of 9 passed, and the relay test was skipped because the bank was not running. They cover upgrading a version 1 database, recording the channel, and building the intent with the scanned text intact. |
| Migration test library | Room's own migration helper failed on the S23 because of a library version clash. It was replaced with a test that creates a version 1 database and opens it with the current code. |
| UPI apps found on the S23 | BHIM, GPay and WhatsApp. Kotak 811 is installed but does not offer to open `upi://pay` links. |
| APK permissions | `CAMERA` and the new `ACCESS_NETWORK_STATE`. Still no `INTERNET`. |
| Release APK | Has no manifest entry for finding UPI apps. Not run. |
| Known advisories | OSV found none in 136 release libraries. |
| GPay with a fixture code | Reported by the user: GPay opened and would not pay. This is expected for an address that does not exist. The exact message was not recorded. UPI rules also bar links of this kind for individuals and most small shops, so a real shop code may be refused too. |
| BHIM with a fixture code | Reported by the user: BHIM does not work while Android's Developer options are on. Testing it means turning them off, which also disconnects ADB. |
| WhatsApp, channel order offline, and History after the upgrade | **Not confirmed.** |

### UPI app check to run

Use fixture codes and do not enter a UPI PIN.

1. With internet on, scan code 2. **Another UPI app** comes first and `*99#` explains why it cannot be used.
2. Open each listed app in turn, ticking the duplicate warning when it appears. Note whether the app opens and what it says. It should refuse the address, because `fixture@sandbox` does not exist.
3. Return to QurbPay. The payment shows **Outcome unknown**.
4. Turn off Wi-Fi and mobile data and scan code 1. `*99#` comes first, and the other option says that the phone looks offline.
5. Enter a UPI ID by hand. Only `*99#` is offered.
6. Check that payments from the earlier version are still in History.

## Actual results for the real SMS mode

| Check | Observation |
| --- | --- |
| Relay tests | Passed on 2026-12-08 with a fake phone: both directions cross the network, one message at a time, late and unsent messages, inbox parsing, and refusal of unexpected text in shell commands. |
| First attempt on 2026-12-08 | No SMS left the phone. With Wi-Fi on, the relay opened Google Messages, but the phone's SMS storage held no simulation text, sent or received. The cause is not confirmed: either Send was not tapped or the message went as RCS chat. The relay gave no explanation and 17 messages queued up from repeated questions. The relay now reports whether each text was sent as SMS, and the app allows one question every 2 minutes. |
| Real SMS through Airtel, 2026-12-08 13:14 | Passed once. A fake payment of ₹200 crossed the network as SMS from the S23 to its own number, the bank accepted it, and the reply came back the same way. Phone and bank agree and the books balance. |
| Texts in that run | 2 sent, 2 arrived, both unchanged. Request: 102 characters, about 1 second in the network. Reply: 107 characters, about 2 seconds. The network timestamp has a resolution of 1 second. |
| Time for the user | 107 seconds from starting the payment to seeing the result, mostly spent on tapping Send. |
| Lost payment resolved over real SMS | Passed. A payment of ₹5 never reached the bank. After it expired, the phone asked for its status by SMS, the bank answered that it had no such payment, and the phone then marked it as failed. The bank has no record of it and the books balance. 2 more texts were sent and both arrived within about 2 seconds. |
| Conditions | Mobile data off, **Wi-Fi on** because the relay used wireless ADB. Android's SMS storage confirms that both messages were SMS and not RCS. |
| Wi-Fi and mobile data both off, weak signal, loss over real SMS, charges | **Not yet tested.** The first needs a USB data cable. |

## Actual results for build 0.4.0 (deletion, hardening, UPI app handoff removed)

Observed 2026-12-08.

| Check | Observation |
| --- | --- |
| JVM tests | 51 of 51 passed. Tests for the removed handoff are gone and one for deletion was added. |
| Tests on the S23 | 8 of 8 passed. After deletion, the payee, name and attempt ID no longer appear in any database file. |
| End to end on the S23 over the relay | Passed again after the relay fixes: 11 of 15 payments on the phone, 1100 paise at the bank, books balanced. |
| Go tests with race detection, lint and release build | Passed. |
| New payment screen, delete buttons and History headings | **Not yet tested by hand.** |

### Check to run

1. Scan code 1 and enter an amount. With internet on, **With internet** comes first. Offline, `*99#` comes first.
2. Open History. Each entry is headed by its UPI ID and not by a name.
3. Open one payment and delete it. Then use **Delete all history**. Both ask first, and a warning appears if an outcome is unknown.
4. Open the recent apps list. QurbPay's content is hidden.

## Hindi, build 0.5.0

| Check, 2026-12-08 | Observation |
| --- | --- |
| Completeness | Passed. An automated test compares every text with the English one for amounts, `*99#`, PIN, SIM, UPI ID and the number of steps. |
| Release build | Contains Hindi and English. Not run. |
| Wording checked by a person | Done by the developer on 2026-12-08. See [the review sheet](translations/hindi-review.md). |
| Option names in the Hindi `*99#` menu | **Not yet tested.** |
| Layout on the S23 | **Not yet tested.** On Android 13 and later: Settings → Apps → QurbPay → Language. |

## Actual results for build 0.12.0 (Bluetooth in the demo)

Observed 2026-12-09. The real app changed only in the position of one dot.

| Check | Observation |
| --- | --- |
| JVM tests | 74 of 74 passed. New ones cover no shop, leaving during the search, and repeating a question. |
| Shop program | 7 of 7 tests passed. BlueZ on the laptop accepted its service and advertisement. |
| Lint and release build | Passed. The release APK has no Bluetooth permission and no trace of the demo. |
| Tests on the S23 without Bluetooth | 9 passed and the Bluetooth test was not run. A lying shop could not settle a payment. SMS route over the unreliable relay: 10 of 15 paid, 1000 paise at the bank, books balanced. |
| First payment over real Bluetooth, S23 to laptop | Passed. The owner was asked to use airplane mode with only Bluetooth on, and reported that it worked without a request to pair. The shop program passed on one message of 102 characters and the bank's answer of 107 within the same second. The bank's books balanced. |
| No shop nearby | Covered by the tests above. On the S23 by hand: **not individually confirmed.** |
| Repeated payments with lost messages over real Bluetooth | **Not yet tested.** |

## Actual results for build 0.11.0 (one Done button)

Observed 2026-12-09. After the bank's dialog there is one button, Done. Notes about the result moved to History, and Home no longer counts unknown payments.

| Check | Observation |
| --- | --- |
| JVM tests | 71 of 71 passed. |
| Lint and release build | Passed. Not signed or run. |
| On the S23 | **Not yet tested.** |

## Actual results for build 0.10.0 (one Pay button)

Observed 2026-12-08. The owner asked for one button, so paying now takes one tap from the amount.

| Check | Observation |
| --- | --- |
| JVM tests | 71 of 71 passed. New ones check that one tap starts one payment, and that it never skips a warning, a blocked code or the choice of the phone app. |
| Screens drawn on the laptop | The changed screens were inspected in English, and two of them in Hindi. |
| Lint and release build | Passed. Not signed or run. |
| New Hindi texts | Approved by the owner on 2026-12-09. |
| On the S23 | The owner reported on 2026-12-09 that one tap on Pay works. |

## Actual results for build 0.9.0 (bank menu without the phone app)

Observed 2026-12-08.

| Check | Observation |
| --- | --- |
| Direct code `*99*1*3#` | Dialled by the owner in the phone app on the S23. They report that it asks for a UPI ID straight away. |
| JVM tests | 69 of 69 passed. New ones cover saving before the call, UNKNOWN at once, refusal of the permission, no switch to another channel, and a hostile payee that must not change the number. Android's call service was imitated. |
| Screens drawn on the laptop | The new screens were inspected in English, in Hindi and with large text. |
| Lint and release build | Passed. `CALL_PHONE` is the only new permission. |
| Signed release | Signature verified, and the file has no trace of the demo. Installed on the S23 on 2026-12-08. The owner was asked to scan a code, open the bank menu without internet, cancel and look at History, and reported that it worked. |
| New Hindi texts | Approved by the owner on 2026-12-08. |
| Calling from QurbPay on the S23, Airtel | The owner followed the check below and reported that it worked. The app holds two trials of ₹10 to a sandbox address, 81 seconds apart, both UNKNOWN with the note "not paid". The permission was granted. |
| Same with Wi-Fi and mobile data off | Worked, confirmed by the owner. |
| Pasting the UPI ID into the bank's dialog | Worked, confirmed by the owner. Nothing was sent. |
| Phone app | Did not flash up, confirmed by the owner. |
| Automated tests on the S23 | 8 of 8 passed without using the screen. Demo payments over the unreliable relay: 13 of 15 on the phone, 1300 paise at the bank, books balanced. |

### Check to run on the S23

1. Scan test code 1, enter 10 and tap **Open bank menu**. Allow calls.
2. Expected: the bank's question for a UPI ID appears on top of QurbPay and the phone app does not open. Note anything else that flashes up.
3. Hold the text field and check that **Paste** offers the UPI ID. Do not send it. Cancel.
4. Expected: QurbPay still shows the details, with **Not paid** and **Paid**. Tap **Not paid**.
5. Repeat with Wi-Fi and mobile data off.

## Actual results for build 0.8.0 (dark dot-matrix design)

Observed 2026-12-08. The owner approved the look and the new Hindi texts.

| Check | Observation |
| --- | --- |
| JVM tests | 59 of 59 passed. |
| Lint and release build | Passed after four unused icons were removed. Permissions are unchanged. The release build was not run. |
| Tests on the S23 | 8 of 8 passed without using the screen. Demo payments over the unreliable relay: 11 of 15 on the phone, 1100 paise at the bank, books balanced. |
| Screens on the S23 | **Not yet tested by hand.** Follow the check below. The dots move while a demo message is on its way. |

## Actual results for build 0.7.0 (QurbSpace design and joined demo flow)

Observed 2026-12-08 on the laptop. Build 0.6.0 had a different design, which the owner rejected. It was never installed.

| Check | Observation |
| --- | --- |
| JVM tests | 59 of 59 passed. They cover the demo flow from scan to one payment, refusal of addresses outside the sandbox, and limited questions. |
| Screens drawn on the laptop | 56 pictures of 31 screens and sheets: the real app in English and light, Hindi and dark, and five screens in Hindi with text at 160% on a small phone. Most were inspected by eye. This found an amount that was not centred and a Hindi word that broke in two, both fixed. The camera picture is a placeholder. |
| Lint and release build | Passed. The release APK has no trace of the demo, and its permissions are unchanged. It was not run. |
| New Hindi texts | **Not yet reviewed by a person.** |
| Tests on the S23 | 8 of 8 passed without using the screen. Demo payments over the unreliable relay: 13 of 15 on the phone, 1300 paise at the bank, books balanced. |
| Screens on the S23 | **Not yet tested by hand.** |

### Check to run on the S23

1. Start the bank and the relay, open **QurbPay Demo** and [the demo codes](fixtures/demo-codes.html).
2. Scan **Demo Tea Stall**, enter 20 and send. A green light travels round the mark until the result appears.
3. Scan **Demo Bookshop**. The amount is fixed at ₹45.
4. Scan **Not a sandbox address**. It is refused before an amount can be entered.
5. Open the normal QurbPay. Scan test code 1 and go up to the phone app without calling. On return, Home shows that 1 payment needs checking.

## Expected results and coverage to implement

| Case | Layer and expected result |
| --- | --- |
| Wi-Fi enabled, validated mobile data enabled | Device + fake intent handler; validated default IP observed and eligible online handler suggested only for a fresh attempt. |
| Wi-Fi/data disabled and cellular service available | S23; scan cold-start works, online channel unavailable, user can try evidenced manual handoff or lab SMS. |
| No radio service, weak signal, dual SIM | Device + typed fakes; unavailable or unknown shown accurately, user chooses SIM, signal alone gives no delivery guarantee. |
| Malformed QR and exact amount | JVM fixtures plus physical labels; reject ambiguity, hostile input, overflow and unsupported cases; preserve supported dynamic amount. |
| Duplicated SMS or concurrent backend requests | Integration; identical request produces same ledger result, different request under same ID rejected. |
| Replay, invalid tag/signature and expiration | Unit and integration; reject without ledger effect; test bad keys, stale response, invalid AEAD tag and future timestamps. Add signature tests if a protocol uses signatures. |
| Lost, delayed or out-of-order status and timeout | End-to-end lab; pending or unknown until authenticated, correlated response; ignore stale status; no resubmission. |
| Crash during launch/ledger write, backend downtime and network transition | Force-stop/restart and fault-injected integration; no second debit, attempt recovered, readiness reflects DB failure and resume reconciles original ID. |
| Conflicting, cancelled, reversed or uncertain outcome | State unit tests and fake adapters; forbid unproven success and invalid transitions; a valid reversal binds to original result. |

## Galaxy S23 dry run

1. On the host outside the restricted sandbox, enable Developer options and USB debugging, connect by USB, authorise the laptop and run `adb devices -l`. Record One UI/Android version, firmware and carrier/circle, and mask subscriber/device identifiers in shared notes.
2. Once the debug APK exists, install via `adb install -r <debug-apk>`. Verify the UI is a simulation and test with printed synthetic QR fixtures. Toggle Wi-Fi and mobile data separately. Turn both off with cellular registration intact, cold-start and scan again. Disable radio using airplane mode with Wi-Fi off for the no-service control.
3. With data off, test the app's manual dialer handoff on each available carrier and SIM configuration. Check that the dialer shows the literal `*99#`, select the intended bank-linked SIM and record whether the initial menu appears. Exit before entering a PIN, authorising anything or submitting a transfer. Use a fake dialer to test return/close behaviours and force-stop cases repeatedly.
4. For later SMS simulation, enrol the S23 and a second controlled endpoint, link the gateway to the laptop, seed fake balances and disable Wi-Fi and data on the S23. Verify one authenticated round trip through carrier SMS. Run duplicates, expired messages, missing responses and backend shutdown. Use normal permitted low-volume SMS or explicit compose/import. Record mode, segment counts and observed latency and redact numbers and payloads.
5. Record each result as pass, fail or untested with the exact setup, version and evidence. Use deterministic fault injection for delays/reordering; record ambient signal variation separately.
