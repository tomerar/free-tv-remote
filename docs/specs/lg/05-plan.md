# 5. Plan

| Phase | Work | Exit gate | Status |
| --- | --- | --- | --- |
| L-0 Research | [../../research/lg-webos.md](../../research/lg-webos.md) | Go decision | Done |
| L-1 Spec | This folder | Decisions L1–L9 written | Done |
| L-2 Shared pieces | `TvPlatform.LG_WEBOS`; `SsdpProbe` to `:remote-core`; `WakeOnLan`; the confirm-on-TV pairing generalised (Samsung behaviour unchanged) | All existing tests green | Done |
| L-3 `:protocol-lg` | Messages, manifest, TLS, channel, connector, keys, remote, pairing, `FakeLgTv`, unit tests (AC-LG-1..6) | Module tests green | Done |
| L-4 App | Session factory, discovery, pairing screen, type card (Beta), shortcuts, strings EN/HE, integration and screenshot tests | `./gradlew check` green | Done |
| L-5 Release | Docs, v0.6.0 (beta), APK | Release workflow green | Done |
| L-6 Hardware | The owner's LG: the checklist below; facts marked **H** in 04; fixes | AC-LG-8 | **In progress**: first run paired and connected (see below) |
| L-7 Out of beta | After it works on the owner's TV (and ideally an older one) | — | Later |

## Hardware checklist (the first evening)

Install, then *Settings > Diagnostics* has a log of every step. Record the TV model, year and webOS version
(*Settings → Support → TV information*).

1. Add a TV → LG (webOS). Is the TV found? With which name?
2. Pair: does the question appear on the TV? Its exact wording and buttons. Accept → the remote opens.
3. Keys: arrows, OK, Back, Home, volume (tap and hold), mute, channels. Menu and Settings: what opens?
   Input: does the input list open?
4. Status card: on, volume, current app name.
5. Open Netflix and YouTube from the shortcuts; also Spotify and Plex if installed.
6. Open YouTube search and type on the phone (English and Hebrew), Backspace, Enter. Does the keyboard key light up?
7. Close the app and open it again: no new question on the TV.
8. Power: off from the app. Then on from the app (needs *Turn on via Wi‑Fi*); how long does it take?
9. Sleep timer: 1 minute; does the TV go off? With the TV already off, set it again: it must not turn on.
10. Send the log from Diagnostics.

## First run (2026-12-18, v0.6.0)

- Search found the TV; pairing showed the question within about a second; after *Accept* the key was saved, the
  model and two network addresses were reported, and the remote connected on port 3001 (**wss**).
- The first attempt failed about 12 s after the question appeared: the TV broke the connection (SocketException)
  while its question was still up, and the app said *unreachable*. Cause: nobody pressed *Accept* in time; the TV
  removes its question by itself after about 12 s (not 2 minutes, as the hint said; the hint now says to have the
  TV's remote ready). Fixed after v0.6.0: a connection that ends after
  the TV has asked is now reported as *no answer, try again* (test: `LgPairingTest`, `Prompt.DROP` in `FakeLgTv`).
- Steps 3 to 10 of the checklist are still to be recorded.

## Risks

| Risk | Effect | Mitigation |
| --- | --- | --- |
| Unsigned pairing refused on an older TV | No pairing | Logged with the TV's error; recorded as unsupported; reconsider only with evidence |
| `socketPath` in an unexpected form | Buttons fail, SSAP still works | Logged; URL normalised to the port in use |
| Menu / Input buttons differ by model | A key does the wrong thing | Marked **?**; fixed from the hardware run |
| The prompt wording is not "Accept" | Confusing copy | The hint explains; copy fixed after the run |
| Wake-on-LAN over Wi‑Fi unreliable | Cannot turn on | Three rounds, both MACs; documented as setting-dependent |

Rollback: LG is a separate unit; removing the type card hides it without touching Android TV or Samsung.
