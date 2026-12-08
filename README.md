# QurbPay

Pay by UPI without internet, through your bank's own `*99#` menu.

![Five QurbPay screens: home, scanning, the amount, the details to type and the history](docs/images/screens.png)

1. Scan a shop's QR code or type a UPI ID. This works offline.
2. QurbPay checks the code and the amount, copies the UPI ID and opens the bank menu.
3. You finish in the bank's own dialog. QurbPay cannot see it, so it never knows your PIN and never claims that a payment succeeded.

The app has no internet access, accounts or tracking. It needs mobile coverage, and it cannot pay codes that carry an order reference.

## Help in one minute

In India, call `*99*1*3#` from your phone app, read what appears and cancel. Then [tell us what you saw](../../issues/new?template=network-report.yml). There is nothing to install or pay. Never post your PIN, phone number or account details.

## Status

This is an experiment by an independent developer, with no approval from or connection to NPCI, RBI or any bank. No payment has been made with it during development. The bank menu has been opened from the app on one phone, with an Airtel SIM. The [known limitations](docs/KNOWN_LIMITATIONS.md) say what is missing.

The project also researches payments by encrypted message, using fake money and a simulated bank on a laptop. The message goes by SMS, or by Bluetooth to the shop's device, so that the phone needs no network at all. Real payments of this kind would need an authorised partner. See [how the demo works](docs/SIMULATOR.md).

## Documents

- [Feasibility and source evidence](docs/FEASIBILITY.md)
- [Roadmap, costs and acceptance criteria](docs/ROADMAP.md)
- [Architecture](docs/ARCHITECTURE.md) and [transaction lifecycle](docs/TRANSACTION_LIFECYCLE.md)
- [Simulated bank and SMS protocol](docs/SIMULATOR.md)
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
