# Verification plan and result record

## Actual results for Phase 0

| Check | Observation |
| --- | --- |
| Host | CachyOS x86_64; ~15 GiB usable RAM reported, 15 GiB swap and 311 GiB free in workspace filesystem |
| Android toolchain | ADB 37.0.0 present; Gradle 8.14.3 distribution cached. Java/Javac, Gradle and sdkmanager absent from PATH. No JDK or Android SDK confirmed in checked locations; Android environment variables unset. |
| Backend tools | Go 1.27.1-X:nodwarf5, Rust/Cargo 1.98.0 reported by local binaries |
| Device access (re-inspected 2026-12-08) | S23 reachable over wireless ADB (android-tools 37.0.0). Model SM-S911B, Android 17 / API 37, One UI 9, build `S911BXXSAGZK4`. DSDS dual-SIM: slot 1 Airtel (loaded), slot 2 empty. Installed UPI handlers observed: BHIM, Google Pay, Kotak 811. Only `getprop` and package listing were run; no calls, SMS or app launches. |
| Git (re-inspected 2026-12-08) | No `.git` directory present; earlier read-only stub no longer exists. |
| JDK (re-inspected 2026-12-08) | Still absent: no `java` on PATH, nothing under `/usr/lib/jvm`, no JDK package installed. Kotlin compiler not found under the home directory. Gradle 8.14.3 distribution cached. |
| App, bank and carrier tests | No app or backend exists to build or test. No carrier calls, SMS or real financial operations were executed. |

## Actual results for the parser slice

The synthetic JVM checks cover static and dynamic URIs, encoded separators, malformed UTF-8, control and bidi characters, duplicate fields, unsupported payment parameters and exact paise arithmetic including overflow. Running the compiler command failed because `kotlinc` was missing. A filesystem check found a cached Kotlin compiler JAR but no Java executable, and an attempt to reach a JDK download host failed at DNS resolution. The Kotlin sources were reviewed for those input boundaries, but compilation and all fixture assertions remain unverified.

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
