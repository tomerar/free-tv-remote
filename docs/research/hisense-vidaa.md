# Research: Hisense VIDAA TVs over the home network

> Research only, December 2026. Nothing here is implemented or checked on hardware.
> Marks, as in the [Samsung protocol notes](../specs/samsung/04-samsung-protocol.md):
> **S** = read in a source (code or documentation), **H** = needs a real TV (the P-0 probe below),
> **?** = uncertain or seen in one source only.
>
> This document deliberately does **not** reproduce the certificate, key material or keystore passwords that some
> sources publish. They belong to Hisense; see [Licensing](#7-licensing-and-the-certificate-problem).

## Decision in one paragraph

**Not now; revisit only with a Hisense TV on hand.** The VIDAA protocol (MQTT on the TV) is well documented, and an
independent Kotlin implementation is legally fine, as it was for Samsung. The blocker is the **client certificate**:
VIDAA firmware from about 2021 (VIDAA U5/U6 and later) requires a client certificate that exists only inside Hisense's
own phone app (RemoteNOW / VIDAA). Every working open-source project gets it by extracting it from that app, and none
of them ship it. We cannot ship it either. Without it we can reach only **older** VIDAA TVs. The first, decisive P-0 step
is therefore: *does this TV accept a TLS connection without a client certificate?*

## 1. Transport

- An **MQTT 3.1.1 broker runs on the TV**, TCP port **36669** (mosquitto on early sets). **S**
- **Fixed login:** user name `hisenseservice` with a fixed, public service password, the same across the ecosystem. **S**
- **TLS:**
  - Older firmware: plain, or optional TLS with a self-signed certificate. **S**
  - Newer firmware: TLS required, self-signed server certificate, no host-name check. **S**
- **Client certificate (the hard part):** from about 2021 (VIDAA U5–U7 and later) the TV requires **mutual TLS**. **S**
  - The certificate and key are inside the official Android app as a PKCS#12 keystore.
  - Subject `CN=VidaaAppAndroidV01`, issued by a private root `CN=RemoteCA`, which also signs the TV's own certificate.
  - It is **one shared certificate for every installation of the app**, so a firmware update can revoke or rotate it,
    and the community reports exactly that happening (section 6).
- **Rolling credentials (newest firmware, about 2024+) ?:**
  - On top of mutual TLS, the MQTT user name and password become a time-based hash of a device id, a salt inside the
    app's native library and a brand string (`his`).
  - The TV rejects them if its clock is wrong.
  - The tier is read from the UPnP description: `transport_protocol` ≥ about 3290 is "modern", 3000–3285 "middle",
    below that the fixed login.
  - This comes from reverse engineering of a native library, and the analysis itself marks parts as inferred.
- **Security context:** a 2026 advisory reports that on affected firmware the broker accepts the public default
  login and the 4-digit PIN has no rate limit (VulnCheck and Rapid7, CVE-2026-123998; **not checked further**). It
  explains why VIDAA pairing is weak; it is not something to use.

## 2. Discovery

Three methods, all seen in pyvidaa's `discovery.py` **S**:

1. **SSDP** M-SEARCH to 239.255.255.250:1900, ST `urn:schemas-upnp-org:device:MediaRenderer:1`. Hisense TVs also announce
   AirPlay over mDNS (`_airplay._tcp`) with a Hisense manufacturer or a `vidaa` name.
2. **UPnP description** at `http://IP:38400/MediaServer/rendererdevicedesc.xml` (fallback port 18400). This is the useful
   one:
   - `friendlyName`, `modelName`, and the Ethernet and Wi‑Fi MAC addresses (for Wake-on-LAN).
   - A `modelDescription` key=value text with `transport_protocol=` (the auth tier) and `vidaa_support=`.
3. A Hisense **UDP broadcast** on port 36671 with small JSON probes (`{"request":"discover"}`).

So the app can tell "this is a VIDAA TV, of this tier" **before** touching MQTT and without any certificate. That
alone allows an honest message on unsupported TVs.

## 3. Pairing

The flow, from pyvidaa `client.py` and `topics.py` **S**:

1. Connect MQTT over TLS (with the client certificate on modern firmware).
2. Subscribe to the response topics. Subscribe to them one by one: the wildcard `/remoteapp/#` is refused on some sets.
3. Publish to `/remoteapp/tv/ui_service/{client_id}/actions/vidaa_app_connect`:
   `{"app_version":2,"connect_result":0,"device_type":"Mobile App"}`. The TV shows a **4-digit PIN**.
   An already-authorised client gets `{"connect_result":1}` and no PIN.
4. The TV publishes to `/remoteapp/mobile/{client_id}/ui_service/data/authentication` when the PIN is on screen.
5. Send the PIN to `/remoteapp/tv/ui_service/{client_id}/actions/authenticationcode` as `{"authNum": 1234}`.
   pyvidaa says it **must be a number**; older libraries send a string. Model dependent, **H**.
6. Accepted: `{"result":1}`. Then ask for a token at `/remoteapp/tv/platform_service/{client_id}/data/gettoken`
   (`{"refreshtoken":""}`) and close the dialog with `.../actions/authenticationcodeclose`.
7. The token arrives on `/remoteapp/mobile/{client_id}/platform_service/data/tokenissuance`:
   `{"accesstoken", "accesstoken_duration_day", "refreshtoken", "refreshtoken_duration_day", …}`.

Tokens:

- Access tokens last about 7–30 days, refresh tokens about 30–365 days, as reported by the TV. **S**
- The **access token becomes the MQTT password** on later connections. When it expires, connect with the refresh token
  and call `gettoken` with it. **S**
- Fixed-login firmware issues **no token**: accepting the PIN authorises the `client_id` itself. **S**

The `client_id` appears in every topic and must be **stable and our own**. Two clients with the same id knock each
other off (disconnect code 7). On rolling-credential firmware the id has a fixed generated form the TV recomputes. **S**

## 4. Topics and messages

Commands go to `/remoteapp/tv/{service}/{client_id}/actions/{action}` (services `remote_service`, `ui_service`,
`platform_service`). Replies come on `/remoteapp/mobile/{client_id}/{service}/data/{type}`, broadcasts under
`/remoteapp/mobile/broadcast/…`. **S**

| Feature | Topic (service / action) | Payload | Source |
| --- | --- | --- | --- |
| Key | `remote_service` / `sendkey` | raw text, for example `KEY_VOLUMEUP` (not JSON) | mqtt-hisensetv, hisensetv, pyvidaa |
| Volume, read | `platform_service` / `getvolume` | empty | pyvidaa |
| Volume, set | `platform_service` / `changevolume` | `"50"` (0–100, as text) | pyvidaa |
| Inputs list | `ui_service` / `sourcelist` | empty; reply on `…/ui_service/data/sourcelist` | pyvidaa |
| Change input | `ui_service` / `changesource` | `{"sourceid":"3"}` | pyvidaa |
| Apps list | `ui_service` / `applist` | empty; reply on `…/ui_service/data/applist` | pyvidaa |
| Open app | `ui_service` / `launchapp` | `{"name":"Netflix","urlType":37,"storeType":0,"url":"netflix"}` (older), or the full entry from `applist` | mqtt-hisensetv, hisensetv |
| TV state | `ui_service` / `gettvstate` | empty; **not answered on some firmware**, state only by broadcast | pyvidaa |
| Text | `platform_service` / `txtinputdata` **and** `bwsinputdata` | `{"text":"The Matrix","action":"insert"}` | stevene1919/vidaa (one source) |

Broadcasts worth subscribing to **S**:

- `/remoteapp/mobile/broadcast/ui_service/state`: **retained**, so a new subscriber gets the current state at once.
- `/remoteapp/mobile/broadcast/platform_service/actions/volumechange`.
- `…/ui_service/data/hotelmodechange`: in hotel mode the TV silently ignores commands.
- `…/platform_service/actions/tvsleep`: standby, not sent by every model.

**Power state** (`statetype` values seen live) **S**:

| Value | Meaning |
| --- | --- |
| `fake_sleep_0` | standby (off) |
| `fake_sleep_1` | **waking up**, then `remote_launcher` |
| `livetv`, `sourceswitch`, `remote_launcher`, `remote_setting` | on |

Match `fake_sleep_0` exactly. `fake_sleep_1` means the TV is **coming on**. That matters for the sleep timer's rule
that it never turns an off TV on.

**Keys** (`sendkey`) **S**: `KEY_POWER`, `KEY_UP/DOWN/LEFT/RIGHT`, `KEY_OK`, `KEY_RETURNS` (Back, with an S; some
sources show `KEY_RETURN` or `KEY_BACK`, **H**), `KEY_HOME`, `KEY_MENU`, `KEY_EXIT`, `KEY_VOLUMEUP/VOLUMEDOWN`,
`KEY_MUTE`, `KEY_CHANNELUP/CHANNELDOWN`, `KEY_0`–`KEY_9`, `KEY_PLAY/PAUSE/STOP/FORWARDS/BACK` (BACK = rewind),
`KEY_RED/GREEN/YELLOW/BLUE`, `KEY_INFO`, `KEY_SUBTITLE`.

Input ids are per model (one source lists 0 = TV, 3–6 = HDMI 1–4, another TV differed), so always read `sourcelist`.

**Turning on** **S**:

- **Wake-on-LAN** (magic packet to port 9 or 7) needs the TV's Wake on LAN / Wake on Wireless Network setting.
- In the shallow "Fast Power On" standby the network ignores Wake-on-LAN. The TV is woken by `KEY_POWER` over the
  still-open MQTT connection. Wake-on-LAN works only after about 15–20 minutes of deep sleep.
- Deep sleep **wipes the tokens held in memory**, so a cold TV refuses saved credentials (code 4) and must be paired
  again. That would be a real annoyance for users.

## 5. What maps to our features

| Our feature | VIDAA | Confidence |
| --- | --- | --- |
| Keys, D-pad, OK, Back, Home, Menu, numbers, colours | `sendkey` | S |
| Volume and mute | keys; `changevolume` / `getvolume` for exact values | S |
| Channels | `KEY_CHANNELUP/DOWN` | S |
| Playback | `KEY_PLAY/PAUSE/STOP/FORWARDS/BACK` | S |
| Text | `txtinputdata` + `bwsinputdata` | S in one source; which firmware honours it **?** |
| "The TV wants text" signal | none seen | **?**, so `Capabilities.textRequestSignal = false` |
| Open apps | `launchapp`; ids vary by model and region, read `applist` | S |
| Turn off | `KEY_POWER` is a toggle: read the state first | S |
| Turn on | Wake-on-LAN, or `KEY_POWER` over a live connection in fast standby | S, with the caveats above |
| Status card (on/off, app or input, volume) | retained `state` broadcast + `volumechange` | S |
| Sleep timer | our own, as for Samsung; it needs reliable on/off state, which the `state` broadcast gives | S for state |

It fits the `TvRemote` shape: a `TvPlatform.HISENSE` value and a `:protocol-hisense` module.

## 6. Firmware variety and breakage history

- **Works (reported):** early sets with the fixed login (65P7/75P7, "VIDAA U 2.5"); H43B7320; A71-series with an
  extracted client certificate. **S**
- **Broke:** around Dec 2023–2024 Hisense changed the broker and locked older clients out ("Identifier rejected" on a
  55U7KQ; a 65U7HQ refusing the broker). Users point to a VIDAA 6 → 7 boundary and a move from the fixed password to
  rolling credentials with new certificates. Firmware downgrades mostly failed. Newer projects (pyvidaa, stevene1919)
  later re-cracked it. **S** (Home Assistant forum)
- **System by region:**
  - US 2025: U7/U8/U9 on Google TV, U6 on Fire TV, some Roku TV.
  - Europe (U8Q, U7Q Pro) and Australia: VIDAA.
  - **Israel:** retail listings show VIDAA (A69 line on VIDAA U6 to U8.5). No Google TV Hisense was found in Israeli
    retail, and Hisense Israel promotes VIDAA. **S**, retail pages
  - Hisense Google TV models already work with this app through the Android TV support.
- **Other brands on VIDAA:** Toshiba (VIDAA editions), Loewe, some Philips, Sharp, JVC, Beko and RCA models use the same
  broker. The brand string changes the rolling-credential hash. **S** (stevene1919, pyvidaa)

## 7. Licensing and the certificate problem

- **Reference code licences:** mqtt-hisensetv (MIT), hisensetv (permissive, licence file not checked), sehaas and
  clockbrain ha_hisense_tv (MIT), pyvidaa / ha_vidaatv (MIT), stevene1919/vidaa (MIT), tiagofreire-pt (GPL-3.0). All
  are fine to read.
- **An independent implementation is fine**, as for Samsung ([D36](../../DECISIONS.md)): read sources as documentation,
  copy no code. Topic names and key names are facts.
- **The certificate is not ours:**
  - It and its keystore passwords are Hisense's material, taken from their app. **Every** project refuses to ship it.
  - Putting it in a GPL-3.0, F-Droid app is not acceptable: we cannot license it, it is covered by Hisense's app terms,
    F-Droid does not accept non-free blobs, and Hisense can revoke the one shared certificate at any time.
  - The only remaining options are poor:
    - support **only** older TVs that need no certificate (a shrinking group); or
    - ask users to **supply their own extracted certificate** (what pyvidaa and stevene1919 do). That is technically clean
      for us, but a bad experience and it steers users against the app's terms. **Not recommended.**

## 8. If we build it: shape and effort

- **Module:** `:protocol-hisense` implementing `TvRemote`, mirroring `:protocol-samsung`.
- **MQTT client:**

  | Option | Licence | Size | Verdict |
  | --- | --- | --- | --- |
  | Eclipse Paho `mqttv3` 1.2.5 | EPL-1.0 / EDL-1.0 | ~240 KB, pure JVM | **Recommended**; old (2020) but stable, F-Droid friendly |
  | HiveMQ MQTT client 1.3.3 | Apache-2.0 | ~1.2 MB plus Netty and RxJava | Too heavy for a few topics |
  | Our own MQTT 3.1.1 | — | small | Possible (a handful of packet types), not worth it |

  TLS with a self-signed server certificate (and, if ever, a user-supplied client certificate) uses standard
  `javax.net.ssl`.
- **Testable without a TV** (with an embedded broker such as Moquette, like `FakeSamsungTv`): topic building, key
  mapping, JSON payloads, `statetype` parsing (including the `fake_sleep_0` / `fake_sleep_1` trap), the PIN flow, token
  storage and refresh, UPnP description parsing, the Wake-on-LAN packet.
- **Needs a TV:** everything that depends on the auth tier and the certificate.
- **Effort, if the TV needs no client certificate:** similar to Samsung (a module, a PIN pairing screen, a type on the
  picker). If it needs one: stop.

## 9. P-0 probe: what to run on a real Hisense VIDAA TV

As with Samsung: a debug-only lab screen, run by the maintainer, results recorded here with **H** marks.

1. Read the UPnP description (port 38400, then 18400). Record `modelName`, `transport_protocol`, `vidaa_support`.
   This gives the tier before anything else. (MAC addresses stay out of the repo.)
2. SSDP M-SEARCH (MediaRenderer) and UDP 36671: does it answer, and with what?
3. **Connect to 36669 without a client certificate.** Does the TLS handshake succeed, or fail for a missing client
   certificate? **This single result decides go or no-go for this TV.**
4. If it connects: fixed login, subscribe to the `state` broadcast, publish `vidaa_app_connect`, type the PIN from the
   screen, send `authenticationcode` (number first, text if refused), expect `{"result":1}`, then send `KEY_VOLUMEUP`.
5. Is `gettvstate` answered, or only the broadcast? Is the state retained?
6. Every key in section 4; volume read and set; `sourcelist`; `applist` and real ids for Netflix, YouTube, Disney+,
   Prime; `launchapp`.
7. Text: send `txtinputdata` + `bwsinputdata` with a YouTube search box open. Does the text appear?
8. Power: `KEY_POWER` off; Wake-on-LAN at once (expect nothing) and after 20 minutes; reconnect after standby: does the
   token survive?
9. Tokens: record the lifetimes; reconnect with the saved access token; refresh with `gettoken`.
10. If a certificate is required: record the model and firmware as **not supported** and stop.

## Sources

- Krazy998/mqtt-hisensetv (MIT): https://github.com/Krazy998/mqtt-hisensetv
- newAM/hisensetv: https://github.com/newAM/hisensetv
- sehaas/ha_hisense_tv (MIT): https://github.com/sehaas/ha_hisense_tv; clockbrain fork: https://github.com/clockbrain/ha_hisense_tv
- d3nd3/Hisense-mqtt-keyfiles: https://github.com/d3nd3/Hisense-mqtt-keyfiles
- warrenrees/myhisense-tv (pyvidaa, MIT), protocol analysis: https://github.com/warrenrees/myhisense-tv,
  https://raw.githubusercontent.com/warrenrees/myhisense-tv/master/VIDAA_PROTOCOL_ANALYSIS.md
- pyvidaa on PyPI (`client.py`, `topics.py`, `protocol.py`, `discovery.py`, `credentials.py`, `wol.py`): https://pypi.org/project/pyvidaa/
- warrenrees/ha_vidaatv (MIT): https://github.com/warrenrees/ha_vidaatv
- stevene1919/vidaa (MIT): https://github.com/stevene1919/vidaa
- tiagofreire-pt/Home_Assistant_Hisense_TV (GPL-3.0): https://github.com/tiagofreire-pt/Home_Assistant_Hisense_TV
- Home Assistant forum, lockout history: https://community.home-assistant.io/t/hisense-tv-control/97638?page=16
- Home Assistant forum, new MQTT authentication: https://community.home-assistant.io/t/hisense-vidaa-os-media-player-integration-new-mqtt-authentication-supported/1017931
- Security advisory: https://www.vulncheck.com/advisories/hisense-vidaa-smart-tv-mqtt-broker-authentication-bypass,
  https://www.rapid7.com/db/vulnerabilities/cve-2026-123998/
- Hisense 2025 system by region: https://www.techradar.com/televisions/hisense-announces-2025-mini-led-tv-lineup-with-screen-sizes-up-to-100-inches-and-a-surprising-smart-tv-switch,
  https://www.gizmochina.com/2025/05/07/hisense-u8q-smart-tv-launched-europe/
- Israeli retail: https://www.payngo.co.il/360474.html, https://www.cwc.co.il/?p=403677,
  https://www.gadgety.co.il/305328/vidaa-ad-platform-israel/
