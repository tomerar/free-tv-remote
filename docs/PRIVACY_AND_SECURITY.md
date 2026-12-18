# Privacy and security

## What the app does with your data

**Nothing leaves your local network.** The app talks only to your TV, on your Wi-Fi.

- No analytics, no advertising, no trackers, no accounts, no cloud services, no Google Play Services.
- No data is collected. There is no server to send it to.
- The **diagnostics log** is stored only on the phone and leaves it only if you press *Share* or *Copy* yourself.
  It never contains pairing codes, keys, typed text or key presses; the last number of an IPv4 address is hidden.

## Permissions

| Permission | Why |
| --- | --- |
| `INTERNET` | Android requires it for any network socket, including local ones; the app only connects to your TV |
| `ACCESS_NETWORK_STATE`, `ACCESS_WIFI_STATE` | Network checks for discovery and reconnecting |
| `ACCESS_LOCAL_NETWORK` (Android 17+) | Android requires your permission before an app can find and talk to devices on the local network |
| `SCHEDULE_EXACT_ALARM`, `POST_NOTIFICATIONS`, `RECEIVE_BOOT_COMPLETED`, `FOREGROUND_SERVICE`, `WAKE_LOCK` | The sleep timer: an alarm at the end, a countdown notification, restoring after a restart, and a short service to reach the TV |

## How pairing and the connection are secured

- **Pairing (port 6467):** TLS with a self-signed RSA client certificate generated on first launch. After the
  request / options / configuration handshake the TV shows a code; the app answers with
  `SHA-256(client key, TV key, code)`.
- **Pinning:** after pairing, the TV's public key is **pinned**. A connection to anything presenting a different
  key is refused, and the app says so ("security certificate changed") instead of connecting silently.
- **Remote session (port 6466):** TLS with the same client certificate.
- **Keys at rest:** the client private key is encrypted with an Android Keystore key and excluded from backups
  (`allowBackup=false` with explicit extraction rules). A restored backup would be useless anyway, because pairings
  are bound to the device identity.
- **Certificate verification is never weakened** to make something work; the trust managers only record or pin.

### Samsung TVs

- **Pairing:** the app opens the TV's remote channel (TLS, port 8002) without a token; the TV asks the user to
  **Allow** it and then hands out a token. The TV's certificate is accepted this first time and its public key is
  **pinned**, as for Android TV; later connections to a device with another key are refused before anything (not
  even the token) is sent.
- **The token** is a secret: it is stored encrypted with an Android Keystore key, in a file excluded from backups,
  is deleted when the TV is removed, and is never logged.
- **Search** uses SSDP (a UDP multicast question on the local network, answered by the TV), then the TV's own
  device-info page for its name and model.
- **Plain HTTP:** that device-info page (and the power state the app reads every few seconds while connected) is
  only offered by the TV over HTTP on port 8001. It contains the TV's name, model and state, nothing of yours. The
  app's network security config allows clear text for this reason; the app has no internet traffic at all.


### LG TVs (beta)

- **Pairing:** the app opens the TV's remote channel (TLS on port 3001, or plain WebSocket on port 3000 on older TVs)
  and sends its own permission list; the TV asks the user to **Accept** and hands out a client key. The app never
  ships or sends LG's signature or any key taken from LG's apps.
- **The certificate is not pinned.** Every LG TV presents the same built-in certificate, so its key says nothing about
  which TV answered; the client key is what the TV checks. Someone able to answer on your TV's address on your own
  Wi-Fi could see the client key and the keys you press. This is a known, accepted limit of LG's protocol (decision D38).
- **The client key and the TV's MAC addresses** (learned from the TV, used only for Wake-on-LAN) are stored encrypted
  like the Samsung token, excluded from backups, deleted when the TV is removed, and never logged.
- **Search** uses SSDP, then the TV's own UPnP description page (local HTTP) for its name and model.
- **Wake-on-LAN** sends a broadcast "magic packet" on your local network, only when you press power while the TV is off.

## Limits you should know

- Anyone on your Wi-Fi who can reach the TV can try to pair, but the TV shows a code that must be typed on the
  phone, which is the protocol's own protection.
- The protocol is informally documented and vendor behaviour differs; see [KNOWN_LIMITATIONS.md](KNOWN_LIMITATIONS.md).
- Early releases are signed with a one-off key; read [INSTALL.md](INSTALL.md) and check the SHA-256 shown in the
  release notes.

Found a vulnerability? Follow [SECURITY.md](../SECURITY.md) and report it privately.
