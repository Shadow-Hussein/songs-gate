# Songs;Gate

An audio player for Windows and Android that keeps your songs and playlists the same on both.

- **Plays audio only.** Video files (mp4, mkv, webm, mov) play as sound; no video is ever shown.
- **Syncs over your home Wi-Fi.** The PC app is the hub and the phone syncs with it directly. No cloud, no account.
- **Full two-way mirror.** Every song file and playlist ends up on both devices. Deleting a song or playlist on one deletes it on the other. When the same playlist is changed on both, the later change wins.
- **Looks and works the same on both.** The same sections, names, icons and player controls, in light or dark: a sidebar on the PC, a bar at the bottom on the phone.
- **Downloads from YouTube.** Sign in to see what YouTube recommends for you, search by title (results show the thumbnail, channel, views and length) or paste a video or playlist link, then pick the file type and quality: M4A, MP3 or Opus audio, or MP4 or WebM video, each with its size. A playlist link also creates a matching playlist, and pasting it again later only fetches the new videos.

| | Windows | Android |
|---|---|---|
| Code | [`windows/`](windows) — Rust, [Slint](https://slint.dev) UI | [`android/`](android) — Kotlin, Jetpack Compose |
| Playback | Windows media player engine (media keys and the Windows media overlay work) | Media3 ExoPlayer (background play, notification and lock-screen controls) |
| YouTube | `yt-dlp.exe`, fetched on first use | yt-dlp bundled by [youtubedl-android](https://github.com/JunkFood02/youtubedl-android) |
| Library folder | `Music\SongsGate` (changeable in the app) | the app's own folder, or one you choose under **Sync & settings** → **Library folder** |

## Screenshots

The PC app: the library in the light theme, then a playlist with the play queue open and pairing with a phone in the dark theme.

![The library on Windows, with a song paused in the player bar](docs/screenshots/windows-library.png)

![A playlist on Windows with the queue open beside it](docs/screenshots/windows-queue.png)

![Sync & settings on Windows, showing the pairing code and a connected phone](docs/screenshots/windows-sync.png)

The phone app, after syncing with that PC: the same library and playlists, the player with **Up next**, and **Sync & settings**.

<p>
  <img src="docs/screenshots/android-library.png" alt="The library on Android" width="24%">
  <img src="docs/screenshots/android-playlist.png" alt="A playlist on Android" width="24%">
  <img src="docs/screenshots/android-player.png" alt="The player on Android, with Up next below" width="24%">
  <img src="docs/screenshots/android-sync.png" alt="Sync & settings on Android, paired with the PC" width="24%">
</p>

## Using it

1. Start Songs;Gate on the PC. The first time, Windows asks whether to let it through the firewall: allow it on **private** networks. Sync uses TCP port 52801.
2. On the phone, open **Sync & settings**. The PC should appear on its own when both are on the same Wi-Fi. If it doesn't, type the PC's IP address.
3. Enter the 6-digit code shown on the PC under **Sync & settings**. The code changes every 5 minutes.

After pairing, the phone syncs when the app opens, when you tap **Sync now** on either device, and every few hours while on Wi-Fi. While the app is open on the phone, changes made on either device sync within a few seconds; the PC shows the phone as **Connected** under **Sync & settings**. Add songs on either side with **Import** (the + button), by dropping files into the library folder (then **Rescan**, the circular arrow, on the PC), by sharing a link to the phone app, or from the YouTube page. On the phone, the phone icon in **Library** lists the songs and videos stored anywhere on the phone; tick the ones you want and they are copied into the library.

Both apps have the same four sections, in the same order: **Library**, **Playlists**, **YouTube** and **Sync & settings** (in the sidebar on the PC, the bar at the bottom on the phone). **Sync & settings** holds, in order, pairing, **Appearance**, the device's name and library folder, and **About**, which shows the installed version and links to this repository.

**Light and dark.** Under **Sync & settings** → **Appearance**, pick **Light**, **Dark** or **System** (the default, which follows the light or dark setting of Windows or Android and switches with it). The choice is kept on each device and isn't synced, so the PC and the phone can differ.

Song lists show each song's cover art. Songs without any, such as YouTube downloads made on the phone, show the video's thumbnail instead, fetched once and kept.

**The queue.** On the PC, the list button beside the volume opens the queue: the playing song and what comes next, in play order (shuffled when shuffle is on). Double-click a song to jump to it, click × to take it out, or **Clear** to empty the queue after the current song. On the phone, tap the player bar to open the playing song with its controls; drag up to see **Up next**, where you can tap a song to play it, × to remove it, or **Clear**. **Clear all**, beside Clear on both, also stops and removes the playing song, so the player is back to how it looks before anything plays. A message with **Undo** stays for 10 seconds and brings back the song where it was, playing or paused, and the queue in the same order. On the phone, hiding the paused media controls (the notification, or **Hide** on the controls in quick settings on newer Android) or a headset's stop button also clears the player, without an Undo. Hovering an icon button on the PC shows what it does. To add songs to the queue, use **Play next** (they play right after the current song) or **Add to queue** (they play after everything already queued): on the PC in a song's right-click menu or the bar that appears when songs are selected, on the phone in a song's ⋮ menu or the queue button while selecting. With shuffle on, they still go in that spot. With nothing playing, they start playing.

**Play all, shuffle and repeat** work the same on both. **Play all** starts at the top of the list, or at a random song when shuffle is on. With shuffle on, the song you pick plays first and every other song then plays once in random order, with a new order each time the queue starts over. Repeat cycles through off, all and one: off stops after the last song, all starts over, and one replays the current song. Next always moves on, even in repeat one, and goes back to the first song after the last. Shuffle and repeat are remembered when the app is closed.

**Playlist order.** Open a playlist and drag a song by its handle (≡, on the left of each row) to another spot, as on YouTube: the other songs make room as it moves, and the list scrolls when you hold it at the top or bottom edge. **Move to top** and **Move to bottom** are in a song's menu (right-click on the PC, ⋮ on the phone). The sort button sorts the whole playlist by title, artist, album, date added or length, or to reverse it. The new order syncs to the other device.

**Search.** The search button in the library and in an open playlist shows only the songs whose title, artist or album matches. In the library, playing a song then queues only the songs found. In a playlist, playing a song still queues the whole playlist from that song on, and **Play all** plays all of it. While a search is on, selecting all picks only the songs shown, and the drag handles are hidden, since songs between the ones shown are hidden too. Opening a playlist starts with the search empty. **Playlists** lists every playlist with its song count; **New playlist** is there and at the bottom of the PC's sidebar. **Rename** and **Delete playlist** are in an open playlist's ⋮ menu on both.

**Filters and the library's order.** The filter button (three lines getting shorter) in the library and in an open playlist lets you tick artists, albums and file types (M4A, MP3, Opus…), each with how many songs it has, and **Only songs not on this PC** (or **this phone**) for songs whose file hasn't synced yet. A song shows when it matches a ticked artist, a ticked album and a ticked file type; a section with nothing ticked allows everything. Under the title, **Showing 3 of 40 songs** and **Clear filters** tell you a filter is on, and the filter button turns the accent color. Playing a song, or **Play all**, queues only the songs the filter leaves, also in a playlist, and the drag handles are hidden while a filter is on. The library and each playlist keep their own filter, and each device remembers its filters when the app is closed; filters aren't synced. The library can also be shown in another order, by title, artist, album, date added or length: on the PC with the sort button beside the filter button, on the phone under **Sort by** in the filter sheet. This only changes how the library looks; a playlist's order is still its own.

To act on several songs at once, select them: on the PC, click, Ctrl+click or Shift+click rows (or tick the box that appears on hover, Ctrl+A selects all), and on the phone long-press a song, then tap others. Then play them, add them to a playlist (or a new one), remove them from a playlist, or delete them. On the PC, right-clicking a selected row acts on the whole selection.

The phone keeps its library in the app's own folder until you choose another under **Sync & settings** → **Library folder**. Choosing one asks for Android's "All files access", offers to move the songs you already have, and adds any songs and videos already in that folder. Unlike the app's own folder, a folder you choose is visible to other apps and survives uninstalling Songs;Gate.

If the phone says it failed to connect, or can't reach the PC, check that Windows Firewall lets Songs;Gate in on the network you're on: Wi-Fi set to **Private** needs the app allowed on private networks (Windows Security → Firewall & network protection → Allow an app through firewall). Allowing it only on public networks, a common slip at the first prompt, blocks the phone at home. A new version is a new `.exe`, so Windows may ask again; an inbound rule for TCP port 52801 (and UDP 5353 for finding the PC) avoids that.

Sync works only between devices on the same local network; the PC refuses requests from public addresses. Traffic is plain HTTP on that network, with a token for each paired phone.

## YouTube

Downloading from YouTube may be against YouTube's Terms of Service. This feature is meant for personal use, for content you have the right to save.

YouTube changes often, which breaks older yt-dlp versions. The Windows app fetches the latest yt-dlp the first time it is needed, and the Android app updates its copy on first use and then weekly. If downloads start failing, press **Update yt-dlp**. If [Deno](https://deno.com) or Node.js is installed, yt-dlp uses it for YouTube's JavaScript checks.

Video files play as sound in Songs;Gate like any other video, and every format offered plays on both devices (WebM and Opus need the Web Media Extensions on Windows, see below). WMV isn't offered: yt-dlp can't produce it and Android can't play it. Sizes come from YouTube; MP3 sizes, and sizes marked ≈, are estimates.

MP3 and most video choices need [ffmpeg](https://ffmpeg.org) to convert or join video and sound. The Android app includes it. On Windows the app uses ffmpeg from the `PATH`, or downloads yt-dlp's build (about 90 MB) the first time you pick a choice that needs it; with ffmpeg, downloads also get tags and, for M4A, MP3 and MP4, cover art embedded.

**Sign in to YouTube** (the red button at the top of the YouTube page) opens Google's sign-in page in the app: on Windows in a WebView2 window, on the phone in a full-screen page. Once you are signed in it closes by itself, and the YouTube page shows what YouTube recommends for you in the **For you** tab. The YouTube page has the same tabs on both: **For you** (only while signed in, with **Refresh** for new recommendations), **Results** for a search or link, and **Downloads** with what is downloading and what has finished. Each video has a download button, like search results. Each device signs in on its own; the sign-in isn't synced. The app keeps only YouTube's cookies, in a file in its own data folder that yt-dlp reads, and **Sign out** deletes that file. Only the recommendations use the sign-in; searches and downloads don't. If YouTube ends the session, the app says so and asks you to sign in again. yt-dlp's authors warn that using an account's cookies with yt-dlp can get the account flagged.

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
- `SONGSGATE_PORT=52811` moves the sync server to another port, so a test copy can run while the real app is open. Pair the emulator with `10.0.2.2:52811`.

## How sync works

[`docs/sync-protocol.md`](docs/sync-protocol.md) is the specification both apps implement. In short: a song's id is the SHA-256 of its file, every change carries a hybrid logical clock stamp and the device that made it, the newer stamp wins, and deletions are kept as tombstones so they can sync. File transfers resume after an interruption and are checked against the hash. Both apps' tests run the shared merge cases in [`docs/test-vectors`](docs/test-vectors).

## Licenses

The Windows UI uses Slint under its Royalty-free License; the app's **About** section carries the required attribution. yt-dlp is released under the Unlicense, and youtubedl-android under GPL-3.0.

Both apps bundle the [Charis SIL](https://software.sil.org/charis/) Bold font for headings, under the SIL Open Font License, and the Windows app bundles Google's [Material Icons](https://github.com/google/material-design-icons) font under the Apache License 2.0. Each licence is next to its font, in `windows/songsgate-app/ui/fonts/` and `android/app/src/main/assets/fonts/`. The logo, its SVGs and the scripts that make them are in [`design/logo`](design/logo).
