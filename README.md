# V Locator

Ask a trusted, paired phone where it is, and get its location back over **end-to-end encrypted SMS**.
No server, no account, no mobile data: it works anywhere there's basic phone signal.

<p>
  <img src="docs/screenshots/01-welcome.png" width="200">
  <img src="docs/screenshots/09-locate-result.png" width="200">
  <img src="docs/screenshots/06-people.png" width="200">
  <img src="docs/screenshots/05-pair-confirm.png" width="200">
</p>

More screenshots are in [docs/screenshots](docs/screenshots). The original product brief is in
[docs/concept.md](docs/concept.md).

## Features

- **On-demand only.** A location is sent only in reply to a request. There's no tracking and no
  location history.
- **Pairing in person.** Both phones scan each other's QR code and show the same 6-digit safety code.
- **Encrypted and authenticated.** Uses AES-256-GCM with keys from P-256 ECDH. Messages that are
  unknown, tampered with or replayed are logged and ignored.
- **Answers while locked.** Requests are answered automatically, even when the phone is in Doze,
  but only from devices the owner has allowed.
- **Never hidden from the owner.** Every location shared shows a notification and an activity-log
  entry. Sharing can be paused per device, or for everyone at once.
- **Rate-limited.** Each device can make at most 12 requests per hour, so a lookup can't turn into
  tracking or run up SMS charges.
- **Dual SIM.** Choose which SIM sends to each person. By default the phone's default SMS SIM is
  used, and replies leave from the SIM the request arrived on. Listing the SIMs needs the phone
  permission, which the app asks for only when you open the SIM picker.
- **No `INTERNET` permission.** The result shows as coordinates with accuracy and age, plus an
  "Open in maps app" button.

## Install

V Locator is Android-only (Android 10+). It isn't on Google Play: Play's SMS permission policy only
allows default SMS apps and a few other exceptions.

1. Install the app in one of two ways:
   - **With [Obtainium](https://github.com/ImranR98/Obtainium)**, which installs from this repo's
     [Releases](https://github.com/AFreoN/v-locator/releases) and keeps the app updated. Tap the
     badge on the phone, or add `https://github.com/AFreoN/v-locator` in Obtainium by hand.

     [<img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="54">](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/AFreoN/v-locator)

   - **Over USB with `adb`**, using the APK from
     [Releases](https://github.com/AFreoN/v-locator/releases) or one you built yourself (see below):

     ```powershell
     adb install -r v-locator-1.1.0-arm64-v8a.apk
     ```

   Opening the APK file on the phone may be blocked, and installing through Obtainium may be too.
   In some countries, Play Protect's enhanced fraud protection blocks SMS-receiving apps installed
   from a browser, file manager or chat app. Installs over adb aren't affected.
2. Open the app and follow the setup checklist: SMS, location (*Allow all the time*),
   notifications, and battery set to *Unrestricted*. On Xiaomi and similar phones, also turn on
   *Autostart*.
3. Pair with the other phone. Open **People → Pair device** on both phones, scan each other's QR
   code, and check that both phones show the same safety code.

Uninstalling deletes the pairing keys, which live in the Android Keystore. Both phones then need
to pair again.

## How it works

```
Phone A                                                     Phone B
Locate ──▶ Request{sentAt}  ──── 1 SMS (23 bytes) ────▶  SmsReceiver → IncomingWorker
                                                           authenticate + replay check
                                                           consent? rate limit? → foreground service
                                                           fused fix → GPS → last known
          Response{reqCounter, status, fix} ◀── 1 SMS (43 bytes) ──┘
match by counter, show fix time + age + accuracy
```

- **Pairing:** each phone shows a QR code containing `VL1:`, its P-256 public key, its phone
  number and its name, and scans the other phone's code. ECDH and HKDF-SHA256 then derive one key
  for each direction, plus a 6-digit safety code.
- **Messages:** each message is `[version|type][40-bit counter][AES-256-GCM ciphertext + tag]`. The
  counter serves as the nonce, the request ID and the sequence number for replay protection (a
  64-message sliding window).
- **Transport:** messages go as a **data SMS** to port 8901 by default, which keeps them out of the
  messaging app. If a carrier drops data SMS, a device can be switched to text SMS (`VL:` + Base64).
- **Trust:** the pairing key decides whether a message is trusted, not the sender's number. Replies
  only go to the paired number.
- **Keys at rest:** wrapped by an Android Keystore AES key. App data is excluded from backups.

### What it doesn't protect

- **Metadata.** Your carrier can see that SMS went between the two numbers, and when. It can't read
  them.
- **Forward secrecy.** Keys are fixed at pairing. If one gets extracted from a phone, SMS captured
  earlier could be decrypted. Pair again to rotate keys.
- **An unlocked phone in someone else's hands.** Anyone holding your unlocked phone can pair it
  with their own phone. The notifications and the activity log are there to make that visible.
- **Unaudited.** The crypto uses standard primitives from the platform's JCA, but nobody has
  reviewed the design independently. Reviews are welcome: see [SECURITY.md](SECURITY.md).

## Build

You need Android Studio's bundled JDK (17+) and the Android SDK, with `JAVA_HOME` and
`ANDROID_HOME` set.

```powershell
.\gradlew.bat :protocol:test          # protocol unit tests (pure JVM)
.\gradlew.bat :app:assembleDebug      # debug build
.\gradlew.bat :app:assembleRelease    # release build, signed if keystore.properties exists
```

APKs are split by ABI: `arm64-v8a` for phones and `x86_64` for the emulator.

### Signing your own release builds

Create `keystore.properties` at the repo root. It's gitignored, so never commit it:

```
storeFile=C:/path/to/your-release.jks
storePassword=...
keyAlias=...
keyPassword=...
```

Without that file the release APK is left unsigned. Keep the keystore backed up: an APK signed with
a different key can't update an installed one.

### Dependencies

The app uses Google Play services for the fused location provider and the QR code scanner. It
needs a phone with Play services, and for now that rules out the main F-Droid repository.

## Layout

```
protocol/   pure Kotlin: Crypto, Pairing, Wire (message format), ReplayWindow + tests
app/        Android app
  core/     Messenger, Requester, Responder, LocationSource, workers, setup checks
  data/     Room database, KeyVault, settings
  sms/      SmsTransport, SMS receivers
  ui/       Compose screens
docs/       product brief and screenshots
```

## Testing on emulators

- Pairing needs a camera. Debug builds show a "paste pairing code" field and log the code under
  the `VLocator` tag. Release builds don't.
- Emulators don't deliver data SMS to each other, so switch the pairing to text SMS. Text SMS
  between two emulators didn't arrive in testing either, but injecting them with
  `adb emu sms send <port> "<message>"` works.
- Set a location with `adb emu geo fix <lon> <lat>`.

## Contributing

Issues and pull requests are welcome. This is a small personal project, maintained as time allows.
For anything security-related, please follow [SECURITY.md](SECURITY.md) rather than opening a
public issue.

## License

[GPL-3.0](LICENSE). Copyright © 2026 Sahid Afridi.
