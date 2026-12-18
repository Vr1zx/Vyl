# Vyl

**Messages and voice calls with no internet, no account, and no server.**

Vyl is a local-first Android messenger. Two phones running Vyl find each other
directly — over the same Wi-Fi network, or phone-to-phone with Wi-Fi Direct
when there is no router at all — and chat and call without anything leaving
that local link.

![Vyl icon](assets/icon-512.png)

## Get Vyl

1. Download the latest APK from
   [GitHub Releases](https://github.com/Vr1zx/Vyl/releases/latest).
2. Allow "install unknown apps" for your browser when Android asks.
3. Open Vyl, enter your name and (optionally) your phone number, and grant
   the permissions it asks for (microphone for calls, nearby devices to find
   people, notifications).

That's it. There is no sign-up and nothing to connect to.

## Starting a chat

Both phones run Vyl with the app open, on the same Wi-Fi (internet not needed).

- **People you know:** Vyl compares a salted hash of your number with the
  numbers in the other phone's contacts. If you are in each other's contacts,
  you appear in each other's People list as "On Vyl nearby" and you can chat
  or call.
- **New person:** tap **New chat → Add by phone number**, enter their name
  and number. They do the same with yours.
- **No Wi-Fi router at all:** open **New chat → Direct connection**, scan,
  and tap **Connect** on the other device. Wi-Fi Direct links the phones
  directly (roughly 10–100 m).

Messages that can't be delivered yet stay queued on your phone and send
automatically when the other phone appears. Calls need a live connection.

### Honest limits

- Local range is physical: Wi-Fi Direct links reach tens of metres. A
  mesh/relay mode is not included yet.
- Calls and messages **between countries** cannot work with no
  infrastructure at all — that needs the internet, the cellular network, or
  a satellite link. Vyl's offline modes are for people who are near each
  other (home, office, classroom, crisis with the power/internet down).
- Keep Vyl open on both phones; there is no background service in this build.
- Some public Wi-Fi networks block device-to-device discovery
  ("client isolation"). Use a home/private hotspot, or Wi-Fi Direct.
- Android only for now. iOS cannot sideload from GitHub, so an iOS build
  would need the App Store and a signed release pipeline.

## Updates

Updates are the one thing that uses the internet, and only when you ask:
**Settings → Check for updates**. Vyl checks the latest GitHub Release,
downloads the newer APK, and opens the Android installer. Messaging and
calls never touch the internet.

## Privacy and security

There is no Vyl server, no account, no analytics, and no tracking. Chats
and call audio stay between the two phones; message history is stored only
on each device.

- **Transport encryption:** each device has a P-256 identity key. Peers
  perform ECDH + HKDF and every chat, signalling and voice payload after the
  handshake is AES-256-GCM sealed. Keys are pinned on first use, and a
  changed key blocks the device with a warning.
- **No cleartext, no backups:** `usesCleartextTraffic=false`, app backups
  disabled, and release builds are R8-obfuscated and shrunk.
- **At rest:** the local SQLite history is not separately encrypted; it is
  protected by Android's app sandbox. Use the device lock screen for
  defence in depth.

The phone number is never sent over the network. Devices advertise only a
salted PBKDF2 hash, which contacts compare locally.

## Features

- Offline discovery (UDP broadcast on every interface) and Wi-Fi Direct fallback
- People list from your contacts, adding by phone number, no nearby-device scanner
- Chat with delivery states (sending / sent / delivered / will-retry) and
  automatic resend when a peer reappears
- Voice calls: 16 kHz audio over UDP with a jitter buffer, mute, speaker,
  incoming-call screen with ring timeout
- Encrypted local transport with pinned peer keys
- Unread counts, search, local history (SQLite)
- 10 languages following your system language: English, Español, Français,
  Deutsch, Português, العربية, हिन्दी, 日本語, 简体中文, Русский
  (automatic RTL layout for Arabic)
- System/light/dark theme, edge-to-edge layout that scales from small phones
  to tablets
- In-app updates from GitHub Releases

## Build it yourself

Requirements: JDK 17 and the Android SDK (platform 34, build-tools 34).

```bash
git clone https://github.com/Vr1zx/Vyl.git
cd Vyl
./gradlew assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest # protocol, crypto, phone-matching and updater tests
```

Release builds enable R8 code shrinking and obfuscation:

```bash
./gradlew assembleRelease   # app/build/outputs/apk/release/app-release.apk
```

Icons: `python scripts/generate_icons.py` regenerates the PNG launcher and
store icons (the in-app launcher icon is the adaptive vector in
`app/src/main/res/drawable/ic_launcher_*.xml`).

Fonts: Inter (SIL Open Font License), see `assets/OFL-Inter.txt`.

## Cutting a release (what the in-app updater picks up)

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts`.
2. Tag with the convention `v<versionCode>-<versionName>`, e.g. `v2-1.1.0`.
3. `git push origin v2-1.1.0`

The GitHub Action in `.github/workflows/release.yml` builds the release APK
and publishes a GitHub Release with it attached. Phones then offer the
update from **Settings → Check for updates**.

> Signing note: release builds are currently signed with the debug
> certificate so builds installed from GitHub update cleanly over each
> other. Before any Play Store release, configure a real upload keystore
> (via CI secrets) and switch `signingConfig` in `app/build.gradle.kts`.

## How it works

```
Phone A                                    Phone B
  │  UDP broadcast "VYL1|D|…"  every 2 s      │
  │  UDP broadcast "VYL1|P|hash…"             │  contact matching
  │ ─────────────────────────────────────────▶│
  │  TCP 47475: hello(key) / sealed msg …    │
  │ ◀────────────────────────────────────────▶│  persistent connection
  │  UDP 47476: sealed 16 kHz voice frames   │
  │ ◀────────────────────────────────────────▶│  jitter buffer playback
```

- Discovery: UDP broadcast on port 47474 (device id, name, ports) sent to
  every IPv4 interface broadcast address; a second packet carries the salted
  number hash.
- Chat & call signalling: persistent TCP connection on port 47475, one
  JSON message per line, AES-GCM sealed after the key exchange. ACKs drive
  the delivered ticks.
- Voice: AudioRecord (VOICE_COMMUNICATION) → 20 ms frames with sequence
  numbers, encrypted with a direction-specific key → jitter buffer →
  AudioTrack. Mute/speaker supported.
- Without a router: Wi-Fi Direct forms the group; the non-owner connects
  to the group owner's TCP port and the same protocol takes over.

## Project layout

```
app/src/main/java/com/vyl/app/
  MainActivity.kt        app root: navigation, permissions, contact sync
  core/VylEngine.kt      discovery, encrypted chat transport, calls, voice, vibration
  core/SecureChannel.kt  ECDH + HKDF + AES-GCM (chat lines and voice frames)
  core/PhoneNumbers.kt   number normalisation and salted hashing
  core/DeviceContacts.kt address-book import
  core/WifiDirect.kt     Wi-Fi Direct grouping
  core/Store.kt          on-device SQLite history and contacts
  core/Protocol.kt       wire format (pure, unit-tested)
  update/UpdateChecker.kt GitHub Releases check + APK download/install
  ui/                    theme (Inter), components, call overlay
  ui/screens/            onboarding, home, people, chat, settings
app/src/main/res/values*/  strings in 10 languages
.github/workflows/release.yml  tag → build → GitHub Release with APK
```

## License

MIT — see [LICENSE](LICENSE).
