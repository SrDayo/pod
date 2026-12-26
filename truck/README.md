# Pod in the truck

Pod's orb and messages on the truck's head unit.

```
Pod (PC) ──Tailscale──▶ Pod phone app ──truck Wi-Fi──▶ Pod (head unit)
```

- **`headunit/`**: the **Pod** app for the head unit. It shows Pod's full orb (rings, sound
  lines, sparks and outer arcs, ported from Pod's own app) on Pod's starry background, a big clock and
  your GPS speed (tap to switch mph / km/h), Pod's latest message, and big buttons for
  Android Auto, Maps, Music and Radio (hold one to pick its app), plus "All apps".
  Pod reads messages out loud and pops them up over anything (including Android Auto).
  Swipe up for earlier messages. The buttons fade out after 8 seconds; tap anywhere to
  bring them back (turn this off in settings).
  Music: when the phone connects over Bluetooth, Pod opens the unit's Bluetooth music page,
  presses play and comes back. It shows the song and artist with play controls (allow
  "notification access" for Pod), and the orb bumps to the beat and cycles colors like Pod's app.
  Trip info under the clock (time, miles, average speed, heading), night mode (dims after
  sunset), and Pod says hi out loud when the truck starts. It starts by itself when the unit turns on, and can be
  set as the home screen. It's built for very slow units (AC8227L): plain Android drawing,
  about 30 frames a second, and only old Android features.
- **`for-pod-app/TruckLink.java`**: the truck connection, to be added to the existing Pod
  phone app. It connects privately to the head unit's own hotspot (the rest of the phone
  stays on mobile data) and sends each message to the head unit.
- **`apk/pod-headunit.apk`**: a ready-to-install build of the head unit app.

## Head unit setup

1. Install `apk/pod-headunit.apk` (from a USB stick, or download it in the head unit's browser).
2. Open **Pod** once. Tap the gear, then **Allow pop-ups over other apps**, and turn it on.
3. Settings → Wi-Fi hotspot: set **Keep Wi-Fi hotspot on** to always.
4. In the factory menu's **App Settings**, if there's an auto-start or "keep alive" list, add Pod.

## Head unit message format

The head unit app listens on port **8787**:

```
POST /notify
X-Pod-Token: <key, at least 8 characters>
Content-Type: application/json

{"title": "New email", "text": "From Mom: call me when you can", "mood": "happy"}
```

`mood` is optional (chill, happy, hyped, proud, curious, playful, sarcastic, annoyed,
serious, gentle, calm, sleepy) and colors the orb and background like Pod's app.

Pod's live status (same key), so the truck orb listens, thinks and talks along with the phone:

```
POST /state
{"state": "listen", "mood": "curious"}     // state: idle, listen, think or speak
```

The truck goes back to idle after 30 seconds without an update, so resend it every ~20 s
while Pod is busy.

The first key it receives is remembered, and after that it only accepts that key.
**Forget paired phone** in its settings resets it. `GET /ping` answers `{"ok":true}`.

## Adding the truck to the Pod phone app

The phone app needs these permissions: `ACCESS_NETWORK_STATE`, `CHANGE_NETWORK_STATE`,
`ACCESS_WIFI_STATE`, `CHANGE_WIFI_STATE`. Then:

```java
TruckLink truck = new TruckLink(context, "AndroidAP_4278", hotspotPassword);
String err = truck.send("New email", "From Mom: call me", key);   // null means it got there
truck.sendState("think", "curious", key);                          // whenever Pod's state changes
```

Call `send` off the main thread (it can wait about 30 s for the truck's Wi-Fi). Android asks
you to approve the truck the first time; after that it connects by itself.

## Testing

`gradle :headunit:testReleaseUnitTest` opens the screen on a simulated 768x1024 head unit
and saves screenshots to `headunit/build/screens/`. It needs Maven Central's download
mirror (gcp.mirrors.maven.org) to be reachable.

## Building

Needs JDK 17+ and the Android SDK (platform 35, build-tools 35).

```
echo "sdk.dir=/path/to/android-sdk" > local.properties
gradle assembleRelease
```

The builds are signed with a debug key. If a later build is signed with a different key,
uninstall the old app before installing the new one.
