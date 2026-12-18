# Research: more TV platforms

Research notes for platforms the app does **not** support yet. Nothing here is implemented or checked on hardware.
Each note says what is known (with sources), what fits the app's `TvRemote` shape, what is risky, and the **P-0
probe**: what to run on a real TV before writing the client, as was done for Samsung
([spec](../specs/samsung/README.md)).

| Note | Platform | Verdict | First step |
| --- | --- | --- | --- |
| [lg-webos.md](lg-webos.md) | LG webOS | **Built as a beta in v0.6.0** ([spec](../specs/lg/README.md)); first real-TV run pending. Original verdict: go, when an LG TV is available. Same shape as Samsung, more status. Pairing changed in 2026; we would ship only our own unsigned manifest | P-0 on a real LG TV, ideally one old (webOS ≤ 4) and one new |
| [hisense-vidaa.md](hisense-vidaa.md) | Hisense VIDAA (also Toshiba and other VIDAA TVs) | **Not now.** Newer TVs need a client certificate that only Hisense's app holds; we can't ship it | P-0 step 3: does the TV accept a connection without a client certificate? |
| [tv-platforms-landscape.md](tv-platforms-landscape.md) | All systems by brand and market | Android TV + Samsung + LG covers nearly all TVs in Israel. Abroad, Roku (easy, official API) and Fire TV are next | — |

## How a platform gets added

1. A research note here.
2. A P-0 probe on a real TV, results marked **H** in the note.
3. A spec under `docs/specs/<platform>/`, then a `:protocol-<platform>` module implementing `TvRemote`, a type on the
   type picker, a pairing screen, and tests against a fake TV.
4. Docs and compatibility table updated only with what was checked.

Read other projects' code for protocol facts only, and write an independent implementation ([D36](../../DECISIONS.md)).
Never ship keys, certificates or signatures taken from a manufacturer's app.
