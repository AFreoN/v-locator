# V Locator

Android app for on-demand location sharing between trusted, paired phones over SMS.
No server, no account, no internet permission. See [the concept](sms_location_sharing_overview.md).

Package: `com.afreon.vlocator`. Screenshots (debug build on the emulator) are in
[docs/screenshots](docs/screenshots).

<p>
  <img src="docs/screenshots/01-welcome.png" width="200">
  <img src="docs/screenshots/09-locate-result.png" width="200">
  <img src="docs/screenshots/06-people.png" width="200">
  <img src="docs/screenshots/05-pair-confirm.png" width="200">
</p>

## Status

| Area | State |
|---|---|
| Encrypted SMS protocol (pairing, AES-GCM, replay protection) | ✅ done, unit-tested |
| Pairing by QR code, with a safety code shown on both phones | ✅ done |
| Automatic replies while locked / in Doze (location foreground service) | ✅ done |
| Per-device consent, pause all, rate limits, notifications, activity log | ✅ done |
| Request states, timeouts, late replies, stale/cached labelling | ✅ done |
| Setup status screen, including Xiaomi Autostart | ✅ done |
| Map view | ➖ not planned: coordinates plus "Open in maps app", so the app needs no internet |
| Tested on real phones | ✅ Samsung S24 Ultra ↔ Xiaomi 12 Pro |

## Build and install

Requires Android Studio (bundled JDK) and the Android SDK. `ANDROID_HOME` / `JAVA_HOME` set.

```powershell
.\gradlew.bat :protocol:test          # protocol unit tests
.\gradlew.bat :app:assembleRelease    # ~3.8 MB, signed with the release key (below)
adb install -r app\build\outputs\apk\release\app-arm64-v8a-release.apk
```

Install with **adb**: Play Protect blocks SMS apps installed from files or browsers in some countries.
Uninstalling deletes the pairing keys (they live in the Android Keystore), so both phones must pair again.

### Release signing

Release builds are signed with a key kept outside the repo. `keystore.properties` at the repo root
(gitignored) gives its path and passwords:

```
storeFile=C:/path/to/vlocator-release.jks
storePassword=...
keyAlias=vlocator
keyPassword=...
```

Without that file the release APK is built unsigned and can't be installed. **Back up the .jks and
its passwords**: an app signed with a different key can't update the installed one, and uninstalling
to switch keys deletes every pairing.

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

- **Pairing:** each phone shows a QR code (`VL1:` + P-256 public key, number, name) and scans the
  other's. ECDH + HKDF-SHA256 derive one key per direction plus a 6-digit safety code.
- **Messages:** `[version|type][40-bit counter][AES-256-GCM ciphertext + tag]`. The counter is the
  nonce, the request ID and the replay-protection sequence number (64-message sliding window).
  Sent as a **data SMS** to port 8901 by default (invisible in the messaging app), or text SMS
  (`VL:` + Base64) per device if the carrier drops data SMS.
- **Trust:** the key decides, not the sender's number. Unknown, tampered and replayed messages are
  logged and ignored. Replies only go to the paired number.
- **Keys at rest:** wrapped by an Android Keystore AES key. App data is excluded from backups.

## Layout

```
protocol/   pure Kotlin: Crypto, Pairing, Wire (message format), ReplayWindow + tests
app/        Android app
  core/     Messenger, Requester, Responder, LocationSource, workers, setup checks
  data/     Room database, KeyVault, settings
  sms/      SmsTransport, SMS receivers
  ui/       Compose screens
spike/      throwaway background-location test app (findings in spike/README.md)
```

## Emulator testing notes

- Pairing needs a camera. Debug builds show a "paste pairing code" field and log the code under
  the `VLocator` tag; release builds don't.
- Emulators don't deliver data SMS to each other, so switch the pairing to text SMS. Text SMS
  between two emulators also didn't arrive in testing; injecting them with
  `adb emu sms send <port> "<message>"` works.
