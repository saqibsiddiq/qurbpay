# Known limitations

- The only payment route is opening the phone app at `*99#`. The user must type the UPI ID and amount into the bank menu by hand.
- The app cannot learn the result of a `*99#` payment. It stays unknown unless the user adds a note.
- Many shop QRs may carry a `tr` reference. These cannot use `*99#` and have no other route yet.
- The duplicate warning compares payee and amount only. It does not notice a repeat with a different amount.
- History cannot be deleted inside the app. Clearing the app's storage in Android settings removes it.
- Internet detection is not implemented. SIM and airplane mode checks only catch obvious problems and do not show whether `*99#` will work.
- Only `upi://pay` codes are read. Bharat QR (EMV) codes, mandates and old codes using a bare `%` as a space are refused. No real merchant QR has been tested.
- Signatures are not checked. A replaced sticker with a valid UPI ID looks like any other code.
- If two QR codes are in view, the app uses whichever it decodes first. The review screen is the safeguard.
- `*99#` menu availability depends on operator, plan, provisioning, circle, device, SIM and bank. Merchant order references and structured results are unavailable to our manual handoff.
- OS connectivity signals do not guarantee transaction acceptance. Opening a dialer/UPI app and SMS delivery do not prove payment, debit or credit.
- Generic UPI intent acceptance for arbitrary merchant QRs remains unverified. Partner reconciliation usually requires its original order/reference.
- GSPay/PhonePe's results apply to supported devices and their integration. The applicable authorised Android service contract remains outstanding.
- Programmatic SMS requires a compatible install and permissions. Physical trials need a second controlled endpoint and SMS-capable plans.
- The simulation has run between the S23 and the laptop over ADB only. Real SMS size, delay and filtering are untested.
- The phone asks the simulated bank for status only when the user taps the button, and receives replies only while the simulation screen is open.
- The simulated bank decides immediately and never reports a pending payment.
