<div align="center">

# Free TV Remote

**Turn your Android phone into a fast, beautiful remote for Android TV, Google TV and Samsung smart TVs, with LG
(webOS) in beta.**
Free. Open source. No ads, no account, no cloud, no tracking.

[![Latest release](https://img.shields.io/github/v/release/tomerar/free-tv-remote?label=release&color=4fd8c4)](https://github.com/tomerar/free-tv-remote/releases/latest)
[![CI](https://github.com/tomerar/free-tv-remote/actions/workflows/ci.yml/badge.svg)](https://github.com/tomerar/free-tv-remote/actions/workflows/ci.yml)
[![License: GPL v3](https://img.shields.io/badge/license-GPL--3.0-blue.svg)](LICENSE)
![Platform](https://img.shields.io/badge/Android-8.0%2B-3DDC84.svg)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF.svg)
[![PRs welcome](https://img.shields.io/badge/PRs-welcome-brightgreen.svg)](CONTRIBUTING.md)

[**⬇ Download**](#-download) ·
[Features](#-why-you-will-like-it) ·
[Compatibility](#-compatibility-at-a-glance) ·
[How it works](docs/ARCHITECTURE.md) ·
[All docs](docs/README.md)

</div>

---

> [!IMPORTANT]
> ### ✅ Works today: an Android phone + **Android TV / Google TV** or **Samsung** (2016 and newer)
> Verified by the maintainer on real TVs:
> - **TCL Google TV**: pairing, connecting, navigating, volume and the live status card.
> - **Samsung UE65RU7100** (2019) and a second Samsung TV: search, pairing with *Allow*, the remote, and the sleep
>   timer switching the TV off.
>
> These were hands-on checks, **not** the full hardware checklist, which has not been completed yet (see
> [TESTING.md](TESTING.md)). Bugs found on other models can be fixed: please report them.
>
> **🧪 New in v0.6.0, beta: LG (webOS) TVs.** Built to the published protocol and tested end-to-end against a
> simulated LG TV; a first run on the maintainer's LG TV paired, connected and worked, but the full checklist has
> not been run on LG yet. Please try it and
> [report what happens](../../issues/new?template=device_compatibility.yml).
>
> **Not supported:** Samsung TVs from before 2016, LG NetCast TVs (before 2014), Hisense VIDAA and other platforms.

## ⬇ Download

<div align="center">

### **[Download the latest APK (v0.6.1)](https://github.com/tomerar/free-tv-remote/releases/download/v0.6.1/FreeTVRemote-v0.6.1.apk)**

[All releases](https://github.com/tomerar/free-tv-remote/releases/latest) ·
[Install guide](docs/INSTALL.md) ·
[Changelog](https://github.com/tomerar/free-tv-remote/releases)

</div>

Open the file on your Android phone (8.0 or newer), allow *install unknown apps* if Android asks, tap **Install**.

> [!WARNING]
> Early releases are signed with a **one-off key**, so Android cannot update them in place: **uninstall the old
> version before installing a new one** (your saved TVs are removed with it). This ends when a permanent project
> key is set up. Details: [docs/INSTALL.md](docs/INSTALL.md#updating-and-the-v010-limitation).

## ✨ Why you will like it

| | |
| :--- | :--- |
| 🎯 **A real remote** | Laid out like a physical TV remote: mute and power, input and menu, a circular D-pad, back / keyboard / home, VOL and CH rockers, play/pause and info, and app keys at the bottom. Haptics and hold-to-repeat |
| 🔍 **Finds your TV** | Tap *Search for TVs*: a bounded 15-second search with a progress bar, or type the IP address (a Samsung TV is recognised by itself) |
| 📺 **Android TV, Samsung and LG** | Pick the kind of TV first; each has its own search and pairing. Android TV / Google TV, Samsung smart TVs from 2016, and LG webOS TVs (beta). One app for a home with all of them |
| 🔐 **Pair once** | Android TV: enter the 6-character code. Samsung: choose *Allow* on the TV. LG: choose *Accept* on the TV. Android TV and Samsung certificates are pinned, so nothing can pose as the TV |
| 😴 **Sleep timer** | Switch the TV off after any time you choose, with a live countdown, notification, extend and cancel. Never turns an off TV on |
| 📊 **Live status card** | One line: connection · TV on/off · volume · current app. Tap for model, volume bar, address and more (Samsung TVs report the model and on/off, not volume or app; LG TVs report all of it) |
| ⌨️ **Type on the TV** | Write on the phone keyboard, send to the TV; your text is kept if sending fails |
| 🚀 **App keys** | A grid of colored one-tap circles for Netflix, YouTube, Disney+, Prime Video and more, on Android TV, Samsung and LG; on Android TV also your own deep links |
| 🎨 **Looks native** | Material You colors from your wallpaper, system light/dark theme, large touch targets |
| 📺 **Saved and available TVs** | Like Wi-Fi settings: your saved TVs on top (tap to open the remote), new TVs found nearby below. A saved TV that gets a new address is found again by itself |
| ⚡ **Tile and widget** | Quick Settings tile and home-screen widget for power and volume |
| 🛡 **Private by design** | Talks only to your TV on your Wi-Fi. No analytics, no cloud, no Google Play Services |
| 🌍 **Hebrew and English** | Full right-to-left support; the D-pad always stays physically correct |
| 🩺 **Built-in diagnostics** | Copy or share an app log (no secrets in it) to report a problem in seconds |

More detail on every feature: [docs/FEATURES.md](docs/FEATURES.md).

## 🚀 Pair in three steps

1. Put the phone and the TV on the **same Wi-Fi** (not a guest network) and switch the TV on. Open the app and pick
   the kind of TV: **Android TV / Google TV**, **Samsung**, **LG** (beta), or *I'm not sure*.
2. Tap **Search for TVs** and pick your TV.
   - **Android TV / Google TV:** the TV shows a **6-character code**: type it in the app.
   - **Samsung:** the TV asks whether to allow this phone: choose **Allow** with the TV's own remote.
   - **LG:** the TV asks whether to accept this phone: choose **Accept** with the TV's own remote.
3. Done. The app remembers the TV and reconnects by itself next time. Add more TVs of any kind from the title menu.

On Android 17 and newer, Android asks you to allow access to devices on your local network. The app cannot work
without it.

## 🧭 Compatibility at a glance

| | Status |
| :--- | :--- |
| **TCL Google TV** + Android phone | ✅ Works (maintainer-tested: pairing, navigation, volume, status) |
| Other Android TV / Google TV (Sony, Philips, Xiaomi, NVIDIA Shield, Chromecast with Google TV…) | ⏳ Expected to work (same protocol), **not yet tested** |
| **LG** webOS TV, 2014 and newer | 🧪 Beta in v0.6.0: tested against a simulated TV; first real-TV run (maintainer): search, pairing and the remote work |
| Hisense VIDAA, LG NetCast | ❌ Not supported ([research](docs/research/README.md)) |
| **Samsung** smart TV, 2016 and newer (Tizen) | ✅ Works (maintainer-tested on a UE65RU7100 and a second Samsung: search, Allow pairing, remote, sleep timer) |
| Samsung TV from before 2016 | ❌ Not supported (older, different protocols) |
| iPhone | ❌ Android app only |

Tested something? Add your device with the
[compatibility report](../../issues/new?template=device_compatibility.yml). The full table and the reasons are in
[docs/COMPATIBILITY.md](docs/COMPATIBILITY.md).

## 🎯 Design principles

The look will keep evolving; these rules will not. They are written down in
[docs/DESIGN_PRINCIPLES.md](docs/DESIGN_PRINCIPLES.md).

1. **The remote is the product.** Everything else stays small, so the keys are always the focus of the screen.
2. **Compact first, details on demand.** One line tells you what matters; a tap shows the rest.
3. **Problems are never hidden.** A failure and its fix (*Reconnect*, *Pair again*, permission) are always visible.
4. **Only say what is true.** If the TV did not report something, it is left out, never guessed.
5. **Never lose the user's text** and never leave a key held down on the TV.
6. **Feel native:** follow the system theme and colors, big touch targets, correct right-to-left.
7. **Quiet and private:** nothing runs on the network until needed, nothing leaves the phone.

## 🛠 Under the hood

Kotlin and Jetpack Compose on the phone, and one **pure-JVM protocol module per kind of TV**. The app talks to every
TV through one small interface, `TvRemote`, so a new kind of TV is a new module, not a rewrite. Everything happens on
your Wi-Fi, directly between the phone and the TV: no server, no account, no cloud.

### Architecture

```mermaid
flowchart LR
    UI[Compose UI<br/>remote · status · pairing] --> VM[ViewModels]
    VM --> RC[RemoteController<br/>application scoped]
    RC --> F[PlatformSessionFactory<br/>picks the client by TV type]
    F --> TR{{TvRemote}}
    TR --> RS[Android TV<br/>RemoteSession · TLS :6466]
    TR --> SR[Samsung<br/>SamsungRemote · WSS :8002]
    TR --> LR[LG webOS<br/>LgRemote · WSS :3001 / WS :3000]
    RS --> ATV[(Android TV)]
    SR --> STV[(Samsung TV)]
    LR --> LTV[(LG TV)]
    VM --> D[Search<br/>mDNS · SSDP]
    F --> K[(Encrypted token store<br/>pins · keys · MACs)]
```

| Module | What it holds |
| :--- | :--- |
| `remote-core` | The contract every TV implements (`TvRemote`, connection state, TV state, key codes), plus shared SSDP search and Wake-on-LAN |
| `protocol` | Android TV Remote v2: protobuf (Wire) over TLS, the 6-character pairing, certificate pinning, `FakeTv` |
| `protocol-samsung` | Samsung Tizen: JSON over a WebSocket on port 8002, *Allow* pairing, certificate pinning, `FakeSamsungTv` |
| `protocol-lg` | LG webOS (beta): SSAP, JSON over a WebSocket on port 3001 (or 3000), confirm-on-TV pairing, `FakeLgTv` |
| `app` | Screens, view models, search, saved TVs, encrypted storage, sleep timer, tile, widget, diagnostics |

The connection lives in an application-scoped `RemoteController`, never in a screen, so rotating the phone or moving
between screens cannot drop it. The remote screen, status card, sleep timer, tile and widget know only `TvRemote`;
they do not know which kind of TV they are talking to.

### How it works, from search to a key press

```mermaid
sequenceDiagram
    actor U as You
    participant A as App
    participant T as TV
    U->>A: Add a TV, pick its kind
    A->>T: Search on the Wi-Fi (mDNS for Android TV, SSDP for Samsung and LG)
    T-->>A: Name, model, address
    U->>A: Pick the TV
    A->>T: Ask to pair
    T-->>U: A code (Android TV) or a question (Samsung, LG)
    U->>T: Type the code in the app, or answer on the TV
    T-->>A: Paired: a certificate (Android TV), a token (Samsung) or a client key (LG)
    A->>A: Save it encrypted on the phone
    A->>T: Connect with it (next time: no question)
    T-->>A: State: on/off, volume, current app
    U->>A: Press a key
    A->>T: The key, in that TV's own language
```

1. **Search.** Android TVs announce themselves with mDNS; Samsung and LG answer an SSDP question on the local
   network. You can always type the IP address instead.
2. **Pair once.** Each TV proves the phone is welcome in its own way, and the app stores the result encrypted with
   an Android Keystore key, excluded from backups. Android TV and Samsung certificates are pinned, so another device
   cannot pose as your TV later.
3. **Connect.** On the next start the app reconnects by itself, with no question on the TV, and keeps the link
   alive with pings; if an Android TV's address changes, search finds it again.
4. **Keys and status.** Keys use Android key codes inside the app; each module translates them to its TV (a protobuf
   key event, a Samsung key name, or an LG button or command). The TV reports its state back to the status card.
5. **Power.** Off is a command to the TV. On: an Android TV in light standby wakes from the power key; an LG TV
   wakes with Wake-on-LAN when *Turn on via Wi-Fi* is enabled (the app learns its network address while connected);
   a Samsung TV cannot be switched on from the app yet.

### Tested without a TV

Each protocol module ships a **simulated TV** (`FakeTv`, `FakeSamsungTv`, `FakeLgTv`) that speaks the real protocol
over real sockets. Pairing, refusals, dropped connections, keys, text, state and the sleep timer are tested end to
end against it, and the app's screens are tested with Robolectric. Real TVs are covered by the
[hardware checklist](TESTING.md).

Read more: [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) · design decisions: [DECISIONS.md](DECISIONS.md) ·
build it yourself: [docs/BUILDING.md](docs/BUILDING.md).

## 📚 Documentation

| Doc | What is in it |
| :--- | :--- |
| [Install guide](docs/INSTALL.md) | Step-by-step install, updating, checking the download |
| [Features](docs/FEATURES.md) | Every feature in detail |
| [Compatibility](docs/COMPATIBILITY.md) | What works, what is untested, what is not supported and why |
| [Design principles](docs/DESIGN_PRINCIPLES.md) | The UI and UX rules that stay true while the look changes |
| [Architecture](docs/ARCHITECTURE.md) | Protocol, modules, threading, security, testing |
| [Privacy and security](docs/PRIVACY_AND_SECURITY.md) | What the app does and does not do with your data |
| [Building](docs/BUILDING.md) | Build, test, sign |
| [Releasing](docs/RELEASING.md) | For maintainers |
| [Known limitations](docs/KNOWN_LIMITATIONS.md) | Honest list of what is not done or not verified |
| [Hardware testing](TESTING.md) | The checklist for real TVs |
| [Decisions](DECISIONS.md) | Why things are built the way they are |

## 🗺 Roadmap

**Next**
1. Run the full hardware checklist on more Android TV / Google TV devices and record the results.
2. A permanent signing key, so updates install over the previous version.
3. A clear message when a key could not be sent while disconnected.

**Exploring**
- LG (webOS): the beta is in v0.6.0 ([spec](docs/specs/lg/README.md)); next is the hardware checklist on a real LG TV
  and taking it out of beta. Hisense VIDAA was researched too and is blocked for now
  ([docs/research/](docs/research/README.md)).
- Samsung: switching the TV on (Wake-on-LAN), finding a TV again after its address changed, volume in the status card.
- F-Droid listing, more translations, a touchpad mode.

Ideas and starter tasks: [docs/ISSUES.md](docs/ISSUES.md).

## 🤝 Contributing

Contributions of every size are welcome: **device reports**, translations, bug fixes, features and docs. Read
[CONTRIBUTING.md](CONTRIBUTING.md) and the [Code of Conduct](CODE_OF_CONDUCT.md), then pick a
[good first issue](docs/ISSUES.md). The one hard rule: **no proprietary, tracking or ad dependencies**, so the app
stays fully F-Droid compatible. Found a vulnerability? Follow [SECURITY.md](SECURITY.md).

## 🙏 Credits

The Android TV Remote protocol is not officially documented. This project's wire structure and `.proto` files are
an original implementation. These community projects were consulted **for reference only**, and no code was
copied from them: [tronikos/androidtvremote2](https://github.com/tronikos/androidtvremote2) (Apache-2.0) and
[dgmltn/Dpad](https://github.com/dgmltn/Dpad). The Samsung client is an independent implementation too; the
Samsung remote protocol was learned from [xchwarze/samsung-tv-ws-api](https://github.com/xchwarze/samsung-tv-ws-api)
(LGPL-3.0), the [Home Assistant Samsung TV integration](https://www.home-assistant.io/integrations/samsungtv/) and
a probe on a real TV, again **for reference only**. The LG client is an independent implementation as well; the LG
webOS protocol was learned from [aiowebostv](https://github.com/home-assistant-libs/aiowebostv) (Apache-2.0),
[lgtv2](https://github.com/hobbyquaker/lgtv2) (MIT), [bscpylgtv](https://github.com/chros73/bscpylgtv) (MIT),
[PyWebOSTV](https://github.com/supersaiyanmode/PyWebOSTV) and
[LGWebOSRemote](https://github.com/klattimer/LGWebOSRemote), **for reference only**: no code and no LG-signed
manifest were copied. Also built with [OkHttp](https://github.com/square/okhttp). Built with Kotlin, Jetpack Compose,
[Wire](https://github.com/square/wire) and kotlinx.coroutines / serialization.

## Disclaimer and license

Free TV Remote is an independent project and is **not affiliated with, endorsed by or sponsored by Google** or any
TV manufacturer, including Samsung and LG. "Android", "Android TV", "Google TV", "Samsung", "Tizen", "LG", "webOS", "Netflix" and other names are trademarks of their respective
owners and are used only to describe compatibility. No third-party logos are included.

Copyright (C) the Free TV Remote contributors. Licensed under the **GNU General Public License v3.0 only**; see
[LICENSE](LICENSE).
