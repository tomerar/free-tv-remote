# 3. Architecture

## 3.1 Today (v0.3.2)

```
app ── RemoteController ──► RemoteSession (Android TV, TLS :6466)      protocol module
    ── PairingCoordinator ─► PairingClient (TLS :6467)
    ── NsdTvDiscovery (_androidtvremote2._tcp)
    ── SavedTv { host, pin, ports, serviceName }   KeyCodes = Android keycodes
```

Everything above the protocol is written against Android TV types: `RemoteSession`, Android keycodes, the
certificate pin, the pairing code flow, mDNS discovery, deep-link shortcuts. Adding Samsung directly would mean
`if (samsung)` branches in the controller, the timer, the tile and the UI. We do not do that.

## 3.2 Target: a shell and platform units

```
                    ┌──────────────────────── app (shell) ────────────────────────┐
                    │ UI (remote, status, timer, keyboard, TVs, settings)          │
                    │ RemoteController · TvShutdownUseCase · SleepTimer · tile …   │
                    │            talks only to  ▼  (remote-core)                   │
                    │  TvPlatform registry ─► PlatformUnit (per type)              │
                    └───────────────┬──────────────────────────┬──────────────────┘
                                    │                          │
             platform/androidtv (app)                 platform/samsung (app)
             NSD discovery, code pairing UI,          SSDP discovery, "Allow" pairing UI,
             session adapter, key map, shortcuts      session adapter, key map, app ids
                    │                                          │
             :protocol (unchanged Android TV)          :protocol-samsung (new, pure JVM)
                    └──────────────┬───────────────────────────┘
                              :remote-core (new, pure JVM, tiny)
```

### Modules

| Module | Kind | Contains |
| --- | --- | --- |
| `:remote-core` (new) | pure Kotlin/JVM | `TvPlatform`, `RemoteKey`, `KeyAction`, `TvRemote`, `Capabilities`, `ConnectionState`, `TvState` (moved from `:protocol`, same fields) |
| `:protocol` | pure JVM | Android TV protocol, unchanged apart from importing the moved types; later renamed `:protocol-androidtv` only if it costs nothing |
| `:protocol-samsung` (new) | pure JVM | WebSocket client, pairing (token), messages, REST device info, `FakeSamsungTv` in testFixtures |
| `:app` | Android | shell + `platform/androidtv/*` + `platform/samsung/*` packages |

Keeping the platform UI and Android-specific pieces (NSD, SSDP multicast lock, Keystore) in `app` packages rather
than more Gradle modules keeps the build simple; the boundary is enforced by the interfaces and a detekt rule
(no `platform.samsung` import from `platform.androidtv` and vice versa, shell imports only `remote-core`).

### Core interfaces (sketch)

```kotlin
enum class TvPlatform { ANDROID_TV, SAMSUNG }

/** What the shell can ask for, independent of brand. Mapped per platform. */
enum class RemoteKey { POWER, UP, DOWN, LEFT, RIGHT, OK, BACK, HOME, MENU, SETTINGS, VOLUME_UP, VOLUME_DOWN,
    MUTE, CHANNEL_UP, CHANNEL_DOWN, PLAY_PAUSE, INFO, GUIDE, INPUT }

enum class KeyAction { TAP, PRESS, RELEASE }

data class Capabilities(
    val keys: Set<RemoteKey>, val text: Boolean, val textRequestSignal: Boolean,
    val reportsVolume: Boolean, val reportsApp: Boolean, val reportsPower: Boolean, val wakeOnLan: Boolean,
)

/** One live connection to one TV. Android TV wraps RemoteSession; Samsung is new. */
interface TvRemote {
    val connectionState: StateFlow<ConnectionState>
    val tvState: StateFlow<TvState>          // isOnFresh semantics kept for the sleep timer
    val connectedSince: StateFlow<Long?>
    val capabilities: Capabilities
    fun start(); fun stop()
    suspend fun key(key: RemoteKey, action: KeyAction = KeyAction.TAP): Boolean
    suspend fun text(text: String): Boolean
    suspend fun launch(target: String): Boolean
}
```

In the app:

```kotlin
interface PlatformUnit {
    val platform: TvPlatform
    fun discovery(): TvDiscovery                       // results carry the platform
    fun createRemote(scope: CoroutineScope, tv: SavedTv): TvRemote
    val defaultShortcutTargets: Map<String, String>   // shortcut id → link or app id
    // the pairing screen is a Compose route owned by the unit
}
```

`RemoteController`, `TvShutdownUseCase`, the sleep timer, tile and widget move from `RemoteSession` and keycodes to
`TvRemote` and `RemoteKey`. Their logic does not change.

## 3.3 Data model and migration

```kotlin
@Serializable data class SavedTv(
    val id: String, val name: String, val host: String,
    val platform: TvPlatform = TvPlatform.ANDROID_TV,      // missing in old data → Android TV (R-PLAT-3)
    val androidTv: AndroidTvLink? = null,                   // pin, ports, serviceName (today's fields)
    val samsung: SamsungLink? = null,                       // port, encrypted token ref, cert pin, mac, model
)
```

Migration: a decoder that reads today's flat JSON (`pin`, `remotePort`, …) into `androidTv`. Covered by a test with
a JSON snapshot from v0.3.2. No data is rewritten until the user changes something, so a downgrade keeps working
as long as no Samsung TV was added.

The Samsung token is a secret: stored in the existing Keystore-protected file next to the client identity (not in
DataStore JSON), keyed by TV id; excluded from backup; never logged.

Shortcuts: `AppShortcut` gets `targets: Map<TvPlatform, String>`; the old `link` field is read as the Android TV
target.

## 3.4 Samsung unit internals

- **Transport:** WebSocket over TLS on 8002. Library: **OkHttp** (Apache-2.0, pure JVM, already the de-facto
  standard, F-Droid fine), added only to `:protocol-samsung`. Alternative considered: a hand-written RFC 6455 client
  (≈300 lines, no dependency) — rejected for now because framing/ping/close edge cases are a reliability risk; can be
  revisited. DECISIONS entry required.
- **Trust:** first successful "Allow" pins the TV certificate's public key (as with Android TV); later connections
  require the same key (N-4, if P-0 shows the key is stable; else fall back to token-only and document it).
- **Session:** same supervision rules as `RemoteSession`: generations, backoff, idle timeout, no socket close on
  the main thread, `Failed(NOT_PAIRED)` on `ms.channel.unauthorized`.
- **Power state:** `GET /api/v2/` → `PowerState`; `isOnFresh = true` only from that answer during the current
  connection. Without it `reportsPower = false` and the sleep timer is disabled for that TV (R-SAM-7).
- **Discovery:** SSDP M-SEARCH on the LAN with a `MulticastLock`, bounded to the same 15 s; result → `DiscoveredTv
  (platform = SAMSUNG, host, name, model)`. Exact search target from P-0.
- **Key hold:** `PRESS`/`RELEASE` map to `Press`/`Release`; the existing `KeyGestures` code does repeats.

## 3.5 Error handling and diagnostics

Same vocabulary as today (`UNREACHABLE`, `REJECTED`/denied, `NOT_PAIRED`, `CERTIFICATE_MISMATCH`), same log
prefixes with the platform added (`Connection[samsung]: …`). The token, the name parameter and the full IP are
never logged.

## 3.6 Testing strategy

| Layer | What |
| --- | --- |
| `:remote-core` | key mapping tables are total (every `RemoteKey` mapped or declared unsupported) |
| `:protocol-samsung` | `FakeSamsungTv` (OkHttp MockWebServer WebSocket, test-only): allow / deny / ask-every-time, token reuse, keys, text, launch, PowerState on/off/missing, socket drop, cert change |
| `:app` | migration from v0.3.2 JSON; controller switching between an Android TV fake and a Samsung fake; sleep timer refuses a TV without power reports; Robolectric screenshots of the type picker and Allow screen in EN/HE |
| Android TV regression | the full existing suite, unchanged; plus the hardware checklist rows C, D, E, G, P on one Android TV after the refactor |
| Hardware | new TESTING.md section **S** (Samsung) filled on the maintainer's TV |

## 3.7 Alternatives considered

| Option | Why not (now) |
| --- | --- |
| App-wide mode chosen at first start | Breaks homes with both kinds; user would have to switch modes |
| Two separate APKs | Duplicate shell, two releases, two signing flows; no benefit over units in one app |
| `if (platform == SAMSUNG)` in the existing code | Spreads Samsung through every file; impossible to add LG cleanly; high regression risk |
| SmartThings cloud API | Needs an account and the internet; against the project's principles |
| Using `samsungtvws` via Python/Chaquopy | Heavy, LGPL linking questions, not pure Kotlin |
