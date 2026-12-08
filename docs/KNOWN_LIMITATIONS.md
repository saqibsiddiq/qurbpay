# Known limitations

- The app only scans and shows details. It has no amount entry, history or payment handoff.
- Only `upi://pay` codes are read. Bharat QR (EMV) codes, mandates and old codes using a bare `%` as a space are refused. No real merchant QR has been tested.
- Signatures are not checked. A replaced sticker with a valid UPI ID looks like any other code.
- If two QR codes are in view, the app uses whichever it decodes first. The review screen is the safeguard.
- `*99#` menu availability depends on operator, plan, provisioning, circle, device, SIM and bank. Merchant order references and structured results are unavailable to our manual handoff.
- OS connectivity signals do not guarantee transaction acceptance. Opening a dialer/UPI app and SMS delivery do not prove payment, debit or credit.
- Generic UPI intent acceptance for arbitrary merchant QRs remains unverified. Partner reconciliation usually requires its original order/reference.
- GSPay/PhonePe's results apply to supported devices and their integration. The applicable authorised Android service contract remains outstanding.
- Programmatic SMS requires a compatible install and permissions. Physical trials need a second controlled endpoint and SMS-capable plans.
