# Spec: LG webOS TV support

Status: **Beta, built; waiting for the first run on a real LG TV.** Shipped as v0.6.0 with a "Beta" badge on the type
picker. Everything here is tested against a simulated TV; the facts marked **?** in [04-lg-protocol.md](04-lg-protocol.md)
are settled by the first hardware run (the probe checklist in [05-plan.md](05-plan.md)).

This folder is the source of truth for LG support. It follows the Samsung spec's process
([../samsung/README.md](../samsung/README.md)) and builds on the research in
[../../research/lg-webos.md](../../research/lg-webos.md).

| # | File | Answers |
| --- | --- | --- |
| 1 | [01-requirements.md](01-requirements.md) | What we build and what "done" means |
| 2 | [02-ux.md](02-ux.md) | Picking LG, pairing, the remote, turning on, copy |
| 3 | [03-architecture.md](03-architecture.md) | Module, classes, data, security, tests |
| 4 | [04-lg-protocol.md](04-lg-protocol.md) | The exact messages the app sends and expects, and how sure we are |
| 5 | [05-plan.md](05-plan.md) | Phases, exit gates, the hardware checklist, risks |

## The approach in one paragraph

LG is a third platform unit behind the same `TvRemote` interface, next to Android TV and Samsung, so the remote screen,
status card, sleep timer, tile and widget work without knowing it is an LG. Unlike Samsung we skip a separate probe
release: the research is deep (eight open-source clients read), the protocol shape is the same as Samsung's (JSON over
a WebSocket, a yes/no prompt on the TV), and the owner can test the same evening. So the full client ships as a
**beta**, with clear logs in Diagnostics, and the first hardware run doubles as the probe. Because the "confirm on the
TV" pairing is now shared by Samsung and LG, that flow is generalised once instead of copied.

## Decisions

| # | Decision | Why |
| --- | --- | --- |
| L1 | Pair with **our own unsigned manifest** only, never LG's signed one | LG's signature is LG's, copied from its app; webOS 26 blacklists it; unsigned covers every feature we use |
| L2 | Try `wss://:3001` first, then `ws://:3000`, and remember nothing | New firmware closes 3000; TVs before 2018 only have 3000. Trying both costs under a second |
| L3 | Accept the TV's certificate without pinning it | Every LG TV ships the **same** certificate and key, so a pin proves nothing about *this* TV. The pin is still recorded for diagnostics |
| L4 | WebSocket pings on (10 s) | The TV answers pings; a TV in standby can leave the socket half-open |
| L5 | Buttons on the pointer socket; volume, power, apps and text over SSAP | SSAP answers, so the app knows a command arrived; the button socket has no replies |
| L6 | Holding a key repeats it every 150 ms | The button socket has no press / release |
| L7 | Power key: `system/turnOff` when connected (it only turns off); Wake-on-LAN when not | The sleep timer can never turn an off TV on; turning on needs Wake-on-LAN |
| L8 | The client key and the TV's MAC addresses go in the encrypted token store, never in logs | Same rule as the Samsung token |
| L9 | One "confirm on the TV" pairing flow for Samsung and LG | Same states, same screen; only the wording and timeout differ |
