# Contributing to Inami

Thanks for wanting to help out with Inami! Contributions are always welcome. Please read these guidelines before you open a pull request.

Found a security problem? Do not open a public issue. Follow [SECURITY.md](SECURITY.md) instead.

New to the code? [ARCHITECTURE.md](ARCHITECTURE.md) shows how Inami is built and which file to open for a change.

## Requirements

- **Android Studio**, latest stable version preferred
- **JDK 21**
- **Android NDK and CMake**, for the C++ audio code. If the first build says they are missing, install them in Android Studio under **SDK Manager > SDK Tools**
- **An Android device or emulator**, Android 13 or later recommended (the app itself supports Android 8 and up)
- **Git**
- **More than 8 GB** of free space, and **16 GB** of RAM recommended
- **For Last.fm** (optional): a Last.fm [Pro account](https://www.last.fm/pro) and your own [API key and shared secret](https://www.last.fm/api/account/create)

## Getting started

1. Fork the repository, clone your fork, and open the project in Android Studio.
2. Build the app once from the project root. On Windows, use `.\gradlew` instead of `./gradlew`.

   ```bash
   ./gradlew :app:assembleFullDebug
   ```

   The first build downloads about 3 GB of dependencies. Later builds are much faster.
3. **Working on Last.fm?** Add your key and secret to `~/.gradle/gradle.properties` in your home folder:

   ```properties
   lastfm.apiKey=your_api_key
   lastfm.sharedSecret=your_shared_secret
   ```

   Do not use the `gradle.properties` inside the project. Git tracks that file, so your key could end up in a commit.

Discord Rich Presence needs no setup. Inami's application ID is already in the code.

## Making changes

1. **Create a branch** with a descriptive name, like `feature/new-feature` or `fix/bug-name`.
2. **Reuse before writing.** Check if the codebase already has something similar.
3. **Test your change on a device or emulator.** If it stutters on a fast phone, it will be worse on a slow one, so keep tweaking until it's smooth.
4. **Run the unit tests.** Pull request builds do not run them for you.

   ```bash
   ./gradlew testDebugUnitTest :core:model:test
   ```

5. **Keep secrets out of the repository.** Check that you aren't committing API keys, cookies, passwords, or other sensitive info.
6. **Use short commit titles** with a prefix, like `feat: add new feature` or `fix: resolve crash`.
7. **Push the branch to your fork** and open a pull request to `main`. Say what changed and how you tested it, and add screenshots for UI changes.

## Build tasks

| Task | What it does |
| --- | --- |
| `:app:assembleFullDebug` | Builds the debug app. Use this for daily work. |
| `:app:installFullDebug` | Builds the debug app and installs it on a connected device. |
| `:app:launchFullDebug` | Builds, installs, and opens the debug app. |
| `:app:build` | Builds every app variant and runs lint. Very slow, and it does not run the other modules' unit tests. |

### Performance work only

The tester build has its own app ID (ending in `.testers`), performance diagnostics, and the Performance lab for stress tests.

| Task | What it does |
| --- | --- |
| `:app:assembleFullQa` | Builds the tester app. |
| `:app:installFullQa` | Builds the tester app and installs it on a connected device. |
| `:app:launchFullQa` | Builds, installs, and opens the tester app. |

## Using AI

Using AI tools is totally fine here, as long as you follow a few ground rules:

- Use AI to **support** your workflow, not replace it.
- **Review and test everything yourself** before you commit. AI-generated code has to meet the same standards as human-written code, and having the AI review its own output doesn't count.
- **You're responsible** for whatever code you submit.

## Licensing

Inami is licensed under the **GPLv3**. By contributing, you agree that your changes fall under the same license.
