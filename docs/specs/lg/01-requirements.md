# 1. Requirements

## Who and why

People with an LG smart TV (webOS, 2014 and newer; best from 2016) who want a free, ad-free phone remote and the sleep
timer. In Israel and Europe LG is the largest TV brand the app did not cover.

## Functional requirements

| ID | Requirement |
| --- | --- |
| R-LG-1 | "LG (webOS)" appears on the "What kind of TV" screen, marked **Beta**. "I'm not sure" also searches for LG TVs |
| R-LG-2 | The search finds LG TVs on the same Wi‑Fi (SSDP `urn:lge-com:service:webos-second-screen:1`) and shows their name and model. Typing an IP address also works |
| R-LG-3 | Pairing: the TV asks to accept this phone; the app waits up to 2 minutes, then saves the TV. Denied, no answer and unreachable each get their own message and a Retry |
| R-LG-4 | Reconnecting with the saved key needs no prompt; the app reconnects by itself after drops, as for the other TVs |
| R-LG-5 | Remote keys: D-pad, OK, Back, Home, volume, mute, channels, playback, Info, Guide, Menu, Settings, Input, Power. Keys LG has no equivalent for are shown disabled |
| R-LG-6 | Holding a key (volume, arrows) repeats it until released |
| R-LG-7 | Typing on the phone keyboard writes into the TV's text field; Enter and Backspace work; the keyboard key lights up when the TV has a text field open |
| R-LG-8 | App shortcuts (Netflix, YouTube, Disney+, Prime Video, Spotify, Plex, Apple TV) open the LG app |
| R-LG-9 | Status card: on/off, volume, mute, current app with its name, model |
| R-LG-10 | Sleep timer turns the TV **off** only; it never turns on a TV that is already off |
| R-LG-11 | Power key while the TV is off: Wake-on-LAN to the TV's addresses, learned at pairing (needs the TV's "Turn on via Wi‑Fi" setting) |
| R-LG-12 | Removing the TV deletes its key and addresses |

## Non-functional

| ID | Requirement |
| --- | --- |
| N-LG-1 | No change in behaviour for Android TV or Samsung. All existing tests pass unchanged except renamed pairing types |
| N-LG-2 | No LG code, keys, certificates or signatures copied into the repository; an independent implementation (D36) |
| N-LG-3 | Secrets (client key, MAC addresses) are encrypted at rest and never logged; logs show what happened, not identifiers |
| N-LG-4 | The protocol module is plain Kotlin/JVM with unit tests against a simulated LG TV; the app has integration tests |
| N-LG-5 | No new dependency (OkHttp and kotlinx.serialization are already used) |

## Acceptance criteria

| ID | Criterion | How checked |
| --- | --- | --- |
| AC-LG-1 | Pairing with a simulated TV: accept → saved with key; deny → "denied"; silence → "no answer" | unit + app integration tests |
| AC-LG-2 | Reconnect with the saved key: no second prompt | unit test |
| AC-LG-3 | Every mapped key reaches the simulated TV as the right button or SSAP call; holds repeat and stop | unit tests |
| AC-LG-4 | Power state, volume, app and keyboard focus from the TV's pushed updates reach `TvState` | unit tests |
| AC-LG-5 | The sleep timer's shutdown turns a simulated LG off and never sends anything to an off one | unit test |
| AC-LG-6 | Port 3000 fallback works when 3001 is closed | unit test |
| AC-LG-7 | `./gradlew check` green: tests, lint, detekt, ktlint | CI |
| AC-LG-8 | On the owner's LG TV: pairing, keys, volume, an app, the sleep timer | hardware run (beta exit) |
