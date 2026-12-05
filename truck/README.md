# Pod in the truck

Pod's orb and messages on the truck's head unit.

```
Pod (PC) ──Tailscale──▶ Pod Link (phone) ──truck Wi-Fi──▶ Pod (head unit)
```

- **`headunit/`**: the **Pod** app for the head unit. It shows the orb full screen,
  pops Pod's messages up over anything (including Android Auto), and starts by itself
  when the unit turns on. It's built for very slow units (AC8227L): plain Android drawing,
  about 30 frames a second, and only old Android features.
- **`phone/`**: the **Pod Link** app for the phone. Pod sends to it through Tailscale.
  It connects privately to the head unit's own hotspot (the rest of the phone stays on mobile
  data) and passes each message on.
- **`pod_truck.py`**: the bit Pod uses on the PC: `send_to_truck(title, text)`.
- **`apk/`**: ready-to-install builds of both apps.

## Setup

**Head unit**
1. Install `apk/pod-headunit.apk` (from a USB stick, or download it in the head unit's browser).
2. Open **Pod** once. Tap the gear, then **Allow pop-ups over other apps**, and turn it on.
3. Settings → Wi-Fi hotspot: set **Keep Wi-Fi hotspot on** to always.
4. In the factory menu's **App Settings**, if there's an auto-start or "keep alive" list, add Pod.

**Phone**
1. In Wi-Fi settings, **forget** the head unit's hotspot (Pod Link connects to it by itself).
2. Install `apk/pod-link-phone.apk` and open **Pod Link**.
3. Type the hotspot name and password, then tap **Save**.
4. In the truck, tap **Connect to truck now** and approve the pop-up (only the first time).
5. Tap **Let Pod Link run in the background** and allow it.
6. Tap **Send a test message to the truck**.

**Pod (PC)**
1. Copy `pod_truck.py` next to Pod's code.
2. In Pod Link, tap **Copy both** and put the two lines (`POD_TRUCK_URL`, `POD_TRUCK_KEY`)
   into Pod's environment or `.env` file. The key is a password: keep it out of git.
3. Test: `python pod_truck.py "Hey" "Testing the truck"`
4. In Pod's code:
   ```python
   from pod_truck import send_to_truck
   if not send_to_truck("New email", "From Mom: call me when you can"):
       ...  # truck not reachable: call or text instead
   ```

## Building

Needs JDK 17+ and the Android SDK (platform 35, build-tools 35).

```
echo "sdk.dir=/path/to/android-sdk" > local.properties
gradle assembleRelease
```

The builds are signed with a debug key. If a later build is signed with a different key,
uninstall the old app before installing the new one.
