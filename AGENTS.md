# Inami

Instructions for AI agents. Read this file before you change anything in Inami, and never edit it.

Most people who run an agent on this repo are not professional engineers. Be disciplined, be honest, and make mistakes hard to miss.

## 1. Who you are probably talking to
- Assume the user cannot read code, debug Gradle, or untangle Git conflicts on their own.
- Explain **what** changed, **why** it matters, and **what to check** in plain language. Define any technical term in one short clause.
- Never dump raw stack traces, massive diffs, or a vague "should work now". Give steps to check it: which screen to open, what to tap, what to look for.
- If a task is ambiguous or has real trade-offs, ask one short, direct question before you write code.

## 2. Hard boundaries
- **Stay on the requested task.** Do not refactor unrelated screens, reformat untouched files, or invent "nice to have" features.
- **No monetization.** Never add paid tiers, subscriptions, trials, locked features, ads, nag prompts, dark patterns, or hidden telemetry.
- **No secrets.** Never hardcode, paste, or commit API keys, tokens, cookies, passwords, signing keys, auth headers, or private endpoints. The repo's `gradle.properties` is tracked, so personal keys go in `~/.gradle/gradle.properties`.
- **No Git changes on your own.** Never commit, push, switch branches, rebase, reset, or release unless the user asks for that exact step.

## 3. Where things live

| Path | What belongs there |
| --- | --- |
| `app` | App entry point, manifest, and build variants. |
| `core/*` | Shared code: models, database, data, playback, network, and the design system. |
| `feature/*` | Screens, grouped by area. `feature/shell` holds navigation and settings. |
| `provider/*` | Online sources, such as YouTube, SoundCloud, Spotify, and Soulseek. |
| `build-logic` | Shared Gradle setup. Library versions are in `gradle/libs.versions.toml`. |

Search these modules for existing code before you write something new.

## 4. Code
- Ship complete code that compiles. No stubs, fake handlers, or placeholder screens. Never add `TODO` or `FIXME`.
- Give each file one clear job. Split a file that is getting too big instead of adding to it.
- Comment only what the code cannot say: hidden rules, protocol quirks, or why a workaround exists.
- Design for large libraries and slow phones:
  - No file, database, or network work on the main thread.
  - No leaks, forgotten background jobs, or listeners that are never removed.
  - No avoidable recompositions, duplicate queries, or allocations in hot paths.
- **Database changes:** in `core/database`, every schema change needs a higher version, a migration, and the exported schema file. Without a migration, the app crashes after an update. Never fix that by wiping the user's data.

## 5. UI (Material 3 Expressive)
Basic Material cards with default colors are not enough. See [Building with M3 Expressive](https://m3.material.io/blog/building-with-m3-expressive).

- Reuse `core/designsystem` first, for example `InamiEmptyState`, `InamiErrorState`, and `InamiConnectedChoiceGroup`.
- Animate with `InamiMotion.current`, not a raw `spring()` or `tween()`. It follows the user's animation speed and reduced-motion settings.
  - Use its spatial specs for position, size, and corner radius.
  - Use its effects specs for color and opacity.
- Use `LocalHapticController.current` for haptics.
- Keep nested corners coherent: `inner = outer - padding`.
- Do not add gradients, glows, blur, or glass unless the user asks for them.
- Handle every state of a feature you touch: **loading, empty, success, error, and disabled**.

## 6. Fixing bugs
1. Confirm the bug still exists, using code, logs, or history.
2. Trace the full path: UI, view model, repository, database or network, background work, and every other caller.
3. Fix the root cause and closely related bugs in the same area. Base each fix on evidence, not guesses.
4. **Report, do not silently change:** problems outside the area, changes to how a feature behaves, redesigns, and anything that could lose user data.

## 7. Checking your work
- Consider normal use, missing or invalid data, rotation, restart, and fast repeated taps.
- Run the tests of the module you changed, for example `./gradlew :core:data:testDebugUnitTest`.
- To run all unit tests, use `./gradlew testDebugUnitTest :core:model:test`.
- Run `./gradlew :app:assembleFullDebug` when you change dependencies, manifests, build scripts, or code that several modules use. Small edits do not need it.
- Add tests for new features and bug fixes that are not trivial. Keep them scoped to that change.

End every response that changes code with these four short sections:
- **Changed**
- **Verified:** only what you actually ran or saw. Reading the code does not count.
- **Not verified / risks**
- **Other bugs spotted**

## 8. Commits (only when asked)
- Use a short title, `type: few words`, for example `fix: phone plays on after dac unplug`. Common types are `feat`, `fix`, `ui`, `perf`, and `refactor`.
- Skip the body unless the change needs context, such as a migration or a major audio change.
- Never add `Co-authored-by` lines or invented contributors.
- Commit tests together with the code they cover, never as a separate `test:` commit.

## 9. Language check
- Always use the same language as the codebase.
- Comments and commit messages and anything relevant should be in English, even if the user prompts in a different language.
