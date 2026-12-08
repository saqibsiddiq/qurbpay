# Known limitations

- The standalone parser is implemented with synthetic fixtures. It compiles and passes them on the JVM. It accepts a bounded subset of unsigned UPI pay URIs and rejects signed QRs, additional parameters such as `mode`, `purpose` and `orgid`, unencoded spaces and empty amounts. Existing merchant QRs that use these will be refused until the subset is widened against the NPCI linking specification.
- `*99#` menu availability depends on operator, plan, provisioning, circle, device, SIM and bank. Merchant order references and structured results are unavailable to our manual handoff.
- OS connectivity signals do not guarantee transaction acceptance. Opening a dialer/UPI app and SMS delivery do not prove payment, debit or credit.
- Generic UPI intent acceptance for arbitrary merchant QRs remains unverified. Partner reconciliation usually requires its original order/reference.
- GSPay/PhonePe's results apply to supported devices and their integration. The applicable authorised Android service contract remains outstanding.
- Programmatic SMS requires a compatible install and permissions. Physical trials need a second controlled endpoint and SMS-capable plans.
- The Android SDK is not installed, so no Android build exists. The S23 must be reconnected over ADB before device tests.
