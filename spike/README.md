# FV Locator: background location spike

A throwaway test app. It answers one question before the real app is built:

> When a locked, idle phone receives an SMS request, does it reliably get a **fresh** location fix
> and reply, and how long does that take?

> ⚠️ Messages are plain text, **not encrypted or authenticated**. Only use this between your own test
> phones. Only numbers in the allow list get a reply, but caller ID can be spoofed.

## How it works

```
Phone A (requester)                         Phone B (responder)
"Send (text SMS)" ──── FVLQ <id> <F|G> ───▶ SmsReceiver: checks the allow list
                                            → expedited WorkManager job
                                            → fresh fix (45 s timeout), else last known
◀── FVLR <id> <status> <lat> <lon> ... ──── SMS reply over the same transport
Log + notification with round-trip time
```

Reply fields: `FVLR id status lat lon accuracy_m fix_epoch_s source took_ms z s l b g k q fgs`

| Field | Meaning |
|---|---|
| status | `OK` fix ≤ 30 s old · `STALE` provider returned an older fix · `CACHED` no fix in time, last known used · `NOFIX` · `NOPERM` · `LOCOFF` |
| source | `fused`, `gps`, `last` (cached) or `none` |
| took_ms | time spent getting the fix |
| z s l | Doze active · screen on · lock screen showing (1/0), when the job started |
| b g | battery optimisation off · "Allow all the time" location granted |
| k | app standby bucket (10 active … 40 rare, 45 restricted) |
| q | ms between the SMS arriving and the job starting |
| fgs | `fgs1` the job became a location foreground service (needed for a fresh fix) · `fgs0` Android refused |

## Build and install

```powershell
.\gradlew.bat :app:assembleDebug
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

With two phones on USB, pick one with `adb -s <serial> install ...` (`adb devices` lists serials).

## Setup on both phones

1. Open **FV Locator Spike** and tap buttons **1**, **2** and **3** until every Setup row shows ✅.
   - If SMS permissions are greyed out (APK installed from a file manager): **App info → ⋮ →
     Allow restricted settings**, then try again.
   - On Xiaomi, Oppo, Vivo, Samsung and similar phones, also allow **Autostart** / set battery to
     **Unrestricted** in the app's system settings.
2. Under *This phone answers requests*, enter the **other** phone's number.
3. Under *Request another phone's location*, enter the other phone's number as the target.

## Test plan

Run each case from Phone A against Phone B, then swap roles. Write down `status`, `took_ms`, `q`
and the round-trip time shown in Phone A's log.

| # | Phone B state | Why |
|---|---|---|
| 1 | App open, screen on | Baseline |
| 2 | Screen off and locked for 2 minutes | Normal "in a pocket" case |
| 3 | Locked and unplugged for 1 hour or more (deep Doze) | The case most likely to fail |
| 4 | App swiped away from Recents | Some phone makers kill apps here |
| 5 | Rebooted, app not opened since | Receiver must still work after boot |
| 6 | Same as 2 and 3 but **Send (data SMS)** | Does your carrier deliver data SMS? |
| 7 | Same as 2 and 3 with **Raw GPS**, indoors and outdoors | Fused vs GPS freshness and speed |
| 8 | Battery optimisation turned back **on** | How much the exemption matters |
| 9 | Phone A's number removed from B's allow list | Must log `REJECTED` and send nothing |

To force deep Doze without waiting (Phone B on USB, screen off):

```powershell
adb shell dumpsys deviceidle force-idle
adb shell dumpsys deviceidle unforce
```

## Testing on the emulator

The emulator can fake an incoming SMS and a GPS position. It can't test carriers or real GPS.

```powershell
adb emu geo fix 77.5946 12.9716
adb emu sms send 5551234 "FVLQ abc123 F"
```

Add `5551234` to the allow list first. The reply goes to that fake number, so check the log in the app.

### Emulator results (Android 37 image, 2026-12-07)

All requests were text SMS from an allowed number. The job started 23–234 ms after the SMS
in every case, including forced Doze.

| Phone state | Background job only | Job promoted to location foreground service |
|---|---|---|
| App in foreground | ✅ fresh, 3.8–4.4 s | — |
| Screen off, not in Doze, no battery exemption | ❌ `STALE` (30 s, nothing new) | not tested |
| Screen off + Doze, battery exemption on | ❌ `STALE` | ✅ fresh, 3.7 s |
| Screen off + Doze, battery exemption off | ❌ `STALE` | ✅ fresh, 3.9 s |

Takeaways for the real app:
- "Allow all the time" location access alone only gets the throttled, cached location in the background.
  Even with `maxUpdateAge = 0`, the fused provider returned a minutes-old fix in milliseconds. **Always
  check a fix's own timestamp.**
- Promoting the job to a location foreground service (`setForeground`) gave a fresh fix every time.
  On the emulator this worked even without the battery exemption, probably because an incoming SMS
  briefly allows it. **Confirm `fgs1` on real phones**: some manufacturers are stricter.
- Duplicate deliveries are ignored, unknown numbers are rejected, and ordinary SMS are never logged.

### Real phone results (Galaxy S24 Ultra + Xiaomi 12 Pro, 2026-12-07)

- Fused mode, screen off and locked, app closed: fresh fix in about 1.5 s, `fgs1`, about 16 s
  round trip by text SMS. Data SMS was noticeably faster on both carriers.
- Raw GPS mode indoors: no satellite fix in 30 s, so it correctly fell back to `CACHED`. Keep fused
  as the default.
- **Xiaomi (HyperOS/MIUI) didn't respond with the app closed until _Autostart_ was turned on.**
  Without it, swiping the app away fully stops it and SMS broadcasts are never delivered.
  "Battery: No restrictions" is not enough. The Samsung needed nothing extra.
- Result for the real app: setup must check each phone maker's restrictions and link
  to the right settings page (e.g. Xiaomi Autostart).

Notes from the emulator smoke test:
- The emulator only reports a position when `geo fix` is sent, so expect `STALE` unless you send a
  `geo fix` while the request is running.
- A force-stopped app (Settings → Force stop, or `adb shell am force-stop`) receives no SMS until it is
  opened again. That is Android behaviour, not a bug.
- `adb emu sms send` can only fake text SMS; data SMS needs real phones.
