# 1. Requirements

## 1.1 Goal

Control a Samsung smart TV (Tizen, 2016 and newer) from the same Free TV Remote app, over the local Wi-Fi, with the
same principles as today: no cloud, no account, no Google Play Services, no analytics, open source, F-Droid ready.
Android TV support must keep working exactly as it does in v0.3.2.

## 1.2 Users and situations

- **U1** A home with one Samsung TV.
- **U2** A home with both kinds (the maintainer's: TCL and Haier Google TVs, an NVIDIA Shield, a Samsung). The
  user switches between them from the title menu, as today.
- **U3** An existing user who updates the app: their saved Android TVs, shortcuts and settings stay as they are.

## 1.3 Non-goals (this spec)

- Samsung 2014–2015 (H and J series, encrypted PIN protocol) and before 2014 (legacy port 55000).
- LG (webOS), Roku, Fire TV. The architecture must not block them, but they are not built.
- Samsung SmartThings (cloud) control. Art mode / Frame TV features beyond safe power-off.
- Touchpad / mouse mode, voice.

## 1.4 Functional requirements

| ID | Requirement |
| --- | --- |
| R-PLAT-1 | When adding a TV the user chooses its type: **Android TV / Google TV** or **Samsung**. A third choice, **"I'm not sure"**, searches for both. |
| R-PLAT-2 | The type is stored per saved TV. Switching the active TV switches the connection type without any other action. |
| R-PLAT-3 | Existing saved TVs are treated as Android TV with no user action (migration). |
| R-SAM-1 | The app finds Samsung TVs on the network (search with progress, like today) and can add one by IP address. |
| R-SAM-2 | Pairing: the app connects, the TV shows "Allow", the user accepts on the TV; the app saves the token it gets. No code is typed. |
| R-SAM-3 | Keys: power, D-pad and OK, back, home, menu/settings, volume +/-, mute, channel +/-, play/pause, source/input, info, guide (where the TV has an equivalent). Hold-to-repeat as today. |
| R-SAM-4 | Text: the keyboard sheet sends text to the TV's focused field. |
| R-SAM-5 | App keys open Samsung apps (Netflix, YouTube, Disney+, Prime Video…) using Samsung app ids. |
| R-SAM-6 | Status card shows connection, TV model, and power state when the TV reports it. Facts the TV does not report are not shown (no invented values). |
| R-SAM-7 | The sleep timer works for a Samsung TV **only if** it reports its power state; otherwise the timer explains why it is unavailable for that TV. The "never turn an off TV on" rule stays. |
| R-SAM-8 | Power on through Wake-on-LAN when the TV allows it (optional setting, off when the MAC address is unknown). |
| R-SAM-9 | Diagnostics log covers Samsung steps with the same privacy rules (no tokens, masked addresses). |
| R-COMMON-1 | Quick Settings tile, widget and sleep timer act on the active TV whatever its type. |
| R-COMMON-2 | Hebrew and English, right-to-left, accessibility labels and 48 dp targets for every new screen. |

## 1.5 Non-functional requirements

| ID | Requirement |
| --- | --- |
| N-1 | No behaviour change for Android TV. All existing tests pass unchanged except imports/renames. |
| N-2 | Protocol code stays pure JVM (no Android imports) and is covered by a simulated Samsung TV in tests. |
| N-3 | Secrets (the Samsung token) are stored like the Android TV identity: encrypted with the Android Keystore, excluded from backup, never logged. |
| N-4 | The TV's TLS certificate is pinned on first successful pairing (trust on first use); a changed certificate stops the connection with "Pair again". To be confirmed on hardware (P-0). |
| N-5 | New dependencies only if open source, JVM, F-Droid compatible, and justified in DECISIONS.md. |
| N-6 | Adding a third platform later means adding one new unit, not changing the shell. |

## 1.6 Acceptance criteria (end of the whole spec)

- **AC-1** Fresh install → "What kind of TV?" → Samsung → the maintainer's Samsung is found (or typed by IP) →
  "Allow" on the TV → remote opens, status shows Connected and the model.
- **AC-2** Every key in R-SAM-3 works on the maintainer's Samsung; holding Volume repeats; text appears in a TV
  search field; Netflix and YouTube keys open the apps.
- **AC-3** Closing and reopening the app reconnects without a new "Allow" prompt (token reused), assuming the TV's
  access notification setting is "First time only".
- **AC-4** With the Samsung and an Android TV saved, switching between them from the title menu works both ways.
- **AC-5** Updating from v0.3.2 keeps every saved Android TV and its pairing (same signing key permitting); on a
  one-off-key release, the data model migration is covered by tests.
- **AC-6** The sleep timer on the Samsung either switches it off (and never on), or is shown as unavailable with
  the reason.
- **AC-7** `./gradlew check` green; new hardware checklist section filled for the Samsung and re-run for one Android TV.
