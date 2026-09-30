# Project structure

Inami is an Android music player using Jetpack Compose, Hilt, Room, and Media3. Package root: `com.tanos.inami`. The Windows implementation is archived on `desktop-kmp`.

## Modules

| Module | Responsibility |
|---|---|
| `:app` | Application/activity entry points, startup, manifest and packaging. |
| `:core:model` | Kotlin models, Remote protocol DTOs and URI contracts, layout and path value types. |
| `:core:common` | Android utilities, haptics, coroutine helpers, repository/service contracts and portable parsing. |
| `:core:designsystem` | Compose theme, Android font resources, reusable visual components and backend UI policy. |
| `:core:database` | Room entities, DAOs, database setup, migrations and exported schemas. |
| `:core:network` | HTTP clients, NewPipe, streaming providers and Soulseek. |
| `:core:metadata` | Metadata fetching, enrichment, translation, artwork and tag reading/writing. |
| `:core:data` | Android repository implementations, MediaStore/SAF scanners, downloads and settings persistence. |
| `:core:playback` | Media3 controller/service, queue, waveform and tempo analysis. |
| `:core:external-audio` | Native external audio engine; do not edit its source or generated `.cxx` output. |
| `:core:remote` | Android Remote host/client, discovery, pairing, transport, cache, sync, backend repositories and reusable device UI. |
| `:feature:shell` | Android navigation, adaptive shell, settings, Remote settings and artist details. |
| `:feature:library` | Library browsing, playlists, home dashboard and reusable library content. |
| `:feature:player` | Player screens, progress controls, queue and sleep timer UI. |
| `:feature:lyrics` | Lyrics screen, embedded lyrics and floating overlay. |
| `:feature:streaming` | Online search and streaming UI. |
| `:feature:profile` | Profile and listening statistics. |

Android modules use `src/main`, `src/test` and, where needed, `src/androidTest`. `:core:model` is a Kotlin/JVM library consumed only by the Android application. There are no KMP source sets or desktop application modules.

## UI and state

`MainActivity` renders `InamiAppContent`, which owns Android navigation and Hilt ViewModels. Feature routes collect lifecycle-aware state and render reusable composables from their feature or design-system module. `RemoteChrome` provides device selection, pairing and playback handover around these screens. Backend UI policy lives in `core:designsystem` to avoid a dependency cycle with Remote UI.

## Remote and persistence

Remote host/client implementations live under `core/remote/src/main/kotlin/com/tanos/inami/remote`; Android wiring is under `remote/android`. Remote protocol and model contracts live in `core:model`. The local library uses `inami.db`, with migration schemas in `core/database/schemas`. Other devices' mirrored libraries use a separate `inami_remote_cache.db`.

## Build and validation

- `build-logic/`: Android convention plugins.
- `gradle/libs.versions.toml`: dependency versions and aliases.
- `android-skills/`: Android development guidance.
- `tools/benchmark_library_queries.py`: library query benchmark.
- Build: `./gradlew :app:assembleDebug` or `.\gradlew.bat :app:assembleDebug` on Windows.
- Tests: `:core:model:test`, module `testDebugUnitTest` tasks, and device `connectedDebugAndroidTest` tasks.
