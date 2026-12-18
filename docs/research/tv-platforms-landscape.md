# TV platform landscape: which smart-TV systems are worth supporting

> Research only, December 2026. Nothing here is implemented or checked on hardware.
> Scope: which TV operating systems exist in 2025–2026, which brands ship them, and how each non-Android system can be
> controlled over the home network. LG webOS and Hisense VIDAA have their own documents:
> [lg-webos.md](lg-webos.md) and [hisense-vidaa.md](hisense-vidaa.md).
>
> **[unverified]** marks a claim from general knowledge or a single community source. Region-specific claims say so.

## Summary

- **"Only LG and Hisense have their own system; everyone else is Android TV" is roughly true for Israel, not for the
  world.**
  - Israel's main brands are Samsung (Tizen, supported), LG (webOS), Sony, TCL and Xiaomi (Google TV, supported) and
    Hisense (VIDAA). For Israel, webOS and VIDAA are the only remaining gaps.
  - Elsewhere there are more systems:
    - **Roku OS** is first in the US across all TV devices (28%). It ships on TCL, Hisense, Sharp and Metz TVs in the
      US, the UK and Germany.
    - **Amazon Fire TV** has two versions: Fire OS (an Android fork) and Vega OS (Linux, on new sticks since late
      2025). Fire TV is built into Panasonic's better European TVs and Xiaomi's F series.
    - **Titan OS** is on every 2026 Philips TV, and Sharp Europe is moving to it.
    - **TiVo OS** (Vestel brands, Metz, Skyworth), **Vizio OS** (North America only) and **Whale OS** (budget
      white-label TVs) are smaller.
- **Fire TV does not answer the Android TV Remote protocol** (ports 6466/6467). It has its own home-network API.
- **Roku ECP needs no pairing, but a TV setting gates it.** Since Roku OS 14.1, keys work only when *Settings > System
  > Advanced system settings > Control by mobile apps* is **Enabled**. The newer default, **Limited**, allows only text
  and app launch.
- **Suggested order after LG and Hisense:** Roku, then Fire TV (Fire OS), then Philips Titan OS through JointSpace.
  Vizio and Panasonic are not worth it for this app.

## 1. Market share

Trackers count different things (shipments or sets in use, TVs only or sticks too), so **numbers from different rows
cannot be compared.**

### Europe (Omdia, system installed on TVs, 2025)

| System | 2025 share | Trend |
| --- | --- | --- |
| Android TV and Google TV | **31.9%** | Peaked just under 33% in 2024; forecast about 26% by 2030 |
| Samsung Tizen | **about 23%** | Was near 35% five years ago; levelling off |
| Hisense VIDAA ("V Home OS") | **about 14%** | Overtook webOS in 2025 |
| LG webOS | not published (under VIDAA) | Falling; Omdia calls it the "biggest loser" |
| VIDAA, Titan OS and TiVo OS together | 21% | Forecast 28% by 2030 |
| Titan OS, TiVo OS, Fire TV, Roku | each **under 5%** | |

### Elsewhere

- **Global (Omdia forecast, from a search snippet only [unverified]):** Android 42% of 2025 shipments (probably
  counting China), Tizen 17%, VIDAA 6%.
- **Global (TechInsights, Q4 2024 shipments):** Android/Google TV over 24%, Tizen 16.9%, webOS 11.8%, Roku 9%.
- **US (Parks Associates):** across all TV devices, Roku 28% and Tizen 23%. Among smart TVs, Roku TV grew from 8% (2020)
  to 18% (2025). Google TV is under 10% in North America.
- **Israel:** no published system or brand share found. LG and Samsung lead and Xiaomi is growing (Euromonitor).
  Roku, Vizio and Fire TV TVs are not officially sold here [unverified].

### Systems licensed to other brands

| System | Licensees |
| --- | --- |
| **webOS Hub** (LG) | Over 600 brands, mostly budget and regional (RCA, Konka, Seiki, Aiwa, Hyundai…) |
| **Tizen** | RCA, Axdia, EKO, QBELL (per RTINGS; no official list) |
| **Roku TV** | TCL, Hisense, Sharp, Metz, JVC, Vestel/Finlux |
| **TiVo OS** | Vestel brands (JVC, Telefunken), Metz, Skyworth |
| **Titan OS** | Philips, Sharp Europe, Vestel |
| **Whale OS** (Zeasn + Foxxum) | Budget TVs; was the base of Philips' older Saphi |

**Open question:** do webOS Hub and Tizen licensee TVs answer the same network APIs as LG and Samsung? Plausible, since
it is the same system, but nobody has documented it [unverified]. If they do, our LG and Samsung support covers them
for free.

## 2. What each brand runs (2025–2026)

| Brand | System(s) | Covered by the app today? |
| --- | --- | --- |
| Samsung | Tizen | Yes (2016+) |
| LG | webOS | **No** |
| Sony | Google TV | Yes |
| TCL | Google TV; Roku TV in the US, UK, Germany | Google TV models yes |
| Hisense | VIDAA in most regions; Roku TV in the US/UK; some Google TV and Fire TV models [partly unverified] | Google TV models only |
| Philips | **Titan OS on all 2026 models**; Android/Google TV before (many still in use) | Android/Google TV models yes |
| Xiaomi | Google TV; **Fire TV on the F series** | Google TV models yes |
| Panasonic | Europe: **Fire TV built in** (2024+), My Home Screen on some | No |
| Sharp (Europe) | Titan OS (2026), Google TV on top models, Roku TV on entry models | Google TV models yes |
| Toshiba | Europe: VIDAA (Hisense owns the business) and others; US: Fire TV [mostly unverified] | Partly |
| Vizio | Vizio OS (North America only) | No |
| Haier, Thomson, Nokia, Grundig, Skyworth, Metz | Mostly Google TV / Android TV; some TiVo OS, Roku TV or Fire TV [unverified] | Google TV models yes |

## 3. How each other system can be controlled

| System | Transport | Authorisation | Effort | References |
| --- | --- | --- | --- | --- |
| **Roku ECP** | HTTP on port 8060; SSDP `ST: roku:ecp` | None; the user sets *Control by mobile apps* to Enabled | **Very low** | Official docs; Home Assistant `roku` (python-rokuecp) |
| **Fire TV (Fire OS)** | Wake with HTTP POST to port 8009, then HTTPS on 8080 (self-signed) | 4-digit PIN on the TV gives a client token; a fixed `X-Api-Key` header | Low–medium; reverse-engineered | firehose-remote (MIT, Android, on F-Droid) |
| Fire TV via ADB | TCP 5555 | Developer options plus on-screen approval | Medium, unfriendly setup | Home Assistant `androidtv` |
| **Philips JointSpace v6** | HTTPS on 1926 (HTTP 1925 for `/system`) | PIN on the TV, then digest authentication | Medium | Home Assistant `philips_js`, Pylips, openHAB Titan OS binding (beta) |
| Vizio SmartCast | HTTPS on 7345 (newer) or 9000 | PIN on the TV gives a token | Medium | Home Assistant `vizio`, pyvizio |
| Panasonic My Home Screen | SOAP on 55000 | 2019+: encrypted session with PIN and key exchange | Medium–high | Home Assistant `panasonic_viera` |
| TiVo OS, Whale OS, non-Philips Titan OS | No known network API | — | Not possible today | — |

### Roku ECP

- Official REST API:
  - `POST /keypress/{Home|Select|Up|Back|VolumeUp|PowerOff|Lit_x…}` for keys.
  - `POST /launch/{appId}` to open an app.
  - `GET /query/device-info|apps|active-app` for status.
  - Volume, power and input keys work only on Roku TVs (not sticks). Text is sent as `Lit_` keys.
- Catches:
  - Since Roku OS 14.1, keys need **Enabled**. **Limited** (the default since 14.1.4) answers key presses with an HTTP
    error. The app should spot that and show the setting's path.
  - Roku's docs say ECP commands "may not be sent from 3rd-party platforms (for example, mobile applications)". That is
    policy wording; many third-party remotes still work and nothing enforces it beyond the setting.
  - Use the IP address, not a host name: ECP has rejected unexpected `Host` headers.

### Fire TV

- Home Assistant's Android TV Remote integration "doesn't work with Fire TV devices because they are missing the
  Android TV Remote Service". Sideloading that service has not worked.
- The Fire TV phone app's own protocol (reverse-engineered):

  | Call | Detail |
  | --- | --- |
  | Wake | `POST http://IP:8009/apps/FireTVRemote` |
  | Start pairing | `POST https://IP:8080/v1/FireTV/pin/display` |
  | Finish pairing | `POST https://IP:8080/v1/FireTV/pin/verify` returns the token |
  | Keys | `POST /v1/FireTV?action=dpad_up|select|home|back|menu|sleep` |
  | Media | `POST /v1/media?action=play|scan` |
  | Launch app | `POST /v1/FireTV/app/{package}` |
  | Text | `POST /v1/FireTV/keyboard` |

  Headers: `X-Api-Key`, `X-Client-Token`, `Content-Type: application/json`.
- Reported to work on 4K and 4K Max sticks (Fire OS 6–7). **Unknown** on Vega OS sticks. Turning it on is not solved, and
  an idle device stops answering until woken.

### Philips JointSpace v6

- Covers Philips Android/Google TV sets and Titan OS sets (one Home Assistant user reported it working on Titan OS).
- Pairing: `POST /6/pair/request`, then `/6/pair/grant` with an HMAC signature, then digest authentication
  [details from ha-philipsjs, not checked line by line]. Keys: `POST /6/input/key`.
- Described as fragile: many fast calls can slow or crash the TV.
- Philips Android TVs already work with our Android TV support, so this matters mainly for Titan OS.

### Vizio and Panasonic

- **Vizio:** `PUT /pairing/start`, the user types the PIN, `/pairing/pair` returns a token, keys go to `/key_command/`
  over HTTPS with a self-signed certificate. North America only.
- **Panasonic:** pre-2019 Viera TVs take plain SOAP keys on port 55000. My Home Screen 2019+ needs an encrypted session.
  Panasonic's newer European TVs are Fire TV, so the Fire TV path covers them.

## 4. Recommendation

| Rank | System | Why | Effort |
| --- | --- | --- | --- |
| 1 | **LG webOS** and **Hisense VIDAA** | Big shares in Israel and Europe; webOS Hub may bring other brands along. See their documents | Medium |
| 2 | **Roku ECP** | Official, documented, no pairing, plain HTTP. Largest US system, Roku TVs in the UK and Germany. About a day: SSDP, a key map, and a hint for the *Control by mobile apps* setting. Almost no relevance in Israel | Very low |
| 3 | **Fire TV (Fire OS)** | Sticks and Cube (large in the US, UK, Germany), Panasonic's European TVs, Xiaomi F series. PIN pairing fits our pairing screens. Undocumented, Vega OS unknown, needs a wake call | Low–medium |
| 4 | **Philips JointSpace v6** | Needed for Titan OS (all 2026 Philips); small but growing in Europe | Medium |
| 5 | Vizio | North America only | Medium |
| 6 | Panasonic My Home Screen | Shrinking; encrypted pairing; new models are Fire TV | Medium–high |
| — | TiVo OS, Whale OS, Sharp/Vestel Titan OS | No known network API; watch for one | — |

The existing Android TV support already covers the largest group by far (Sony, TCL, Xiaomi, older Philips, Sharp,
Haier, Thomson, Nokia, Grundig, Metz, Skyworth on Google TV / Android TV).

Each new system fits the existing shape: one `:protocol-<name>` module implementing `TvRemote`, a type on the type
picker, and its own pairing screen (see [D37](../../DECISIONS.md) and the [Samsung spec](../specs/samsung/README.md)).

## Sources

- Omdia, Europe 2025:
  https://www.smartzone.de/google-tv-mit-32-marktanteil-in-europa-vidaa-soll-webos-ueberholen/,
  https://9to5google.com/2026/04/28/google-tv-europe-data/,
  https://www.businesswire.com/news/home/20260415032885/en/Omdia-VIDAA-Set-to-Overtake-LGs-webOS-in-Europe-as-Chinese-TV-Brands-Gain-Ground,
  https://www.advanced-television.com/2026/04/22/forecast-new-tv-os-to-take-28-of-european-market-by-2030/
- TechInsights Q4 2024: https://techinsights.com/ja/node/59348
- Parks Associates (US): https://www.parksassociates.com/blogs/press-releases/roku-and-samsung-dominate-connected-tv-platforms,
  https://www.mactech.com/2026/04/23/roku-os-28-and-samsungs-tizen-os-23-account-for-the-largest-share-of-tv-operating-system-usage-in-the-us/
- Israel: https://www.euromonitor.com/home-video-in-israel/report, https://www.maariv.co.il/economy/tech/article-1228807,
  https://gs.statcounter.com/os-market-share/tv-streaming/israel
- Philips and Sharp to Titan OS: https://heise.de/-11223309,
  https://9to5google.com/2026/03/23/google-tv-just-lost-a-big-tv-brand-to-web-app-based-titan-os/,
  https://www.titanos.tv/blog/titan-os-announces-new-manufacturer-partnership-with-sharp
- Panasonic Fire TV: https://www.panasonic.com/uk/corporate/news/articles/panasonic-introduces-2025-flagship-w95b-series-mini-led-tv-with-improved-picture-performance-and-fire-tv-built-in-enhancements.html
- Xiaomi: https://www.notebookcheck.net/New-Xiaomi-4K-Fire-TVs-arrive-with-prices-as-low-as-EUR259-thanks-to-discount.1015135.0.html
- TiVo OS / Vestel: https://www.lightreading.com/video-streaming/tivo-powered-tvs-start-shipping-in-europe
- Roku TV in Europe: https://www.roku.com/blog/roku-tv-europe
- webOS Hub and Tizen licensing:
  https://www.lg.com/global/newsroom/news/media-entertainment-solution/lg-launches-upgraded-webos-hub-with-advanced-ai-solutions-for-third-party-brands/,
  https://www.rtings.com/tv/learn/what-is-tizen
- Whale OS: https://whaletv.com/news/zeasn-is-now-whale-tv
- Fire TV Vega OS: https://www.aftvnews.com/amazon-launches-vega-os-for-fire-tv-heres-how-it-affects-new-old-fire-tvs-apps-and-sideloading/
- Roku ECP: https://developer.roku.com/docs/developer-program/dev-tools/external-control-api.md,
  https://support.roku.com/en-gb/article/360000281788,
  https://community.openhab.org/t/roku-firmware-update-requires-configuration-change/160938
- Fire TV and Android TV Remote: https://www.home-assistant.io/integrations/androidtv_remote/
- Fire TV port 8080 API: https://community.home-assistant.io/t/rest-commands-for-fire-tv/901314,
  https://github.com/AustrianCanvasSociety/firehose-remote
- Philips JointSpace: https://www.home-assistant.io/integrations/philips_js/, https://github.com/eslavnov/Pylips/wiki,
  https://community.openhab.org/t/beta-titan-os-binding-control-newer-philips-smart-tvs-jointspace-v6-5-0-0/169480
- Vizio: https://www.home-assistant.io/integrations/vizio/, https://github.com/raman325/pyvizio
- Panasonic: https://www.home-assistant.io/integrations/panasonic_viera
