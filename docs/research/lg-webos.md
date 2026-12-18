# Research: LG webOS TVs over the home network

> Research only, December 2026. Nothing here is implemented or checked on hardware.
> Marks, as in the [Samsung protocol notes](../specs/samsung/04-samsung-protocol.md):
> **S** = read in source code or a primary issue thread, **R** = reported (README, forum, user comment),
> **?** = not confirmed; needs the P-0 probe on a real TV.
>
> Sources were read from the code of aiowebostv (Home Assistant's library), bscpylgtv, PyWebOSTV, lgtv2 (Node),
> LGWebOSRemote, the openHAB `lgwebos` binding, Home Assistant `webostv` and LG's Connect-SDK-Android-Core, in
> December 2026. Licences are in [section 9](#9-licensing).

## Decision in one paragraph

**Doable, and close to the Samsung work: the best next platform.** The protocol (SSAP) is JSON over one WebSocket,
plus a second WebSocket for buttons. OkHttp, our TLS helpers, SSDP and Wake-on-LAN cover all of it, and LG gives more
live status than Samsung (volume, mute, current app, power state, keyboard focus, all as push subscriptions). The main
risk is pairing: in 2026 LG started rejecting the copied "LG Remote App" signed manifest that almost every client used.
Clients now pair with an **unsigned** manifest, which suits a GPL app: we would ship only a manifest we wrote
ourselves. What is still open is whether unsigned pairing works on **old** TVs (webOS 1–4); it is confirmed on webOS 5
and 7. That is the first item of the P-0 probe. Estimate: about 1.2–1.5 times the Samsung module.

## 1. Transport

| Fact | Mark | Source |
| --- | --- | --- |
| Main channel: `ws://HOST:3000` (plain) or `wss://HOST:3001` (TLS), JSON text frames | S | aiowebostv `webos_client.py`, lgtv2 `index.js` |
| aiowebostv tries `wss` first, falls back to `ws` and remembers which worked: "Newer firmware may reject ws:// or leave its handshake hanging after power on, while older webOS versions only support ws://" | S | aiowebostv |
| Firmware from 2023 accepts only 3001; TVs from before 2018 have only 3000 | R | lgtv2 README, LG developer forum (June 2023) |
| webOS 26: port 3000 accepts TCP and then closes it | R | Home Assistant core #172703 |
| Certificate: a self-signed chain "LGE TV SSG" ← "LGE SSG Intermediate CA" ← "LG webOS TV Root CA". lgtv2 says **every webOS TV has the same certificate and key** | R | lgtv2 |
| Client handling: aiowebostv and bscpylgtv skip verification; lgtv2 optionally pins; Connect SDK trusts on first use | S | each project's code |
| The TV answers WebSocket pings, but slowly ("a busy TV can take over 3s"). aiowebostv uses a 10 s heartbeat; lgtv2 pings every 10 s and drops the socket after 5 s more, because "a TV going to standby does not always close the socket" | S | aiowebostv, lgtv2 |

**For us:**
- Reuse the `SamsungTls` approach: try 3001 with TLS, then 3000.
- A pin per TV is possible, but since every TV shares one key it only proves "an LG TV", not "this TV". Read the pin
  from the handshake, not the trust callback (the Samsung lesson).
- Unlike Samsung, keep OkHttp pings **on** (about 10 s) and reconnect on a missed pong.

## 2. Discovery and identification

| Fact | Mark | Source |
| --- | --- | --- |
| SSDP search target `urn:lge-com:service:webos-second-screen:1` | S | Home Assistant `manifest.json`, openHAB, Connect SDK |
| Host from `LOCATION`; identity from the UPnP `UDN`; label from `friendlyName`; also `modelName`, `manufacturer` | S | Home Assistant `config_flow.py` |
| `LOCATION` port and path, `SERVER` header, mDNS | ? | P-0 |
| The `hello` reply carries `deviceUUID` (Connect SDK forgets the key if it changes) | S | Connect SDK |
| `ssap://system/getSystemInfo` gives `modelName`; newer webOS answers it **before** registration | S | aiowebostv |
| webOS version from `com.webos.service.update/getCurrentSWInformation` needs a signed-only permission, so it fails with an unsigned pairing | S | aiowebostv PR #729 |

## 3. Pairing (the `register` handshake)

Order: open the socket → `hello` → optionally `getSystemInfo` → `register` → use the main and button sockets.

```json
{"id": "hello", "type": "hello", "payload": {}}
```

**What we would send: our own unsigned manifest.** The shape below follows bscpylgtv's `manifest-comp.json` and
aiowebostv's unsigned fallback. The permission names are taken from those clients. The `signed` block and the
`signatures` value used by other clients are LG's, copied from LG's app, and are deliberately left out.

```json
{"type": "register", "id": "register_0",
 "payload": {
   "forcePairing": false,
   "pairingType": "PROMPT",
   "client-key": null,
   "manifest": {
     "manifestVersion": 1,
     "appVersion": "1.0",
     "permissions": ["LAUNCH", "LAUNCH_WEBAPP", "APP_TO_APP", "CLOSE",
       "CONTROL_AUDIO", "CONTROL_DISPLAY", "CONTROL_INPUT_JOYSTICK",
       "CONTROL_INPUT_MEDIA_PLAYBACK", "CONTROL_INPUT_TV", "CONTROL_POWER", "CONTROL_TV_SCREEN",
       "READ_APP_STATUS", "READ_CURRENT_CHANNEL", "READ_INPUT_DEVICE_LIST", "READ_NETWORK_STATE",
       "READ_RUNNING_APPS", "READ_TV_CHANNEL_LIST", "WRITE_NOTIFICATION_TOAST", "READ_POWER_STATE",
       "READ_COUNTRY_INFO", "READ_INSTALLED_APPS", "READ_SETTINGS",
       "CONTROL_INPUT_TEXT", "CONTROL_MOUSE_AND_KEYBOARD"]
   }}}
```

`CONTROL_INPUT_TEXT` and `CONTROL_MOUSE_AND_KEYBOARD` **must** be in this outer list. Without them, newer firmware
pairs but then refuses the button socket and text with `401 insufficient permissions` (lgtv2 changelog 2.0.2,
LGTVCompanion #351). Which other permissions are needed is **?**; trim the list after P-0.

**Replies** (as modelled by aiowebostv's fake TV and handled in its `_check_registration`):

| Case | Frame |
| --- | --- |
| Prompt shown on the TV | `{"type":"response","id":"register_0","payload":{"pairingType":"PROMPT"}}`. Wait up to about 130 s: the TV cancels its prompt after 120 s |
| Accepted, or a known key | `{"type":"registered","id":"register_0","payload":{"client-key":"<32 hex>"}}` |
| Denied | `{"type":"error",…,"error":"403 User denied access"}` (fake TV; real wording **?**) |
| webOS 26 with LG's signed manifest | `"403 Pairing rejected: blacklisted certificate detected"`, immediately, with no prompt (S) |
| TV still starting | `"400 prevent registering your device with TV"`. On an already-paired key, treat it as temporary and keep the key |
| Nobody answers | an error after about 120 s; wording **?** |

**Keys:**
- Save the key per TV (our encrypted `TokenStore`) and send it as `client-key` on every connect. A known key gets
  `registered` without a prompt. Keep the saved key if the TV sends none.
- PIN pairing also exists (`pairingType` `PIN`, then `ssap://pairing/setPin {"pin":…}`), but PROMPT is the default
  everywhere. Which models show a PIN is **?**.
- Older models may need **LG Connect Apps** turned on in the network settings (Home Assistant and openHAB docs).

**The 2026 change in detail:**
- Firmware from about 43.00.92 / 43.21.x (the webOS 26 rollout, May–August 2026) blacklists the signed manifest.
- LGTVCompanion's maintainer (August 2026): "Removing the signed section from the manifest and including the required
  permissions in the generic (outer) permissions block seems to restore all necessary access."
- On an OLED48C25LB (webOS 7), unsigned pairing worked and lost only `READ_UPDATE_INFO` and `WRITE_SETTINGS`, which we
  do not need (aiowebostv PR #729).
- Still open: one OLED42C6 failed with `Client key not set` after the fix (Home Assistant #172703, September 2026).

## 4. Buttons: the pointer socket

Ask for it on the main socket:

```json
{"id": 7, "type": "request", "uri": "ssap://com.webos.service.networkinput/getPointerInputSocket", "payload": {}}
```

The reply's `socketPath` is a full WebSocket URL (probably `wss://…:3001/…` when the main socket uses TLS; exact form
**?**). Open a second WebSocket to it, with the same TLS handling. The TV sends nothing back on it.

Messages are **plain text** `key:value` lines ending with a blank line, not JSON:

```
type:button
name:HOME

```

Also `type:move` (`dx`, `dy`, `down`), `type:click` and `type:scroll` (`dx`, `dy`), for an optional touchpad.

**Button names** (aiowebostv `buttons.py`, openHAB README, lgtv2): `LEFT RIGHT UP DOWN ENTER BACK EXIT HOME MENU QMENU
INFO GUIDE LIST DASH INPUT_HUB MYAPPS RECENT VOLUMEUP VOLUMEDOWN MUTE CHANNELUP CHANNELDOWN PLAY PAUSE STOP REWIND
FASTFORWARD RECORD RED GREEN YELLOW BLUE 0–9 ASTERISK CC AD SAP TELETEXT ASPECT_RATIO AMAZON NETFLIX POWER` and more.

**There is no press/release.** Only `type:button` exists, so holding a key has to be repeated by us (about every
100–150 ms). Whether a long press (for example a long Back) is possible at all is **?**.

**Mapping from our `KeyCodes`:**

| Ours (Android code) | LG | Note |
| --- | --- | --- |
| D-pad up/down/left/right/center | `UP` `DOWN` `LEFT` `RIGHT` `ENTER` | button |
| Back, Home | `BACK`, `HOME` | |
| Volume up/down, mute | `VOLUMEUP` `VOLUMEDOWN` `MUTE`, or `ssap://audio/volumeUp` / `volumeDown` / `setMute` | SSAP preferred (it answers) |
| Channel up/down | `CHANNELUP` `CHANNELDOWN` | |
| Play, pause, stop, rewind, fast forward | `PLAY` `PAUSE` `STOP` `REWIND` `FASTFORWARD` | |
| Play/pause toggle | none; choose by playback state (`getForegroundAppInfo` `playState`, webOS 7+), else `PLAY` | ? |
| Next, previous, search | none known | unsupported |
| Info, guide | `INFO`, `GUIDE` | |
| Menu, settings | `MENU` or `QMENU` (quick settings) | ? which feels right |
| TV input | `INPUT_HUB`, or open `com.webos.app.inputpicker` | ? |
| Power | `ssap://system/turnOff` (off only) | never the `POWER` button: it toggles |
| Keyboard Enter, Delete | IME `sendEnterKey`, `deleteCharacters` | |

## 5. Other commands

Request envelope: `{"id": …, "type": "request", "uri": "ssap://…", "payload": {…}}`. Replies:
`{"type":"response","id":…,"payload":{"returnValue":true,…}}`. Errors: `{"type":"error","error":"404 no such service
or method"}` or `"401 insufficient permissions"`. Subscriptions use `"type":"subscribe"` and end with
`{"id":…,"type":"unsubscribe"}`.

| Feature | URI and payload | Mark |
| --- | --- | --- |
| Volume, read or subscribe | `audio/getVolume`. Newer: `{volumeStatus:{volume, muteStatus, soundOutput,…}}`; older: `{volume, muted}` | S |
| Volume, set or step | `audio/setVolume {"volume":10}`, `audio/volumeUp`, `audio/volumeDown`. Exact values only on TV speakers | S |
| Mute | `audio/setMute {"mute":true}` | S |
| Turn off | `system/turnOff`. Don't wait for the reply: it is unreliable while the TV shuts down | S |
| Power state | subscribe `com.webos.service.tvpower/power/getPowerState` → `state` `Active`, `Active Standby`, `Suspend`, `Screen Off`, `Screen Saver`, `Power Off`, plus `processing` (`Request Power Off`…). Older webOS lacks it: fall back to "an app is in the foreground" | S |
| Screen off / on | `com.webos.service.tvpower/power/turnOffScreen` / `turnOnScreen` | S |
| Current app | subscribe `com.webos.applicationManager/getForegroundAppInfo` → `appId` | S |
| Open app | `system.launcher/launch {"id":"netflix"}`; with content `{"id":"youtube.leanback.v4","params":{"contentTarget":"https://www.youtube.com/tv?v=ID"}}` | S |
| Open a URL in the browser | `system.launcher/open {"target":"https://…"}` | S |
| App list | `com.webos.applicationManager/listLaunchPoints` → `launchPoints[]` (id, title, icon) | S |
| Text | `com.webos.service.ime/insertText {"text":"abc","replace":0}`, `…/sendEnterKey`, `…/deleteCharacters {"count":n}` | S |
| Keyboard opened | subscribe `com.webos.service.ime/registerRemoteKeyboard` → `{currentWidget:{focus, contentType, hiddenText,…}}` | S in code; firmware coverage ? |
| Toast | `system.notifications/createToast {"message":"…"}` | S |
| Channels, inputs | `tv/channelUp`, `tv/getCurrentChannel`, `tv/getExternalInputList`, `tv/switchInput {"inputId":…}` | S |
| MAC addresses | `com.webos.service.connectionmanager/getinfo` → `wiredInfo.macAddress`, `wifiInfo.macAddress` | S |

**App ids** (read `listLaunchPoints` on the TV rather than trusting this list): `netflix`, `amazon` (Prime Video),
`com.disney.disneyplus-prod`, `youtube.leanback.v4`, `com.apple.appletv`, `com.webos.app.browser`,
`com.webos.app.livetv`, `com.webos.app.hdmi1`–`hdmi4`, `com.webos.app.inputpicker`, `com.webos.app.home`, `airplay`.
Our shortcuts would need an `lgAppId` next to `samsungAppId`.

## 6. Turning the TV on

- **Wake-on-LAN only.** The setting:
  - 2017+: *Settings → General → Mobile TV On → Turn On Via Wi‑Fi*.
  - 2025+: *Settings → Support → IP control settings → Wake on LAN*.
- Needs webOS 3.0 or newer. aiowebostv sends three rounds 100 ms apart to `255.255.255.255:9`, because a TV in deep
  standby or a dozing access point can miss one packet.
- Send to **both** MAC addresses (wired and Wi‑Fi); the TV reacts only on the one it uses. The TV reports both after
  pairing, so the user types nothing. (They are stored on the phone only, never logged or committed.)
- Measured on a webOS 6 OLED (lgtv2): after `turnOff` the socket closes after about 4 s and port 3001 about 10 s
  later; after a wake the TV answers within about 2 s.

## 7. Status card

| Field | LG source |
| --- | --- |
| On / off, fresh | `getPowerState` subscription; `processing` containing power off, active standby or suspend counts as off |
| Volume, mute | `getVolume` subscription. Maximum not reported (assume 100, **?**); an ARC soundbar reports `-1`: show "external" |
| Current app and its name | `getForegroundAppInfo` + titles from `listLaunchPoints` |
| Text field active | `registerRemoteKeyboard` focus |
| Model | `getSystemInfo.modelName` or SSDP `modelName` |

## 8. Pitfalls

1. **Pairing differs between firmware versions** (section 3). Clear messages are needed: "Pair again", "Turn on LG
   Connect Apps".
2. **Errors while the TV is starting** are temporary on a paired TV. Don't delete the key.
3. **Hanging handshakes** right after power on: short connect timeout (aiowebostv 2 s, lgtv2 10 s), retry, and fall
   back between ports. bscpylgtv retries 9 × 200 ms on webOS 25.
4. **Half-open sockets in standby:** pings, and reconnect on a missed pong.
5. **Volume through ARC/eARC:** exact volume is meaningless.
6. **Old webOS (1–2):** no power state, no MAC, port 3000 only. Home Assistant supports webOS 2+. Wake-on-LAN needs 3+.
7. **Same network:** SSDP and Wake-on-LAN need phone and TV on the same subnet (the Samsung lesson).
8. **Several clients:** each gets its own key; whether they can be connected at once is **?**.
9. **LG ThinQ** is not needed; it pairs separately.
10. **Breaking changes come unannounced.** Watch aiowebostv, lgtv2 and LGTVCompanion releases.

## 9. Licensing

| Project | Licence | For us |
| --- | --- | --- |
| aiowebostv, Home Assistant, Connect-SDK-Android-Core | Apache-2.0 | Read freely. aiowebostv's fake TV is a good model for our test TV |
| bscpylgtv, PyWebOSTV, lgtv2, LGWebOSRemote | MIT | Read freely |
| openHAB `lgwebos` | EPL-2.0 | **Read only**; not GPL-compatible, copy nothing |

- Same approach as Samsung ([D36](../../DECISIONS.md)): read sources for protocol facts, write an independent client,
  record it in DECISIONS and credit the projects.
- **Don't ship LG's `signed` block or `signatures` value.** They are LG's, copied from LG's app, and webOS 26 blacklists
  them anyway.
- SSAP has no public specification. LG's only position found: "only Connect SDK supports connecting external devices"
  (developer forum, June 2023). No LG terms forbidding local interoperability clients were found (**?**, not legal
  advice). Use "LG" only to say what the app works with; no LG logos.

## 10. If we build it

**Module `:protocol-lg`**, mirroring `:protocol-samsung`:

| Part | Role |
| --- | --- |
| `LgTls` | trust-all with an optional pin read per handshake |
| `LgMessages` | build and parse SSAP JSON, ids, request / response / subscribe, error mapping |
| `LgManifest` | our unsigned manifest |
| `LgPairing` | hello → (getSystemInfo) → register → prompt / registered / error → key |
| `LgChannel` | main socket, id matching, subscriptions, pings, 3001 → 3000 fallback |
| `LgInputSocket` | text-frame buttons, repeats for held keys |
| `LgKeys` | our key codes → button name or SSAP call |
| `LgRemote : TvRemote` | puts it together |
| SSDP, Wake-on-LAN | reuse ours, with the LG search target and both MACs |

- `TvPlatform.LG_WEBOS`; capabilities `text = true`, `textRequestSignal = true`, `appLaunch = true`, unsupported keys
  next, previous, search (and play/pause until P-0).
- **The sleep timer is safer than on Android TV:** `turnOff` only turns off, and the fresh power state is pushed, so
  the "never turn an off TV on" rule is easy to keep.
- **Estimate:** about 1.5–2k lines with tests (Samsung was about 1.5k): 6–9 working days, plus 1–2 days of P-0 and
  fixes after it.
- **Testable with a fake TV** (MockWebServer, like `FakeSamsungTv`): message building and parsing, id matching, every
  registration path (prompt, registered, denied, blacklisted, starting, timeout), 3001 → 3000 fallback, subscriptions,
  both volume shapes, power-state reading, the button socket format, reconnect on a missed pong, key storage, text
  sequencing, the Wake-on-LAN packet.
- **Needs a TV:** which manifest is accepted, permission coverage, the `socketPath` form, button names per model,
  holding keys, Wake-on-LAN over Wi‑Fi or cable, standby and Quick Start behaviour, prompt wording and timeout.

## 11. P-0 probe: what to run on a real LG TV

A debug-only lab screen, as for Samsung. Results go back into this document with **H** marks. Keys, MAC and IP
addresses stay out of the repository.

1. Record the model, year, webOS and firmware version (*Settings → Support → TV information*). SSDP for
   `urn:lge-com:service:webos-second-screen:1`: `LOCATION`, `SERVER`, `modelName`, UDN. Anything on mDNS?
2. Ports: does `ws://:3000` connect, reset or hang? Does `wss://:3001` connect? Record the certificate subject,
   issuer and SHA-256; is it the same after a TV restart?
3. Send `hello` and log the reply. Does `getSystemInfo` answer before registration?
4. **Register with our unsigned manifest.** Record the prompt text, the `registered` key length, the wording on deny,
   and what happens when nobody answers (wait over 120 s).
5. Reconnect with the key: no prompt? The same key back? Still works after a TV restart?
6. Only if step 4 fails on an old TV: note it. We do not ship LG's signed manifest; record the TV as unsupported.
7. `getPointerInputSocket`: log `socketPath`, open it, send each mapped button and note what the TV does; repeat UP and
   VOLUMEUP every 100 ms; is any long-press effect possible?
8. SSAP volume up, down, set, mute and the `getVolume` payload, on TV speakers (and ARC if available).
9. Open YouTube search: `registerRemoteKeyboard` events, `insertText` in Hebrew and English, `deleteCharacters`,
   `sendEnterKey`.
10. `listLaunchPoints`: record the Netflix, YouTube, Prime and Disney+ ids; open each; YouTube with `contentTarget`.
11. Subscribe to `getPowerState` and `getForegroundAppInfo`, then `system/turnOff`: record the updates and when the
    socket closes.
12. `connectionmanager/getinfo`; with the TV off (Quick Start on and off; Wi‑Fi and cable), send Wake-on-LAN: does it
    wake, and how long until 3001 answers? Note the menu path of the setting on this model.
13. Standby with the socket open: closed, half-open, or still answering? Does connecting in standby wake the screen?
14. A second client at the same time (LG ThinQ or another phone): are both kept?
15. Leave it idle for 10 minutes: does the TV close the socket? Log the close code and reason.

## Sources

- aiowebostv (Apache-2.0): https://github.com/home-assistant-libs/aiowebostv (`webos_client.py`, `handshake.py`,
  `endpoints.py`, `buttons.py`, `tests/conftest.py`), PR #729: https://github.com/home-assistant-libs/aiowebostv/pull/729
- Home Assistant webostv: https://github.com/home-assistant/core/tree/dev/homeassistant/components/webostv,
  docs https://www.home-assistant.io/integrations/webostv
- Home Assistant issue, webOS 26 pairing: https://github.com/home-assistant/core/issues/172703
- LGTVCompanion issue #351, firmware 43.00.92+: https://github.com/JPersson77/LGTVCompanion/issues/351
- lgtv2 (MIT): https://github.com/hobbyquaker/lgtv2
- bscpylgtv (MIT): https://github.com/chros73/bscpylgtv
- PyWebOSTV (MIT): https://github.com/supersaiyanmode/PyWebOSTV
- LGWebOSRemote (MIT): https://github.com/klattimer/LGWebOSRemote
- openHAB lgwebos (EPL-2.0, read only): https://github.com/openhab/openhab-addons/tree/main/bundles/org.openhab.binding.lgwebos
- Connect-SDK-Android-Core (Apache-2.0): https://github.com/ConnectSDK/Connect-SDK-Android-Core
- LG developer forum, June 2023: https://forum.webostv.developer.lge.com/t/connecting-mobile-apps-to-lg-webos-tv/3082
- LG IP Control (TCP 9761, off by default; a fallback idea only): https://github.com/wessouza/lgtv-ip-control
