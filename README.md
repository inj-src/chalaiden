# Chalaiden

Pay with bKash or Nagad when you have no internet.

https://github.com/user-attachments/assets/1e6c5d4d-3d96-407e-bbc5-9df13e27b597

## What it does

Chalaiden puts a clean screen in front of the menus you dial for bKash (`*247#`) and Nagad (`*167#`). You can pay a shop (scan the number on the shop's card or type it), send money, cash out, recharge a phone, or check your balance, all with no mobile data.

It is not made by or connected to bKash or Nagad.

## How to install

1. Download the APK from the [latest GitHub release](https://github.com/inj-src/chalaiden/releases/latest).
2. Open it, allow installing from your browser if Android asks, and install.
3. Open Chalaiden and follow **Setup**.

No internet? A friend can send the app with **⋮ → Share Chalaiden** over Quick Share. Updates are checked in the app from GitHub Releases.

## First-time setup

Setup asks for phone access, your bKash or Nagad SIM, and how Chalaiden should answer the menu:

- **Automatic** *(best for most people)*: turns on one Accessibility setting; no root needed.
- **Shizuku or Root** *(under Advanced options)*: other automatic options if you already use them.

## How a payment goes

Scan or type the number, enter the amount, type your PIN, and **hold** to pay. Chalaiden checks the summary bKash or Nagad sends before entering your PIN, then shows the reply.

If you want to skip typing your PIN, turn on **One Tap** (**⋮ → One Tap**) to save it locked to your fingerprint.

## Safety and privacy

- **No account.** Payments you make are listed in **History** on your phone only, never sent anywhere; clear them any time.
- **Your PIN never leaves your phone except to bKash or Nagad.** Normally you type it each time; with One Tap, it stays locked to your fingerprint.
- **Works offline.** Card scanning stays on your phone. Internet is only used to check for updates.

## FAQ

**Do I need internet?** No. `*247#` and `*167#` run over your mobile signal with no mobile data.

**Is it from bKash or Nagad?** No. Chalaiden is an independent, open-source app.

**What if bKash blocks Automatic?** Open **⋮ → Setup → Advanced options**, switch to **Shizuku** or **Root**, and turn Chalaiden off in Accessibility settings.

## For developers

Build with `./gradlew assembleGithubDebug` (or `bundlePlayRelease` for the Google Play build) (JDK 17, Android SDK 36); the code is in [`app/src/main/java/com/chalaiden/app/`](app/src/main/java/com/chalaiden/app/).
