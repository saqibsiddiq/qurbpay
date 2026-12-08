# Known limitations

- The standalone parser is implemented with synthetic fixtures. Its build and tests await a JVM toolchain. It accepts a bounded subset of unsigned UPI pay URIs. Valid signed QRs and QRs using additional parameters may be rejected.
- `*99#` menu availability depends on operator, plan, provisioning, circle, device, SIM and bank. Merchant order references and structured results are unavailable to our manual handoff.
- OS connectivity signals do not guarantee transaction acceptance. Opening a dialer/UPI app and SMS delivery do not prove payment, debit or credit.
- Generic UPI intent acceptance for arbitrary merchant QRs remains unverified. Partner reconciliation usually requires its original order/reference.
- GSPay/PhonePe's results apply to supported devices and their integration. The applicable authorised Android service contract remains outstanding.
- Programmatic SMS requires a compatible install and permissions. Physical trials need a second controlled endpoint and SMS-capable plans.
- JDK/SDK installation or discovery and direct ADB access remain build/device prerequisites. The existing .git directory is empty and read-only in this session.
