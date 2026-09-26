# Project structure

Inami is a Kotlin Multiplatform music player. Android and Windows share most logic and a large part of the UI
through the `:shared` module. Package root: `com.tanos.inami`.

## Modules (`settings.gradle.kts`)

| Module | Kind | Role |
|---|---|---|
| `:app` | Android application | Hilt entry points (`InamiApplication`, `MainActivity`), app manifest, startup tasks. |
| `:desktopApp` | JVM application | Windows entry (`Main.kt`) and manual dependency wiring (`DesktopRuntime.kt`). |
| `:shared` | KMP library (Android + JVM) | Shared contracts, models, Room database, Compose screens, desktop implementations, Inami Remote. |
| `:core:model` | Kotlin library | Re-exports `:shared` models (`api(project(":shared"))`). |
| `:core:common` | Android library | Common Android helpers. |
| `:core:designsystem` | Android library | Android theme and components. |
| `:core:database` | Android library | Android Room setup, DAOs module, migrations, schemas (`core/database/schemas`). |
| `:core:data` | Android library | Android repositories and scanners (MediaStore, SAF, streaming, Soulseek, Last.fm, metadata). |
| `:core:playback` | Android library | Media3 player (`PlayerControllerImpl`, `InamiPlaybackService`, `InamiMediaSourceFactory`). |
| `:core:external-audio` | Android library + native (CMake) | External audio engine. Do not edit its source or `.cxx` output. |
| `:core:metadata` | Android library | Tag reading and writing. |
| `:core:network` | Android library | Network clients (Soulseek, providers). |
| `:core:remote` | Android library | Inami Remote **Android host**: `remote/android/*` (host controller, library source, NSD, pairing, folder resolver). |
| `:feature:shell` | Android feature | Android shell (`InamiApp.kt`), navigation (`nav/InamiNavDisplay.kt`, `TopLevelBackStack.kt`), Android settings route, Android Remote settings ViewModel. |
| `:feature:player`, `:feature:library`, `:feature:lyrics`, `:feature:streaming`, `:feature:profile` | Android features | Android screens and Hilt ViewModels. Many render shared composables from `:shared`. |

## `:shared` source sets

| Source set | Targets | Contents |
|---|---|---|
| `commonMain` | Android + JVM | Models (`model/`), repository contracts (`data/`), Room database and DAOs (`database/`), design system (`designsystem/`), shared screens (`feature/*`), desktop app shell (`app/`), Remote protocol, session, sync, cache, backend and UI (`remote/*`). |
| `jvmCommon` | Android + JVM | OkHttp and Ktor code: Remote client transport (`remote/okhttp`), host server (`remote/server`), pairing and tokens (`remote/auth`), host folder tree (`remote/host`). |
| `androidMain` | Android | Small Android helpers (haptics, language, input). |
| `jvmMain` | Windows / JVM | Desktop implementations (`data/Desktop*`, vlcj player), desktop Remote client (`remote/desktop`, `remote/discovery`, `remote/cache`, `remote/backend`). |
| `jvmTest` | JVM | All shared tests, including every Remote test (`remote/*`, `app/*`, `feature/shell/settings/*`). |

## UI paths

- **Desktop:** `desktopApp/.../Main.kt` → `AdaptiveInamiApp` → `InamiApp` (`shared/.../app/BackendInamiHost.kt`,
  device controls and `BackendScope`) → `BackendInamiApp` (`shared/.../app/InamiApp.kt`) → shared feature screens.
  Dependencies are `AppDependencies`, built by `DesktopRuntime`.
- **Android:** `app/.../MainActivity.kt` → `InamiAppContent` (`feature/shell/.../InamiApp.kt`) → Android nav
  host → Hilt ViewModels in `feature/*` → shared composables where available. Settings use the shared
  `SettingsScreen` through `AndroidSettingsRoute`.

## Inami Remote

| Concern | Location |
|---|---|
| Protocol DTOs, errors, version | `shared/src/commonMain/.../remote/protocol` |
| Session manager, backend keys, backend services | `shared/src/commonMain/.../remote/session` |
| Client cache (separate `inami_remote_cache.db`) | `shared/src/commonMain/.../remote/cache` (+ `jvmMain` builder) |
| Sync coordinator, revision planner | `shared/src/commonMain/.../remote/sync` |
| Remote repositories and player | `shared/src/commonMain/.../remote/backend` |
| Device selector, pairing, device detail UI | `shared/src/commonMain/.../remote/ui` |
| Remote settings UI | `shared/src/commonMain/.../feature/shell/settings/remote` |
| Host contracts, access policy, redaction | `shared/src/commonMain/.../remote/host` |
| Host server, routes, events | `shared/src/jvmCommon/.../remote/server` |
| Host catalog and mutations shared by both hosts (`RoomRemoteLibrarySource`, `RoomRemoteCommandGateway`) | `shared/src/jvmCommon/.../remote/host` |
| Audio sessions and ranges (host side) | `shared/src/jvmCommon/.../remote/audio` |
| Play here: sources, resolver, reporter, player actions | `shared/src/commonMain/.../remote/backend/playhere` (+ `jvmCommon` for the matcher, local copy, online and saved copies) |
| Player UI for Play here and handover | `shared/src/commonMain/.../app/PlayHereUi.kt`, `app/BackendInamiHost.kt`, `remote/session/RemoteHandover.kt` |
| Android host | `core/remote/src/main/kotlin/com/tanos/inami/remote/android` |
| Windows host | `shared/src/jvmMain/.../remote/host/desktop` |
| Desktop client wiring | `shared/src/jvmMain/.../remote/desktop`, `desktopApp/.../DesktopRuntime.kt` |

Design and status docs are in `docs/`: `remote_kmp_source_map.md`, `remote_kmp_migration_result.md`, and the
current plan `remote_play_here_and_parity_plan.md`.

## Other folders

| Path | Purpose |
|---|---|
| `build-logic/` | Gradle convention plugins (`inami.android.*`). |
| `gradle/libs.versions.toml` | Version catalog. |
| `android-skills/` | Android guidance used by agents (Compose adaptive and theming, Navigation 3, performance). |
| `tools/` | Desktop smoke, benchmark and profiling scripts and fixtures. |
| `commonMain/androidx/navigation3/ui/NavDisplay.kt` | A tracked navigation3 source copy at the repository root, not part of any module source set. |
| `docs/` | Design, validation and planning documents. |
