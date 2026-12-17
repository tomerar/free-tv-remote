# 5. Plan

Each phase has tasks (with the requirement IDs they serve), an exit gate, and what ships. Estimates are for one
engineer and exclude waiting for hardware tests.

## P-0 Probe on the real Samsung (1–2 days) — answers 04 §4.7

| Task | Serves |
| --- | --- |
| Create `:protocol-samsung` with a minimal client: connect 8002, read token, send a key, send text, launch app, read `/api/v2/` | R-SAM-2..6 |
| A **debug-build-only** "Samsung lab": a separate launcher entry that exists only in the debug APK (`app/src/debug`, `debugImplementation(:protocol-samsung)`), so release builds contain none of it. IP field, device info, connect 8002/8001, keys, hold, text, app launch, app list, SSDP search, and a "Copy report" with identifiers removed | 04 §4.7 |
| SSDP probe: send M-SEARCH for a few search targets and log who answers | R-SAM-1 |

Exit gate: the owner runs the lab on the Samsung and sends the log; 04-samsung-protocol.md is updated with **H**
marks; decisions on cert pinning, PowerState and discovery are written down. If the TV is H/J series (encrypted),
stop and re-plan.

Ships: the CI debug APK only (`io.github.tomerar.freetvremote.debug`, installs next to the released app), not a release.

Status: built and tested in code (client, messages, SSDP parser, handshake against a fake); waiting for the owner's report.
Note for P-3: the device-info page and port 8001 are cleartext HTTP/WS, so the release app will need a network security
config that allows cleartext to local addresses only.

## P-1 Refactor to shell + units, no behaviour change (3–5 days) — N-1

| Task | Serves |
| --- | --- |
| Add `:remote-core`; move `ConnectionState`, `TvState` there (imports only) | N-6 |
| `RemoteKey` + Android TV key map; UI and `KeyGestures` use `RemoteKey` | N-6 |
| `TvRemote` + `AndroidTvRemote` adapter wrapping `RemoteSession` (delegation only) | N-1 |
| `RemoteController`, `TvShutdownUseCase`, tile, widget, timer on `TvRemote` | R-COMMON-1 |
| `SavedTv.platform` + nested `androidTv` + migration decoder + snapshot test | R-PLAT-3, AC-5 |
| `PlatformUnit` registry with only Android TV; detekt boundary rule | N-6 |
| DECISIONS entries; ARCHITECTURE.md updated | — |

Exit gate: every existing test passes; owner re-runs hardware rows C, D, E, G, P on one Android TV; no visible change.
Ships: **v0.4.0** (refactor release). If anything regresses, it is fixed before P-2 starts.

## P-2 Samsung protocol complete (4–6 days)

| Task | Serves |
| --- | --- |
| `SamsungRemote` (implements `TvRemote`): supervision, backoff, token, cert pin, key/hold/text/launch, PowerState | R-SAM-2..6, N-4 |
| `FakeSamsungTv` and protocol tests (3.6) | N-2 |
| Samsung key map, capabilities, built-in app ids | R-SAM-3, R-SAM-5 |
| Token storage in the Keystore-protected store | N-3 |

Exit gate: protocol tests green; lab screen now uses `SamsungRemote` and passes on the real TV.

## P-3 App integration and UX (5–7 days)

| Task | Serves |
| --- | --- |
| Type picker screen (first start and Add a TV), "I'm not sure" combined search | R-PLAT-1 |
| Samsung search (SSDP) + manual IP, Allow screen with all states and the "asks every time" tip | R-SAM-1, R-SAM-2 |
| Platform label in title menu, My TVs, status card | 02 §2.5 |
| Capabilities in the remote and status card; disabled keys labelled | R-SAM-6, 02 §2.4 |
| Shortcut targets per platform; custom shortcut asks for type | R-SAM-5 |
| Sleep timer gated on `reportsPower` with explanation | R-SAM-7 |
| Optional Wake-on-LAN for Samsung | R-SAM-8 |
| EN/HE strings, accessibility, screenshots review | R-COMMON-2 |

Exit gate: AC-1..AC-6 pass on the owner's Samsung and one Android TV.
Ships: **v0.5.0 (Samsung beta)**, with "Beta" on the Samsung card.

## P-4 Hardening and docs (2–3 days)

TESTING.md section S + template rows; COMPATIBILITY.md (Samsung 2016+ beta, tested models); KNOWN_LIMITATIONS
(no volume/app reports, access prompt, VLANs, Frame TVs); PRIVACY_AND_SECURITY (SSDP, token storage); README.
Fix what the owner's week of use finds. Ships: v0.5.x; "Beta" removed only after a second Samsung model is tested.

## Risks

| Risk | Likelihood | Mitigation |
| --- | --- | --- |
| The refactor breaks Android TV | medium | behaviour-free release first; full tests; hardware regression rows |
| The owner's Samsung is H/J (encrypted) | low–medium | P-0 checks the model first; stop and re-plan |
| TV asks "Allow" every time | medium | detect and show the setting tip |
| No `PowerState` on the model | medium | sleep timer disabled for that TV, explained |
| TLS cert changes on reboot | unknown | P-0 test; fall back to token-only trust, documented |
| SSDP blocked / not answering | medium | manual IP always available |
| Licence: `samsungtvws` is LGPL-3.0 | – | independent implementation; sources cited as documentation only |
| Scope creep (art mode, volume via UPnP) | medium | listed as non-goals; separate spec later |

## Rollback

Each release is independent. Samsung support lives in its own unit; if it misbehaves, the type card can be hidden
behind a build flag without touching Android TV.
