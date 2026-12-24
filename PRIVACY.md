# Chalaiden privacy policy

Last updated: 24 December 2026

Chalaiden helps you pay, send money, cash out, recharge and check your balance with bKash or Nagad by answering their phone menus (`*247#` and `*167#`) for you. It isn't made by bKash or Nagad and isn't connected to either.

## What Chalaiden reads, and why

- **The bKash `*247#` and Nagad `*167#` menus.** With Chalaiden's Accessibility service switched on, Chalaiden reads the bKash or Nagad menu that your phone app shows while a payment, transfer, cash out, recharge or balance check is running, and types your answers into it: the number, the amount, the reference, and your PIN once you've checked the summary. The service only listens to your phone app. It doesn't read other apps.
- **The camera.** When you scan a merchant's QR code or number, the picture is read on your phone to find the number. It isn't saved or sent anywhere.
- **Your SIMs.** Chalaiden reads which SIM cards are in your phone so you can choose the one your bKash or Nagad account is on, and dials `*247#` or `*167#` on it. For Mobile recharge, it asks each SIM's operator for that SIM's own number with the operator's free code (such as `*2#`), so you can recharge it with one tap. The number is kept on your phone only. You can change or forget it by long-pressing the SIM in Mobile recharge.
- **Your transactions.** When bKash or Nagad confirms a payment, transfer, cash out or recharge made through Chalaiden, Chalaiden keeps a record of it on your phone for History: the kind, the number, the amount, the reference, the TrxID, the time and the reply. It's never sent anywhere. Balance checks and failed attempts aren't kept. "Clear history" deletes the records.
- **Your PIN.** You type your PIN on Chalaiden's PIN pad and it goes straight into the bKash or Nagad menu. It isn't saved, unless you turn on One Tap: then it's encrypted with a key kept in your phone's secure hardware, unlocked only by your fingerprint, and never leaves your phone. Turning One Tap off deletes it.

Payments, numbers, amounts, references, balances and PINs stay on your phone. Chalaiden has no account, no server of its own and no analytics or ads.

## What Chalaiden asks the internet for

- **Cash out charge.** Every few hours Chalaiden downloads a small file from GitHub with bKash's and Nagad's current cash out rates, so "Add cash out charge" stays right. Nothing about you is sent with the request beyond what any download sends (your IP address, seen by GitHub).
- **Updates** (GitHub version only). The version from GitHub checks GitHub for a newer release. The Google Play version doesn't: Google Play updates it.
- **Text recognition.** Reading numbers from the camera uses Google's ML Kit, which runs on your phone. ML Kit may send Google basic diagnostics (device model, Android version, app version and how the feature performed) to keep it working. See [Google's ML Kit data disclosure](https://developers.google.com/ml-kit/android-data-disclosure).

## Your choices

You can switch Chalaiden's Accessibility service off any time in Settings › Accessibility, turn One Tap off in the app, clear History in the app, and uninstall Chalaiden to remove everything it stored.

## Children

Chalaiden isn't meant for children under 13.

## Changes and contact

If this policy changes, the new version will be posted here with a new date. Questions: [open an issue on GitHub](https://github.com/inj-src/chalaiden/issues).
