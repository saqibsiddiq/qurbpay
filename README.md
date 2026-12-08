# QurbPay

QurbPay is an open-source Android project for preparing UPI payments when Wi-Fi and mobile data are unavailable. The first implementation slice is a standalone Kotlin parser for offline review of supported UPI payment URIs. The Android scanner, handoff UI and simulator are planned.

Bank-confirmed payments over cellular require an authorised integration. The Android app and backend are pending. The project has no production integration or certification. No real transactions were executed.

- [Feasibility and source evidence](docs/FEASIBILITY.md)
- [Roadmap, costs and acceptance criteria](docs/ROADMAP.md)
- [Architecture](docs/ARCHITECTURE.md) and [transaction lifecycle](docs/TRANSACTION_LIFECYCLE.md)
- [Security](docs/SECURITY.md) and [threat model](docs/THREAT_MODEL.md)
- [Samsung Galaxy S23 test plan and actual results](docs/TESTING.md)
- [Regulatory requirements](docs/REGULATORY_REQUIREMENTS.md) and [known limitations](docs/KNOWN_LIMITATIONS.md)

## Run the parser checks

With JDK 17 and Kotlin 2.x on the host, run from the repository root.

```sh
kotlinc payment-core/src/main/kotlin/qurbpay/payment/UpiDraftParser.kt \
  payment-core/src/test/kotlin/qurbpay/payment/ParserChecks.kt \
  -include-runtime -d /tmp/qurbpay-parser-checks.jar
java -jar /tmp/qurbpay-parser-checks.jar
```
