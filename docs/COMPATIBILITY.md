# Compatibility

## In one sentence

Free TV Remote works with **Android TV and Google TV devices** and **Samsung smart TVs from 2016 and newer**
(Tizen, since v0.5.0), with an **Android phone**. **LG webOS TVs** are supported as a **beta** since v0.6.0: built and
tested against a simulated LG TV; a first run on a real LG TV paired and connected.

## What has been verified

| Device | Phone | What was checked | By | Evidence |
| --- | --- | --- | --- | --- |
| **TCL Google TV** (exact model not recorded) | Android phone | Pairing with the on-screen code, connecting, navigating, volume, and the live status card (TV on, volume, current app) | The maintainer, hands-on | Informal: screenshots shared during development. **Not** the full checklist |
| **Samsung UE65RU7100** (65", 2019, Tizen) | OnePlus CPH2415, Android 15 | Search, pairing with Allow, connecting with the saved token, keys, power state, the sleep timer switching the TV off; earlier probe: app launch (Netflix) | The maintainer, hands-on (v0.5.0 and a debug probe) | Diagnostics logs shared during development. **Not** the full checklist |
| **A second Samsung TV** (bedroom, model not recorded) | Same phone | Pairing, the remote, the sleep timer switching the TV off | The maintainer, hands-on (v0.5.0) | Informal report. **Not** the full checklist |

What this means, and does not mean:

- It is **real hardware**, not the simulator the automated tests use, so the core protocol path is known to work on
  at least one real TV.
- It is **one device**. Vendors differ in small ways (the protocol is only informally documented), so other TVs
  may need fixes.
- The **full hardware checklist** ([TESTING.md](../TESTING.md)) has **not been completed**: text entry in other
  languages, app shortcuts, standby and wake, Wi-Fi loss, the widget and tile, forgotten pairing and the rest are
  not yet recorded. Until a results file exists in [hardware-results/](hardware-results), nothing beyond the
  table above is claimed.

## Expected to work, not yet tested

Any device that implements the **Android TV Remote protocol v2** (the one Google's own remote app uses) should
work:

- Android TV and Google TV televisions (Sony, Philips, Xiaomi, Hisense, TCL, and others)
- Chromecast with Google TV
- NVIDIA Shield TV and other Android TV set-top boxes

"Should" is not "does". The list above becomes a verified list one report at a time.

## What a TV needs

- It runs **Android TV or Google TV** with the *Android TV Remote Service* available (it is built in).
- The phone and the TV are on the **same Wi-Fi network** (no guest-network isolation between them).
- The TV is **on, or in a light standby** where Wi-Fi and the remote service stay up. A TV in deep standby cannot
  receive anything, and a Wi-Fi remote cannot wake it; see "Power on and off" in [TESTING.md](../TESTING.md).
- Ports **6466** (remote) and **6467** (pairing) are reachable on the TV, and mDNS (`_androidtvremote2._tcp`) is
  not blocked if you want automatic discovery. You can always type the IP address instead.

## Samsung

Samsung TVs run **Tizen**, not Android TV. Since v0.5.0 the app has a separate client for Samsung's own local
remote protocol (a WebSocket on the TV's port 8002, the same one Samsung's phone apps use): no cloud, no account.

| | Status |
| --- | --- |
| **Models** | Smart TVs from **2016 and newer** (Tizen). 2014–2015 (H and J series) use an encrypted PIN protocol and earlier ones a legacy protocol; neither is supported |
| **Verified on hardware** | Two Samsung TVs (a UE65RU7100 from 2019 and a second model): search, pairing with Allow, the remote, the sleep timer. The protocol details (ports, token, keys, power state, app launch, SSDP) were first probed on the UE65RU7100; see [specs/samsung/04-samsung-protocol.md](specs/samsung/04-samsung-protocol.md) |
| **Not yet checked on hardware** | Text input, every app key but Netflix, the Menu / Guide / Play-pause mapping, restarting the TV (certificate stability), the tile and widget on Samsung: checklist section S in [TESTING.md](../TESTING.md). They are covered by automated tests against a simulated Samsung TV |
| **Not available** | Volume level and the current app in the status card (the TV does not send them on this channel), switching the TV **on** (Wake-on-LAN is not built yet), the keyboard's backspace key |

What a Samsung TV needs: the phone and the TV on the **same Wi-Fi network** (a different network or a guest network
cannot work, the TV refuses connections from other subnets), and the TV must allow the phone once (*Allow*). If the
TV asks every time, set *Access Notification* to *First time only* in its Device Connection Manager.

## LG

LG TVs run **webOS**, with their own protocol. Since v0.6.0 the app has a **beta** client for LG's local remote
protocol (SSAP: JSON over a WebSocket on the TV's port 3001, or 3000 on older TVs): no cloud, no LG account.

| | Status |
| --- | --- |
| **Models** | webOS TVs, **2014 and newer**. NetCast TVs (2013 and older) use a different protocol and are not supported |
| **Verified on hardware** | First run on the maintainer's LG TV (v0.6.0, model not recorded yet): search, pairing with *Accept*, connecting on port 3001, the TV reporting its model and network addresses, and the remote in informal use. The client was built from the published protocol ([specs/lg/04-lg-protocol.md](specs/lg/04-lg-protocol.md)) and is tested end-to-end against a simulated LG TV |
| **Not yet checked on hardware** | Key by key: the Menu / Settings / Input keys, status, text, app keys, switching the TV on with Wake-on-LAN, the sleep timer, reconnecting without a new question. The first-run list is in [specs/lg/05-plan.md](specs/lg/05-plan.md); checklist section L will be added to [TESTING.md](../TESTING.md) once it has been run |
| **Uncertain** | Recent LG firmware (2026) may refuse apps that are not signed by LG; this app does not ship LG's signature, so such TVs may refuse to pair. Some key names (Menu, Settings, Input) and two app ids are best guesses |

What an LG TV needs: the phone and the TV on the **same Wi-Fi network**; the TV must accept the phone once
(*Accept*). To switch the TV **on** from the app, turn on *Turn on via Wi-Fi* (or *Mobile TV On*) in the TV's
settings; the app learns the TV's network address on the first connection. Taking LG out of beta is **not promised**
until it has been checked on real LG TVs.

The research behind it: [research/lg-webos.md](research/lg-webos.md).

## Hisense (VIDAA)

Hisense Google TV models work through the Android TV support. Hisense VIDAA TVs (most Hisense TVs sold in Israel and
Europe) are **not supported**: newer ones only accept a client certificate held by Hisense's own app, which this app
cannot ship. See [research/hisense-vidaa.md](research/hisense-vidaa.md).

## Report your device

Open a [compatibility report](../../../issues/new?template=device_compatibility.yml) and include:

- the exact TV model and its **Android TV Remote Service version** (it matters),
- the phone model and Android version,
- the app version (Settings > About) and, if something failed, the log from **Settings > Diagnostics**.

Better still, follow [TESTING.md](../TESTING.md) and add a results file made from the
[template](hardware-results/TEMPLATE.md). A device is listed as verified only with evidence.
