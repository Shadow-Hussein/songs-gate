# Songs;Gate

A music player for Windows, Android and iPhone that keeps your songs and playlists the same on every device, over your home Wi-Fi.

- **Your music everywhere.** Every song and playlist ends up on each device. Delete or change something on one and the others follow.
- **No cloud, no account.** The PC app is the hub; phones sync with it directly on your Wi-Fi.
- **Audio only.** Video files play as sound.
- **Same look on every device**, in light or dark.
- **Playlists, queue, shuffle and repeat**, with search, filters and drag-to-reorder.
- **Adds music from YouTube** on the PC and Android: search, paste a link, or (when signed in) pick from your YouTube Music mix or your own YouTube playlists, then choose the format and quality. A playlist becomes a Songs;Gate playlist.

## Download

Get the latest version from the [Releases page](https://github.com/Shadow-Hussein/songs-gate/releases/latest).

| Device | File | How to install |
|---|---|---|
| Windows 10/11 | `.exe` | Run it, nothing to install. If Windows warns about the publisher, choose *More info → Run anyway*. |
| Android 8.0+ | `.apk` | Open it on the phone. New versions install over the old one and keep your music. |
| iPhone (iOS 17+) | `.ipa` | Install with [AltStore](https://altstore.io) or [Sideloadly](https://sideloadly.io) using your Apple ID. With a free Apple ID, refresh it every 7 days. |

## Screenshots

![The library on Windows](docs/screenshots/windows-library.png)

<p>
  <img src="docs/screenshots/android-library.png" alt="The library on Android" width="24%">
  <img src="docs/screenshots/android-playlist.png" alt="A playlist on Android" width="24%">
  <img src="docs/screenshots/android-player.png" alt="The player on Android" width="24%">
  <img src="docs/screenshots/android-sync.png" alt="Sync & settings on Android" width="24%">
</p>

## Getting started

1. Open Songs;Gate on the PC. When Windows asks, allow it on **private** networks.
2. On the phone, open **Sync & settings**. Your PC shows up when both are on the same Wi-Fi; if not, type the PC's IP address.
3. Enter the 6-digit code shown on the PC under **Sync & settings**.

That's it. The phone syncs when the app opens, a few seconds after you change something, and right away when something changes on the PC while the app is open.

Add songs with the **+** button, by putting files in the library folder, or (PC and Android) from the YouTube page. On iPhone, the library folder is in the Files app under *On My iPhone → Songs;Gate*.

**Phone can't reach the PC?** Make sure Songs;Gate is open on the PC and allowed through Windows Firewall on private networks (TCP port 52801). On iPhone, also allow *Local Network* for Songs;Gate in Settings.

**iPhone notes:** the iPhone app plays and syncs; adding music from YouTube is on the PC and Android. Songs in formats the iPhone can't play (such as WebM, Opus or MKV) still sync to it but are skipped when playing.

## Building

| App | Needs | Build |
|---|---|---|
| Windows (`windows/`, Rust + [Slint](https://slint.dev)) | Rust, Visual Studio C++ build tools | `cd windows; cargo build --release -p songsgate-app` |
| Android (`android/`, Kotlin + Compose) | JDK 17+, Android SDK 36 | `cd android; .\gradlew assembleRelease` |
| iPhone (`ios/`, Swift + SwiftUI) | A Mac with Xcode 16, [XcodeGen](https://github.com/yonaskolb/XcodeGen) | `cd ios; xcodegen generate`, then open `SongsGate.xcodeproj` |

Android release builds are signed with the key in `android/signing/` (not in git). Keep a backup of it: phones only accept updates signed with the same key.

## Releasing

Push a version tag and GitHub Actions builds all three apps and attaches them to a new release:

```powershell
git tag v2.0.0
git push origin v2.0.0
```

Each release needs a higher version than the last.

## How sync works

See [docs/sync-protocol.md](docs/sync-protocol.md). In short: each song's id is the hash of its file, the newest change wins, and deletions are kept so they can sync.

## Licenses

The Windows UI uses Slint under its Royalty-free License (attribution is in the app's **About** section). yt-dlp is under the Unlicense and youtubedl-android under GPL-3.0. The [Charis SIL](https://software.sil.org/charis/) font is under the SIL Open Font License and Google's [Material Icons](https://github.com/google/material-design-icons) under the Apache License 2.0; each licence is next to its font. The logo is in [`design/logo`](design/logo).
