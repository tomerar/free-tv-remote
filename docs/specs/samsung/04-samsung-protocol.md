# 4. Samsung protocol notes

Sources read for this draft: the `samsungtvws` Python library (xchwarze/samsung-tv-ws-api, LGPL-3.0:
`connection.py`, `remote.py`, `rest.py`, README), Home Assistant's `samsungtv` integration (`bridge.py`, docs page),
Samsung's developer "Debugging" page. **No code is copied**; these are used as documentation only and the client
is written independently (DECISIONS entry in P-1).

Legend: **S** = verified in a source, **H** = verified on the maintainer's TV (filled in P-0), **?** = unverified.

## 4.0 The test TV

The owner's TV: **UE65RU7100UXMI** (65", RU7100, 2019 model year; the 5th character of the model code is `R`, not
`H`/`J`, so it is in the WebSocket range), software T-MSLDEUC-1510.0. Wired and Wi-Fi MAC addresses are known to the
owner (needed only for Wake-on-LAN; not written into the repository).

## 4.0.1 P-0 results on the test TV (17 Dec 2026)

| Question (4.7) | Result |
| --- | --- |
| Model / Tizen / device info | **H**: `modelName` UE65RU7100UXMI, `model` 19_MUSEL_UHD_BASIC, Tizen, API `version` 2.0.25; reports `PowerState: "on"`, `TokenAuthSupport: "true"`, `FrameTVSupport: "false"`, `ImeSyncedSupport: "true"`, `remote_touchPad`/`remote_fourDirections` available |
| Port 8001 (plain) | **H**: refused at once with `ms.channel.unauthorized` (token-auth TV) → the app uses 8002 only |
| Port 8002 + token | **H**: first connect shows Allow on the TV, then `ms.channel.connect` with an 8-character token; reconnecting with it connects in ~0.2 s with no prompt and returns the same token |
| Keys | **H**: HOME, LEFT, VOLDOWN taps and VOLUP press/release were sent while connected; the owner confirmed the TV reacted |
| App launch | **H**: Netflix id `3201907018807` → `ed.apps.launch` answered `data: 200` |
| Discovery | **H**: SSDP answers for `urn:dial-multiscreen-org:service:dial:1` (location `:7678/nservice/`) and `urn:schemas-upnp-org:device:MediaRenderer:1` (`:9197/dmr`), `SERVER: Samsung-Linux/4.1, UPnP/1.0, Samsung_UPnP_SDK/1.0`. **No answer** for `urn:samsung.com:device:RemoteControlReceiver:1`. Identify by the SERVER header |
| Same network required | **H**: the phone on another Wi-Fi (different subnet) got `ERR_ADDRESS_UNREACHABLE`, even in Chrome; on the TV's Wi-Fi everything worked. The app must say "same Wi-Fi" clearly |
| TLS certificate stability | **?** The first probe read the pin from the trust callback, which TLS session resumption skips (`null` on reconnects). Fixed: the pin is now read from each handshake. To re-test, including after a TV restart |
| Channel closed by itself ~12 s after one connect | **?** Close reason was not logged; suspected OkHttp WebSocket pings the TV does not answer. Probe now logs the reason and sends no pings. To re-test |
| Text input, installed-app list, YouTube/Prime/Disney+ ids, standby behaviour | not tested yet |

## 4.1 Model coverage

| Fact | Status |
| --- | --- |
| Tizen TVs 2016+ use the WebSocket remote API | S (library README, HA docs) |
| H (2014) and part of J (2015) series need an encrypted PIN protocol | S |
| C/D/E/F (before 2014) use a legacy protocol on port 55000 | S |
| Model letter rule: 5th character of the model code `H`/`J` → encrypted; `K` may need it | S (HA `bridge.py`) |

## 4.2 Connection and pairing

| Fact | Status |
| --- | --- |
| URL `ws[s]://HOST:PORT/api/v2/channels/samsung.remote.control?name=<encoded name>[&token=<token>]` | S (`connection.py`) |
| Port 8001 = plain `ws`, port 8002 = `wss` (TLS); the token is sent only on 8002 | S |
| The library disables certificate verification on 8002 | S; whether the cert is self-signed and stable: ? (P-0) |
| The `name` parameter is encoded by a helper (believed base64 of the client name) | ? (helper not read; P-0) |
| First connection: the TV shows a prompt; on accept the first event `ms.channel.connect` carries `data.token` | S |
| Denied → event `ms.channel.unauthorized`; the socket may also just close | S |
| Some TVs ask on every connection unless "Access Notification: First time only" is set | S (README) |
| Connections across subnets/VLANs are refused by the TV | S |

## 4.3 Messages (client → TV)

| Purpose | Shape | Status |
| --- | --- | --- |
| Key tap | `{"method":"ms.remote.control","params":{"Cmd":"Click","DataOfCmd":"KEY_VOLUP","Option":"false","TypeOfRemote":"SendRemoteKey"}}` | S (params); outer envelope ? (command.py not read) |
| Key hold | `Cmd":"Press"` … later `"Release"` | S |
| Text | `TypeOfRemote:"SendInputString"`, `Cmd`=base64(UTF-8), `DataOfCmd:"base64"`; some TVs need a broadcast `custom.remote.textReceived` first; `SendInputEnd` to finish | S |
| Launch app | `ms.channel.emit` with `{"event":"ed.apps.launch","to":"host","data":{"action_type":"DEEP_LINK"\|"NATIVE_LAUNCH","appId":…,"metaTag":…}}` | S |
| List installed apps | `ms.channel.emit` `ed.installedApp.get` (not on all TVs) | S |
| Power | `KEY_POWER` click (toggle). Frame TVs: long press toggles Art mode; HA sends 40 presses + release | S |

## 4.4 REST (port 8001 http / 8002 https)

| Fact | Status |
| --- | --- |
| `GET /api/v2/` returns device info (name, model…) | S |
| `device.PowerState == "on"` exists on some models; HA prefers it because opening a socket can wake some TVs | S |
| `GET/POST/DELETE /api/v2/applications/<id>` status/run/close | S |

## 4.5 Discovery, power on

| Fact | Status |
| --- | --- |
| Discovery by SSDP/UPnP (service type to confirm) | ? (HA manifest not read; P-0) |
| Power on only by Wake-on-LAN, needs the TV setting and the MAC address | S |

## 4.6 Key map (draft, to verify in P-0)

| Remote key | Android TV keycode | Samsung |
| --- | --- | --- |
| Power | 26 | KEY_POWER |
| Up / Down / Left / Right / OK | 19 / 20 / 21 / 22 / 23 | KEY_UP / KEY_DOWN / KEY_LEFT / KEY_RIGHT / KEY_ENTER |
| Back / Home | 4 / 3 | KEY_RETURN / KEY_HOME |
| Menu / TV settings | 82 / 176 | KEY_MENU / KEY_TOOLS (?) |
| Volume + / − / Mute | 24 / 25 / 164 | KEY_VOLUP / KEY_VOLDOWN / KEY_MUTE |
| Channel + / − | 166 / 167 | KEY_CHUP / KEY_CHDOWN |
| Play-pause / Info / Guide / Input | 85 / 165 / 172 / 178 | KEY_PLAY_BACK (?) / KEY_INFO / KEY_GUIDE / KEY_SOURCE |

## 4.7 What P-0 must answer on the real TV

1. Model code and year; Tizen version; does `/api/v2/` report `PowerState`, `TokenAuthSupport`, `FrameTVSupport`?
2. Does 8002 + token work; is the token stable across app restarts and TV restarts?
3. Is the TLS certificate the same across TV restarts (can we pin it)?
4. Every key in 4.6; hold repeat for volume and arrows.
5. Text into YouTube search; do we get an IME event when a field opens?
6. Netflix / YouTube / Disney+ / Prime app ids launch.
7. SSDP: what search target answers; does mDNS show anything?
8. What happens when the TV is in standby: socket refused, accepted, or wakes the TV?
