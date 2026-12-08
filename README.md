# QurbPay

QurbPay is an open-source Android project for preparing UPI payments when Wi-Fi and mobile data are unavailable. The current Android app scans a UPI QR code offline or takes a typed UPI ID, checks the amount, and opens the bank's `*99#` menu, where the user pays. The menu is called from inside the app, or from the phone app if the user prefers. It keeps a local history and never reports a payment as successful, because it cannot see the result. A simulated bank for encrypted SMS tests runs on a laptop with synthetic money. The debug build includes a separate simulation app that talks to it through a laptop relay. Real SMS transport and other channels are planned.

Bank-confirmed payments over cellular require an authorised integration. The project has no production integration or certification. No real transactions were executed.

- [Feasibility and source evidence](docs/FEASIBILITY.md)
- [Roadmap, costs and acceptance criteria](docs/ROADMAP.md)
- [Architecture](docs/ARCHITECTURE.md) and [transaction lifecycle](docs/TRANSACTION_LIFECYCLE.md)
- [Simulated bank and SMS protocol](docs/SIMULATOR.md)
- [Plan and drafts for contacting NPCI](docs/outreach/PLAN.md)
- [Security](docs/SECURITY.md) and [threat model](docs/THREAT_MODEL.md)
- [Samsung Galaxy S23 test plan and actual results](docs/TESTING.md)
- [What real payments would require](docs/REGULATORY_REQUIREMENTS.md) and [known limitations](docs/KNOWN_LIMITATIONS.md)

## Build and test

Needs JDK 21 (17 or later should work) and an Android SDK with `platforms;android-37.1` and `build-tools;36.0.0`. Put `sdk.dir=/path/to/Sdk` in `local.properties`, then run from the repository root:

```sh
./gradlew :payment-core:test :simulation-protocol:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Open [docs/fixtures/test-qr-codes.html](docs/fixtures/test-qr-codes.html) in a browser and scan the codes with the app. They use made-up addresses.

The Gradle wrapper and every downloaded library are pinned by SHA-256. After changing a dependency, add `--write-verification-metadata sha256` to the build command and review the diff of `gradle/verification-metadata.xml`.

## Make a file for other people

`tools/release.sh key` creates a signing key once, outside the project. `tools/release.sh` then tests, builds and signs the current commit into `out/`. See the [tester guide](docs/testers/README.md) and the [privacy page](docs/PRIVACY.md).

## Licence

[Apache License 2.0](LICENSE). Libraries used by the project keep their own licences. QurbPay is not affiliated with or endorsed by NPCI, RBI or any bank.
