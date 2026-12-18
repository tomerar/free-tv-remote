# 3. Architecture

## Modules

```
:app ──► :protocol (Android TV)   ──► :remote-core
     ──► :protocol-samsung        ──► :remote-core
     ──► :protocol-lg  (new)      ──► :remote-core
```

- **`:remote-core`** gains `TvPlatform.LG_WEBOS` and two network helpers that more than one platform needs, moved or
  added under `core.net`: `SsdpProbe` (moved from `:protocol-samsung`, unchanged) and `WakeOnLan` (new).
- **`:protocol-lg`** (plain Kotlin/JVM, OkHttp, kotlinx.serialization; no new dependency):

| Class | Role |
| --- | --- |
| `LgMessages` | Builds and parses SSAP frames: `hello`, `register`, `request`, `subscribe`; the button text frame |
| `LgManifest` | Our unsigned manifest (permissions only) |
| `LgTls` | OkHttp clients that accept the TV's certificate (decision L3), report its pin, ping every 10 s |
| `LgChannel` | One open main socket: matches replies to requests by id, routes subscription updates, knows when it closed |
| `LgConnector` | Opens 3001, falls back to 3000, sends `hello` and `register`, waits for the prompt; returns `Connected` / `Denied` / `TimedOut` / `Failed` |
| `LgKeys` | Our key codes → an LG button name or an SSAP call |
| `LgRemote : TvRemote` | Reconnect loop, subscriptions → `TvState`, buttons over the pointer socket, holds, text, apps, power, Wake-on-LAN |
| `LgPairing` | First connect without a key; returns the key, model, name and MAC addresses |
| `testFixtures/FakeLgTv` | A simulated TV (MockWebServer, TLS or plain) for tests in this module and in `:app` |

- **`:app`**:
  - `LgSessionFactory` reads the key and MACs from the `TokenStore`, builds `LgRemote`, saves a new key if the TV
    issues one.
  - `LgTvDiscovery` (SSDP + the UPnP description for name and model) joins `CombinedTvDiscovery`.
  - The Samsung-only pairing classes become **`ConfirmPairingCoordinator` / `ConfirmPairScreen`** with a platform
    (decision L9). Samsung and LG plug in a `pair(host)` function returning a common `ConfirmPairOutcome`.
  - `AppShortcut.lgAppId` next to `samsungAppId`; the repository fills it for built-ins saved before.

## Data

- `SavedTv`: `platform = LG_WEBOS`, `remotePort = 3001`, `pin` = the certificate pin if seen (informational, L3),
  `model` from the TV.
- `TokenStore`: `tvId` → the client key; `"$tvId.wake"` → the MAC addresses (comma-separated). Both encrypted, removed
  with the TV.

## Connection lifecycle (`LgRemote`)

1. `connect`: 3001 TLS, else 3000. `hello`, then `register` with the saved key. `registered` → connected.
2. On connect: request `getSystemInfo` (model), `connectionmanager/getinfo` (MACs, saved if changed),
   `listLaunchPoints` (app names); subscribe to `getPowerState`, `audio/getVolume`, `getForegroundAppInfo`,
   `registerRemoteKeyboard`.
3. If `getPowerState` is not supported (older webOS), "on" = an app is in the foreground, and the socket being open.
4. The pointer socket is opened on first use and reopened if it closed.
5. The main socket closes or a ping fails → reconnect with backoff (1, 2, 4, 8, 15, 30 s), `isOnFresh = false`.
6. A `register` error on a saved key: `"403…denied"` or a cancelled pairing → `Failed(NOT_PAIRED)`; anything else
   (for example `"400 prevent registering"` while the TV starts) → retry, keep the key.

## Security

- The key and MACs: encrypted `TokenStore`, never logged; logs mask addresses (`maskHost`).
- The certificate is accepted (L3). What a man-in-the-middle on the home Wi‑Fi could do is send keys to the TV it
  intercepts, which is the same exposure as port 3000 that LG itself offers. Written in PRIVACY_AND_SECURITY.
- Cleartext `ws://:3000` to local addresses is already allowed by the network security config (Samsung's port 8001).

## Testing

- `:protocol-lg` unit tests against `FakeLgTv`: messages, pairing paths, port fallback, reconnect with the key, keys
  and holds, text, apps, state updates, power off, the sleep timer's rule, Wake-on-LAN packet bytes.
- `:app`: integration test (pairing coordinator + repository + token store + session factory), discovery parsing,
  shortcut targets, screenshots of the type picker and LG pairing in EN and HE.
