# Spec: Samsung TV support (multi-platform remote)

Status: **Done.** Shipped in v0.5.0; "Beta" dropped in v0.5.1 after the owner verified it on two Samsung TVs
(pairing, the remote, the sleep timer). Open items live in the roadmap and KNOWN_LIMITATIONS (Wake-on-LAN, a TV
that changed address, volume in the status card) and in TESTING.md section S.

This folder is the single source of truth for adding Samsung (Tizen) TVs next to Android TV. Work follows the
files in order. A phase starts only when the previous phase's exit criteria are met, and every decision that
changes a file here is written into the file in the same commit.

| # | File | Answers |
| --- | --- | --- |
| 1 | [01-requirements.md](01-requirements.md) | What we build, for whom, and what "done" means (acceptance criteria) |
| 2 | [02-ux.md](02-ux.md) | How the user picks a TV type, pairs, and uses the remote; screens and copy |
| 3 | [03-architecture.md](03-architecture.md) | Modules, interfaces, data model, migration, security, testing strategy |
| 4 | [04-samsung-protocol.md](04-samsung-protocol.md) | What the Samsung protocol is, and how sure we are of each fact |
| 5 | [05-plan.md](05-plan.md) | Phases, tasks, exit criteria, releases, risks and rollback |

## The approach in one paragraph

The user chooses the **type of TV per TV**, when adding it (not one mode for the whole app), so a home with an
Android TV and a Samsung works in one app. Each platform is a self-contained unit (its own discovery, pairing,
connection and key map) behind one small interface. The shared shell (the remote screen, status card, sleep
timer, storage, diagnostics) talks only to that interface. Android TV is moved behind the interface first, in a
release that changes **no behaviour**, guarded by the existing tests and a regression check on real TVs. Samsung
is added only after that, starting with a probe on the real Samsung TV, so every protocol assumption is verified
on hardware before the app depends on it.

## Process rules

- Requirements have IDs (`R-…`), acceptance criteria (`AC-…`), and every task in the plan names the IDs it serves.
- A fact about the Samsung protocol is marked **verified (source)**, **verified (hardware)** or **unverified**.
  Code may rely on "unverified" only behind a fallback and a log line.
- No Android TV code changes behaviour in the refactor phase. Any diff that would is split out and reviewed alone.
- Each phase ends with: all checks green (`./gradlew check`), docs updated, a hardware note from the owner's TVs.
