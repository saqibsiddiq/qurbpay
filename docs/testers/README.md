# Trying QurbPay on other networks and banks

The aim is to learn where `*99*1*3#` leads straight to the question for a UPI ID. Nobody needs to pay.

1. Sign the app with `tools/release.sh` and try that file on your own phone first.
2. Make the guide: open [guide.html](guide.html) in a browser and print it to PDF.
3. Send the app file and the guide yourself, only to people you know.
4. Add each answer below. Leave out names, phone numbers, account digits and screenshots.

## Message to send

> I'm testing QurbPay, an app I'm making for paying by UPI without internet. Could you try it for 2 minutes? You don't pay anything. The guide shows what to do. Please install only the file I send you, and never tell me or anyone your PIN.

## Files made

Every QurbPay release must carry this certificate: SHA-256 `d4049d0277bd84424bf9330813cd3c48c6ec37ec1f787885cc9dd3d2e77d4026`.

| Version | Commit | SHA-256 of the file |
| --- | --- | --- |
| 0.9.0 | 64b0a22 | `b9fa8cab25d1b72c6293ccce84c9db2b22064f95f9f0cf2e71ceb815cca5d23d` |

## Results

| Date | Network | Bank | Phone and Android | What appeared | Paste | Without internet |
| --- | --- | --- | --- | --- | --- | --- |
| 2026-12-08 | Airtel | Not recorded | Galaxy S23, Android 17 | Question for a UPI ID | Worked | Worked |
