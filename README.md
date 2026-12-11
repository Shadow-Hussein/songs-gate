# Songs;Gate

An audio player for Windows and Android that keeps your songs and playlists the same on both.

- **Plays audio only.** Video files (mp4, mkv, webm, mov) play as sound; no video is ever shown.
- **Syncs over your home Wi-Fi.** The PC app is the hub and the phone syncs with it directly. No cloud, no account.
- **Full two-way mirror.** Every song file and playlist ends up on both devices. Deleting a song or playlist on one deletes it on the other. When the same playlist is changed on both, the later change wins.
- **Downloads from YouTube.** Paste a video or playlist link and the audio is saved as m4a. A playlist link also creates a matching playlist, and pasting it again later only fetches the new videos.

| | Windows | Android |
|---|---|---|
| Code | [`windows/`](windows) — Rust, [Slint](https://slint.dev) UI | [`android/`](android) — Kotlin, Jetpack Compose |
| Playback | Windows media player engine (media keys and the Windows media overlay work) | Media3 ExoPlayer (background play, notification and lock-screen controls) |
| YouTube | `yt-dlp.exe`, fetched on first use | yt-dlp bundled by [youtubedl-android](https://github.com/JunkFood02/youtubedl-android) |
| Library folder | `Music\SongsGate` (changeable in the app) | the app's own folder, no storage permission needed |

## Using it

1. Start Songs;Gate on the PC. The first time, Windows asks whether to let it through the firewall: allow it on **private** networks. Sync uses TCP port 52801.
2. On the phone, open **Sync**. The PC should appear on its own when both are on the same Wi-Fi. If it doesn't, type the PC's IP address.
3. Enter the 6-digit code shown on the PC under **Sync & settings**. The code changes every 5 minutes.

After pairing, the phone syncs when the app opens, when you tap **Sync now**, and every few hours while on Wi-Fi. Add songs on either side with **Import**, by dropping files into the PC's library folder (then **Rescan**), by sharing a link to the phone app, or from the YouTube page.

Sync works only between devices on the same local network; the PC refuses requests from public addresses. Traffic is plain HTTP on that network, with a token for each paired phone.

## YouTube

Downloading from YouTube may be against YouTube's Terms of Service. This feature is meant for personal use, for content you have the right to save.

YouTube changes often, which breaks older yt-dlp versions. The Windows app fetches the latest yt-dlp the first time it is needed, and the Android app updates its copy on first use and then weekly. If downloads start failing, press **Update yt-dlp**. On Windows, if [ffmpeg](https://ffmpeg.org) is on the `PATH`, downloads also get tags and cover art embedded. If [Deno](https://deno.com) or Node.js is installed, yt-dlp uses it for YouTube's JavaScript checks.

## Building

### Windows

Needs Rust (stable) and the Visual Studio C++ build tools.

```powershell
cd windows
cargo test --workspace
cargo build --release -p songsgate-app
```

The app is `windows\target\release\songsgate-app.exe`, a single file. If the build fails with a linker error about a missing file and the repo is in a deeply nested folder, set `CARGO_TARGET_DIR` to a short path.

webm/Opus files need the Web Media Extensions from the Microsoft Store, which Windows 11 normally includes. mp3, m4a/AAC, flac, wav, mp4 and mkv need nothing extra.

### Android

Needs JDK 17 or newer and the Android SDK (platform 36). Android 8.0 or newer.

```powershell
cd android
.\gradlew test assembleRelease
```

The APK is `android\app\build\outputs\apk\release\app-release.apk`.

Every release must be signed with the same key, or Android refuses to install it over the app already on the phone. Release builds use the key in `android\signing\` (`release.jks` and `keystore.properties`), which git ignores so it never reaches the repo. Without that folder, release builds fall back to the debug key, which can't update a phone that has a real release installed. **Back up the `signing` folder somewhere safe**: if it is lost, the next version can only be installed after uninstalling the app.

### Publishing a release

Push a version tag and the [Release workflow](.github/workflows/release.yml) builds both apps, signs the APK, and publishes them on the repo's Releases page:

```powershell
git tag v0.2.0
git push origin v0.2.0
```

The tag sets the version of both apps. Use a higher version each time, since Android only installs updates whose version is higher. CI gets the signing key from four repository secrets: `SONGSGATE_KEYSTORE_BASE64` (the `.jks` file in base64), `SONGSGATE_KEYSTORE_PASSWORD`, `SONGSGATE_KEY_ALIAS` and `SONGSGATE_KEY_PASSWORD`.

### Testing sync on one PC

Two environment variables let the Windows app run beside your real library and talk to an Android emulator:

- `SONGSGATE_HOME=C:\some\folder` keeps the database and library in that folder.
- `SONGSGATE_BIND=127.0.0.1` listens on this PC only. The emulator reaches it at `10.0.2.2`, port 52801.

## How sync works

[`docs/sync-protocol.md`](docs/sync-protocol.md) is the specification both apps implement. In short: a song's id is the SHA-256 of its file, every change carries a hybrid logical clock stamp and the device that made it, the newer stamp wins, and deletions are kept as tombstones so they can sync. File transfers resume after an interruption and are checked against the hash. Both apps' tests run the shared merge cases in [`docs/test-vectors`](docs/test-vectors).

## Licenses

The Windows UI uses Slint under its Royalty-free License; the app's **About** section carries the required attribution. yt-dlp is released under the Unlicense, and youtubedl-android under GPL-3.0.
