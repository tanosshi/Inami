# How Inami is built

A map of the code for people who are new to it. To set up the project and send a change, read [CONTRIBUTING.md](CONTRIBUTING.md).

You do not need to understand all of Inami to change one part of it. Read [the big picture](#the-big-picture) and [things that will confuse you](#things-that-will-confuse-you), then jump to the row you need in [where to change what](#where-to-change-what).

## The big picture

Inami is one Android app split into Gradle modules. Most features pass through the same layers:

```text
Screen (Compose)          feature/*
  calls
ViewModel                 feature/*
  uses an interface
Repository interface      core/common
  Hilt supplies the implementation
Repository                core/data, or provider/* for online sources
  reads and writes
Database, files, network  core/database, core/network, core/metadata
```

Data comes back up as Kotlin flows, so a screen updates by itself when the data under it changes.

**Hilt** connects the layers. When a class asks for `MusicRepository` in its constructor, a Hilt module decides which class it gets. Those modules live in the `di` packages.

## Modules

`settings.gradle.kts` has the full list.

### App and screens

| Module | What it does |
| --- | --- |
| `app` | Startup (`InamiApplication`), the activity that hosts the main screens (`MainActivity`), manifest, and build variants. |
| `feature/shell` | Navigation, every settings screen, first-time setup, head gestures, and artist pages. The largest module. |
| `feature/library` | Home, library lists, albums, folders, and playlists. |
| `feature/player` | Full-screen player, queue, and player looks. |
| `feature/lyrics` | Lyrics screens and floating lyrics. |
| `feature/streaming` | Online search and downloads. |
| `feature/profile` | Last.fm profile and comments. |
| `feature/widget` | Home screen widgets and Widget Studio. |

### Shared code

| Module | What it does |
| --- | --- |
| `core/model` | Plain data classes and settings. No Android code. |
| `core/common` | Repository interfaces and small shared tools. |
| `core/designsystem` | Theme, motion, haptics, and reusable UI components. |
| `core/database` | Room database, queries, and migrations. |
| `core/data` | Most repository implementations, library scanning, settings storage, and background workers. |
| `core/playback` | Media3 player and service, queue, equalizer, crossfade, and Smart Shuffle. |
| `core/external-audio` | C++ audio code: USB DAC output, resampling, and DSD. |
| `core/metadata` | Fetches covers, lyrics, genres, and translations. |
| `core/network` | HTTP rules, rate limits, and the Last.fm API. |
| `core/remote` | Controls and plays music from another device that runs Inami. |
| `core/ambience` | Background sounds, such as rain. |
| `core/provider-api` | The empty slots that online sources plug into. |
| `core/diagnostics` | Performance recording for special builds. |

### Online sources

| Module | What it does |
| --- | --- |
| `provider/youtube` | YouTube and YouTube Music. Also holds `StreamingRepositoryImpl`, which picks between all streaming sources. |
| `provider/newpipe` | Shared NewPipeExtractor setup for YouTube and SoundCloud. |
| `provider/soundcloud`, `provider/spotify`, `provider/soulseek` | One service each. |
| `provider/scrapers` | Extra sources for lyrics, translations, covers, and comments. |

Shared code must keep working when no provider is installed. This is why some constructors take an `Optional<...>`: the slot can be empty.

`build-logic` holds the shared Gradle setup, and `baselineprofile` holds startup and scrolling benchmarks.

## Follow a feature

Reading one of these from start to finish is the best way to learn the project.

### You tap a song and it plays

1. A ViewModel in `feature/*` calls `setQueue(...)` and `play()` on `PlayerController`. The interface is in `core/common`.
2. `PlayerControllerImpl` in `core/playback` sends that to the playback service through a Media3 `MediaController`.
3. `InamiPlaybackService` owns the player, so music continues when the app is closed. `InamiPlayerFactory` builds that player with the volume, normalization, and equalizer steps.
4. The sound goes to Android, or to `core/external-audio` for direct USB DAC output.
5. Screens watch `PlayerController.state` to show what is playing.

### You search online and play a result

1. `SearchViewModel` in `feature/streaming` calls `StreamingRepository.search(...)`.
2. `StreamingRepositoryImpl` in `provider/youtube` asks the sources and combines their results.
3. A search result has no audio address yet. Inami looks one up ("resolves" it) for the song you tap, and may prepare likely songs early.
4. From there it plays like any other song.

Audio addresses expire, and services change without warning. When streaming breaks, first check whether the service changed.

### Your music appears in the library

1. `LibraryRepositoryImpl` in `core/data` starts `LibraryScanWorker`.
2. `MediaStoreScanner` reads Android's own music index. `SafScanner` reads the folders the user picked.
3. `LibraryIndexer` compares the result with the database and saves what changed.
4. Library screens watch the database and update.

## Where to change what

| I want to change | Start here |
| --- | --- |
| Colors, shapes, or animations everywhere | `core/designsystem` |
| A shared component, such as an empty state | `core/designsystem`, in the `component` package |
| Bottom or top navigation | `feature/shell`, in the `shells` package |
| Which screen opens | `NavKeys.kt` and `InamiNavDisplay.kt` in `feature/shell` |
| A settings page | `feature/shell`, in the `settings` package |
| The player screen | `NowPlayingScreen.kt` in `feature/player`. `PlainPlayer.kt` and `GlassPlayer.kt` hold the other layouts. |
| Playlists | The `playlist` package in `feature/library`, then `PlaylistRepositoryImpl` in `core/data` |
| How lyrics look | `feature/lyrics` |
| Where lyrics come from | `LyricsFetcher.kt` in `core/metadata`, and `provider/scrapers` |
| Crossfade | `core/playback` |
| Queue, shuffle, or streaming | The `controller` package in `core/playback`. Each file handles one job, such as `StreamLoader.kt` or `SongRadio.kt`. |
| The equalizer | The `audio/equalizer` package in `core/playback`. Its screen is in `feature/shell`. |
| Library scanning | The `scan` package in `core/data` |
| Widgets | `feature/widget` |
| A library version | `gradle/libs.versions.toml` |

### Add a screen

1. Add a key to `NavKeys.kt`.
2. Add an `entry<YourKey>` to `InamiNavDisplay.kt`.
3. Put the screen and its ViewModel in the feature module they belong to.

### Add a setting

A setting passes through several files. Search for `crossfadeDurationMs` (ignore upper and lower case) to see a complete example.

1. `AppSettings.kt` in `core/model`: the value and its default.
2. `SettingsDataStore.kt` in `core/data`: the storage key, and how it is read and written.
3. `SettingsBackupKeys.kt` in `core/data`: which backup group it belongs to. A test fails if you forget this.
4. `SettingsRepository.kt` in `core/common`, and `SettingsRepositoryImpl.kt` in `core/data`: the function that changes it.
5. `SettingsViewModel.kt` and the right page in `feature/shell`: the control people see.
6. `SettingsSearchIndex.kt` in `feature/shell`: so settings search can find it.

### Change the database

1. Change the entity in `core/database`.
2. Raise `version` in `InamiDatabase.kt`.
3. Write a migration and add it to `ALL_MIGRATIONS` in `Migrations.kt`.
4. Build, then commit the new file in `core/database/schemas` too.

Without a migration, the app crashes for everyone who updates. Test by updating an older install that has music in it, not only with a fresh install.

## Things that will confuse you

- **Package names do not always match modules.** `com.tanos.inami.data` exists in both `core/common` (interfaces) and `core/data` (implementations), and `core/metadata` uses `com.tanos.inami.data.metadata`. Trust the folder, not the import.
- **"Go to definition" stops at an interface.** Use "Go to implementation" in Android Studio to reach the real code.
- **Some repositories have a `@LocalBackend` version.** Screens normally get a version that follows the selected device, which can be another phone. `@LocalBackend` always means this device. Background work on the local library must use it.
- **There are two types called `LyricsSource`.** The one in `core/model` is the user's setting. The one in `core/metadata` is a place that lyrics come from.
- **Settings are not all in one place.** The screens are in `feature/shell`, but the values are in `core/model` and `core/data`.

Goodluck soldier!
