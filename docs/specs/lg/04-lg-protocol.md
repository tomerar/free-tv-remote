# 4. LG protocol: what the app sends and expects

The background, sources and alternatives are in [../../research/lg-webos.md](../../research/lg-webos.md). This file is
the contract the code implements. Marks: **S** read in sources (several clients agree), **?** not confirmed,
**H** verified on hardware (added after the first run).

## Transport

| Item | Value | Mark |
| --- | --- | --- |
| Main socket | `wss://HOST:3001/`, else `ws://HOST:3000/` | S |
| Certificate | Self-signed, the same on every TV; accepted (decision L3) | S |
| Connect timeout per port | 3 s | — |
| Pings | every 10 s; a missed pong closes the socket (OkHttp) | S |

## Pairing and reconnect

Sent on open:

```json
{"id":"hello_0","type":"hello","payload":{}}
{"id":"register_0","type":"register","payload":{"forcePairing":false,"pairingType":"PROMPT","client-key":"<saved or omitted>","manifest":{…LgManifest…}}}
```

| Reply | Meaning | Mark |
| --- | --- | --- |
| `{"type":"response","id":"register_0","payload":{"pairingType":"PROMPT"}}` | The prompt is on the TV; keep waiting (up to 130 s when pairing, 10 s with a saved key). **H:** on the maintainer's TV the question disappeared by itself after about 12 s and the TV broke the connection | S, H |
| `{"type":"registered","id":"register_0","payload":{"client-key":"…"}}` | Accepted; save the key | S |
| `{"type":"error",…,"error":"403 …"}` | Denied (by the user, or the key was revoked) | S (wording **?**) |
| `{"type":"error",…,"error":"400 prevent registering…"}` | The TV is starting; retry | S |
| other `error` | Failed; retry | — |

## Requests (`{"id":"<n>","type":"request","uri":"ssap://…","payload":{…}}`)

| Use | URI | Payload | Mark |
| --- | --- | --- | --- |
| Model | `system/getSystemInfo` | — | S |
| MAC addresses | `com.webos.service.connectionmanager/getinfo` | — → `wiredInfo.macAddress`, `wifiInfo.macAddress` | S |
| App names | `com.webos.applicationManager/listLaunchPoints` | — → `launchPoints[].id/title` | S |
| Button socket | `com.webos.service.networkinput/getPointerInputSocket` | — → `socketPath` | S (form **?**) |
| Volume step | `audio/volumeUp`, `audio/volumeDown` | — | S |
| Turn off | `system/turnOff` | — (reply not awaited) | S |
| Open app | `system.launcher/launch` | `{"id":"<appId>"}` | S |
| Text | `com.webos.service.ime/insertText` | `{"text":"…","replace":0}` | S |
| Enter / Backspace | `com.webos.service.ime/sendEnterKey`, `…/deleteCharacters` | —, `{"count":1}` | S |

## Subscriptions (`"type":"subscribe"`; updates arrive with the same id)

| Use | URI | Fields read | Mark |
| --- | --- | --- | --- |
| Power | `com.webos.service.tvpower/power/getPowerState` | `state` (`Active`, `Active Standby`, `Suspend`, `Screen Off`, `Screen Saver`, `Power Off`), `processing` | S |
| Volume | `audio/getVolume` | `volume`, `muted` / `volumeStatus.volume`, `volumeStatus.muteStatus` | S |
| Current app | `com.webos.applicationManager/getForegroundAppInfo` | `appId` | S |
| Keyboard | `com.webos.service.ime/registerRemoteKeyboard` | `currentWidget.focus` | S (coverage **?**) |

Off = `state` in {`Active Standby`, `Suspend`, `Power Off`} or `processing` mentioning power off / standby / suspend.
Everything else is on.

## Buttons (the pointer socket)

Text frames `type:button\nname:<NAME>\n\n`. Mapping (`LgKeys`):

| Ours | LG | Mark |
| --- | --- | --- |
| D-pad, center | `UP` `DOWN` `LEFT` `RIGHT` `ENTER` | S |
| Back, Home | `BACK`, `HOME` | S |
| Mute | `MUTE` | S |
| Channel ± | `CHANNELUP`, `CHANNELDOWN` | S |
| Play, Pause, Stop, Rewind, FF | `PLAY` `PAUSE` `STOP` `REWIND` `FASTFORWARD` | S |
| Info, Guide | `INFO`, `GUIDE` | S |
| Menu, Settings | `MENU`, `QMENU` | ? which feels right |
| Input | `INPUT_HUB` | ? older TVs |
| Volume ± | SSAP `audio/volumeUp/Down` | S |
| Power | SSAP `system/turnOff`; Wake-on-LAN when not connected | S |
| Keyboard Enter / Del | IME `sendEnterKey` / `deleteCharacters` (Enter is the `ENTER` button when no text field is open) | S |
| Search, Next, Previous | none: disabled | — |

## App ids

| App | LG id | Mark |
| --- | --- | --- |
| Netflix | `netflix` | S |
| YouTube | `youtube.leanback.v4` | S |
| Disney+ | `com.disney.disneyplus-prod` | S |
| Prime Video | `amazon` | S |
| Apple TV | `com.apple.appletv` | S |
| Spotify | `spotify-beehive` | ? |
| Plex | `cdp-30` | ? |

## Wake-on-LAN

Magic packet (6 × `0xFF`, then the MAC 16 times) to `255.255.255.255:9`, three rounds 100 ms apart, to every known
MAC. Needs *Mobile TV On → Turn on via Wi‑Fi* (2025+: *Support → IP control settings → Wake on LAN*). **S**
