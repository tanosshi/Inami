<img src="thumbnail.png" alt="Inami thumb" style="border-radius: 10px; margin: 10px;">

# Inami

This branch contains the Android app, built with Jetpack Compose and Media3. The Windows/Kotlin Multiplatform implementation is preserved on the `desktop-kmp` branch. Android Remote remains compatible with that desktop version.

Build with JDK 21 and the Android SDK: `./gradlew :app:assembleDebug` (`.\gradlew.bat :app:assembleDebug` on Windows).

🚧 **Work in Progress**, in early stage right now.

_A music player that feels just like home, your new home._

<div align="center">

[📖 Documentation](#) • [💡 Request Feature](https://github.com/tanosshi/Inami/issues)

</div>

---

[//]: <will remove most of these later>

## 📦 Features

| Feature                          | Priority     |
| -------------------------------- | ------------ |
| Music player                     | ✅ **Done**  |
| Database                         | ✅ **Done**  |
| Folder scanner                   | ✅ **Done**  |
| Metadata reader                  | ✅ **Done**  |
| Miniplayer                       | ✅ **Done**  |
| Proper Landscape UI              | 🟡 **Doing** |
| Sync colors based on album cover | ✅ **Done**  |
| Wallpaper accent color           | ✅ **Done**  |
| Better Headset support           | ✅ **Done**  |
| Music notification               | ✅ **Done**  |
| Sleep timer                      | ✅ **Done**  |
| Lyrics screen, Load lyrics       | ✅ **Done**  |
| Edit tag/ID3 in app              | ✅ **Done**  |
| Playlist builder                 | ✅ **Done**  |
| Settings                         | ✅ **Done**  |

## 📡 Remote: other devices' libraries

Inami on your phone and Inami on your PC can use each other's music over your home network (Wi-Fi or LAN,
never the internet).

- **Control:** pick a device from the device chip, and this device becomes a remote for it. Play, skip, seek and
  edit its queue; the music keeps coming out of that device.
- **Play here:** play the other device's library on this device's speakers. For each song Inami uses, in order:
  a copy already on this device, a copy saved earlier, streaming it from the other device, saving it from the
  other device, or an online match. You choose the order and which of these are on in **Settings → Remote →
  Playing other libraries here**, and Inami tells you when it had to fall back.
- **Continue here / Continue on <device>:** move what's playing, at the same spot, from one device to the other.

**Getting started**

1. On the device whose music you want to share, turn on **Settings → Remote → Remote access**.
2. On the other device, open the device chip and pick it. Both devices show the same 6-digit code; accept it on
   the sharing device. Pairing is remembered until you remove it.
3. Choose what the new device may do. *Playback only*, *Library*, *Library & playlists* and *Full control*
   cover most cases. Deleting songs (to the recycle bin), editing song info, downloads and diagnostics are
   only ever given one device at a time through *Custom*.

**Privacy and safety**

- The sharing device decides what others see: song info, listening history, play counts, artwork, lyrics and
  whether its audio can be streamed or saved. Turn any of these off in **Settings → Remote**.
- Sign-in keys stay on each device and are never shown, logged or put in links. A device you remove, or whose
  access you take back, is cut off at once.
- Another device's library never changes this device's own library, playlists or favourites.

**Notes**

- Windows shares only while Inami is open. The first time, Windows may ask to allow Inami on your network;
  allow it for private networks. The default port is 3001.
- Android can stay reachable while Inami is in the background with **Keep available in background** (it shows
  a notification while it does, and uses more battery).
- Saved copies use up to 10 GB on Windows and 2 GB on Android by default; change or clear this in settings.

## 🎯 Extra Feature Roadmap

[//]: <todo: need to make this an image>

<div align="center">

| Feature                                                 | Importance       | Completion      |
| ------------------------------------------------------- | ---------------- | --------------- |
| Auto fetch metadata; artist, covers, lyrics etc.        | 🔴 **Important** | ✅ **Done**     |
| Search and stream music                                 | 🔴 **Important** | ✅ **Done**     |
| Music downloading; MP3 with yt-dlp, FLAC with soulseek. | 🔴 **Important** | ✅ **Done**     |
| Equalizer                                               | 🔴 **Important** | ✅ **Done**     |
| Sync playlists to Spotify / YouTube music (etc.)        | 🔴 **Important** | 🟡 **YT done**  |
| Tag cloud feature (In home)                             | 🔴 **Important** | 🟡 **Function** |
| Custom logo and app name (by preset sadly)              | 🟡 **High**      | 🔄 **Planned**  |
| Music recommendations, offline version after            | 🟡 **High**      | 🔄 **Planned**  |
| Tiktok-like scroll feed for offline music recs          | 🟡 **High**      | 🩶 **Waiting**  |
| Gapless playback                                        | 🟡 **High**      | ✅ **Done**     |
| (Custom) Widgets (1x5, 2x2, etc)                        | 🟡 **High**      | 🔄 **Planned**  |
| Music energy- / Mainstream score                        | 🟡 **High**      | 🔄 **Planned**  |
| Control music from PC/web                               | 🟡 **High**      | 🟡 **PC done**  |
| Automatic word for word lyrics (waveform predict)       | 🟡 **High**      | 🔄 **Scrap?**   |
| Plugins                                                 | 🟡 **High**      | 🔄 **Planned**  |
| Volume normalizing                                      | 🟡 **High**      | ✅ **Done**     |
| Smart playlists                                         | 🟢 **Low**       | 🔄 **Planned**  |
| Integration with Last.fm                                | 🟢 **Low**       | 🟡 **Almost**   |
| View local most played artist/track                     | 🟢 **Low**       | 🟡 **Function** |
| Sync data, songs and playlists                          | 🟢 **Low**       | 🔄 **Planned**  |
| Automatic music recommender (Bored detector)            | 🟢 **Low**       | 🔄 **Planned**  |
| Automatic sleep timer                                   | 🟢 **Low**       | 🟡 **Almost**   |
| Floating lyrics                                         | 🟢 **Low**       | ✅ **Done**     |
| Comments                                                | 🟢 **Low**       | ✅ **Done**     |
| Copy music link; even when offline.                     | 🟢 **Low**       | 🔄 **Planned**  |
| Squiggly line in notification                           | 🟢 **Low**       | 🔄 **Planned**  |
| Airbuds™ (app) support (Challenging)                    | 🟢 **Low**       | 🔄 **Planned**  |
| Directly output to DAC                                  | 🟢 **Low**       | 🔄 **Planned**  |
| Discord Rich Presence (Battery consuming)               | 🟢 **Lowest**    | 🔄 **Deciding** |

## </div>

---

<div align="center">
Extremely heavy credits to the following people, as I've referenced their work and/or used their code in this project

[OxygenCobalt](https://github.com/OxygenCobalt/Auxio), the developer of Auxio, the theme of the app is heavily inspired by Auxio, and a ton of screens may be referenced from Auxio.

[z-huang](https://github.com/z-huang/innertune), the developer of Innertune, once again, a ton of beautiful screens and UI elements are referenced from Innertune.

[Pano Scrobbler](https://github.com/kawaiiDango/pano-scrobbler), we have used their theming of the user modal and lightly took inspiration from their layout

> If you do not feel comfortable with the fact that your project has been referenced in this project, please contact me or create an issue. I do not mean any harm and do not endorse any misuse of your work. Inami is an entirely free and open source project, and I do not plan to make any money from it. I am not associated with any of the projects referenced in this project.

</div>

---

<div align="center">

![Kotlin](https://img.shields.io/badge/Kotlin-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)
![Android](https://img.shields.io/badge/Android-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Material%203](https://img.shields.io/badge/Material%203-6750A4?style=for-the-badge)
![Jetpack%20Compose](https://img.shields.io/badge/Jetpack%20Compose-4285F4?style=for-the-badge&logo=jetpackcompose&logoColor=white)
![Prettier](https://img.shields.io/badge/Prettier-F7B93E?style=for-the-badge&logo=prettier&logoColor=black)

</div>

## 🗂️ License

Inami is released under the GNU General Public License v3.0
(GPLv3), which can be found [here](LICENSE)
