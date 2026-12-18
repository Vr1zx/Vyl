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
3. Open Vyl, pick a display name, and grant the permissions it asks for
   (microphone for calls, nearby devices to find people, notifications).

That's it. There is no sign-up and nothing to connect to.

## Using Vyl with another person

Both phones run Vyl with the app open.

- **Same Wi-Fi (no internet needed):** phones discover each other
  automatically within a couple of seconds. Tap a name to chat, tap the
  phone button to call.
- **No Wi-Fi at all:** in the **No Wi-Fi router?** card on the home screen,
  tap **Scan**, then tap **Connect** on the other person's device. They tap
  **Connect** on yours. You are now linked directly (roughly 10–100 m).

Messages that can't be delivered yet stay queued on your phone and send
automatically when the other phone appears. Calls need a live connection:
either the shared Wi-Fi or a Wi-Fi Direct link.

### Honest limits

- Local range is physical: Wi-Fi Direct links reach tens of metres,
  Bluetooth-class links less. A mesh/relay mode is not included yet.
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

Be aware: in this build the local link is **not encrypted**. Treat it like
an ordinary phone call on a trusted network — fine at home or on your own
hotspot, not something to use for secrets on a public Wi-Fi. End-to-end
encryption (per-contact keys) is the top roadmap item.

## Features

- Offline discovery (UDP broadcast) and Wi-Fi Direct fallback
- Chat with delivery states (sending / sent / delivered / will-retry) and
  automatic resend when a peer reappears
- Voice calls: 16 kHz audio over UDP with a jitter buffer, mute, speaker,
  incoming-call screen with vibration
- Unread counts, search by name, local history (SQLite)
- 10 languages following your system language: English, Español, Français,
  Deutsch, Português, العربية, हिन्दी, 日本語, 简体中文, Русский
  (automatic RTL layout for Arabic)
- Dark/light theme, animated radar discovery, call rings and voice bars
- In-app updates from GitHub Releases

## Build it yourself

Requirements: JDK 17 and the Android SDK (platform 34, build-tools 34).

```bash
git clone https://github.com/Vr1zx/Vyl.git
cd Vyl
./gradlew assembleDebug     # app/build/outputs/apk/debug/app-debug.apk
./gradlew testDebugUnitTest # protocol + updater unit tests
```

Icons: `python scripts/generate_icons.py` regenerates the PNG launcher and
store icons (the in-app launcher icon is the adaptive vector in
`app/src/main/res/drawable/ic_launcher_*.xml`).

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
  │ ─────────────────────────────────────────▶│  discovery (same Wi-Fi)
  │  TCP 47475: hello / msg / ack / call …   │
  │ ◀────────────────────────────────────────▶│  persistent connection
  │  UDP 47476: 16 kHz PCM16 voice frames    │
  │ ◀────────────────────────────────────────▶│  jitter buffer playback
```

- Discovery: UDP broadcast on port 47474 (device id, name, ports).
- Chat & call signalling: persistent TCP connection on port 47475,
  one JSON message per line, ACKs drive the delivered ticks.
- Voice: AudioRecord (VOICE_COMMUNICATION) → 20 ms UDP frames with
  sequence numbers → jitter buffer → AudioTrack. Mute/speaker supported.
- Without a router: Wi-Fi Direct forms the group; the non-owner connects
  to the group owner's TCP port and the same protocol takes over.

## Project layout

```
app/src/main/java/com/vyl/app/
  MainActivity.kt        screens: onboarding, nearby, chat, settings, updater UI
  core/VylEngine.kt      discovery, chat transport, call signalling, voice
  core/WifiDirect.kt     Wi-Fi Direct grouping
  core/Store.kt          on-device SQLite history
  core/Protocol.kt       wire format (pure, unit-tested)
  update/UpdateChecker.kt GitHub Releases check + APK download/install
  ui/                    theme, logo/avatar components, call overlay
app/src/main/res/values*/  strings in 10 languages
.github/workflows/release.yml  tag → build → GitHub Release with APK
```

## License

MIT — see [LICENSE](LICENSE).
