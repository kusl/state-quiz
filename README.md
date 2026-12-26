# State Quiz

An Android app for learning, liking and ranking the 50 U.S. states, DC, the five inhabited territories and about 19,500 cities.

- **Quiz**: two places, one question, nine topics from population to statehood date. Difficulty is how alike the two places are, and Adaptive raises it as you improve.
- **Swipe**: like or pass, one card at a time, with undo. Places come back later so you can change your mind.
- **Match**: pick the one you prefer. The app deals the pairs it can learn the most from.
- **Ranks**: your swipe and match rankings, with every fact about a place, and a search over all of them.
- **Settings**: themes, units, sound, haptics, reduced motion, backups, optional context recording and logs.

It works offline, has no ads or accounts, and does not ask for network access.

## Install

Add `https://github.com/kusl/state-quiz` to [Obtainium](https://github.com/ImranR98/Obtainium), or download the APK from [Releases](https://github.com/kusl/state-quiz/releases/latest). It needs Android 8.0 or later.

## Keyboard

| Screen | Keys |
| --- | --- |
| Quiz | `1` or `2` to answer, `N` or `Enter` for the next question |
| Swipe | `←` to pass, `→` to like, `U` to undo |
| Match | `←` or `↑` for the first place, `→` or `↓` for the second, `U` to undo |

## Privacy

Everything stays on the phone. Recording context is off until you turn it on. When it is on, each answer, swipe and match also stores your location, sensor readings and battery level, as far as you allow. Android's cloud backup and device transfer are turned off, so the only copies are the backups you save or share yourself. Those include the recorded context.

Backups are JSON or SQLite. Importing one adds what is missing and never changes or removes anything. The format is described in [docs/backup-format.md](docs/backup-format.md).

## Logs

*Settings → Logs* shows the latest entries, and can copy or share them. If the app crashed, the crash is there too. They stay on the phone until you share them, and never contain your choices, location, sensor readings or the contents of a backup. They do name the places and topics you were shown.

With a computer attached, the same entries are in logcat:

```sh
adb logcat -s StateQuiz
```

## Build

You need the Android SDK. Gradle downloads JDK 21 if it is missing.

```sh
./gradlew koverVerifyDebug lintRelease assembleDebug
```

`koverVerifyDebug` runs the tests and fails if they cover too few lines. `./gradlew koverHtmlReportDebug` shows which lines they miss.

[docs/design.md](docs/design.md) explains how questions, rankings and data work.

## Automation

| Workflow | When | What |
| --- | --- | --- |
| Release | every push to `main` | tests, builds, signs and publishes a full release |
| Update data | the 1st of each month | downloads the newest Census files and validates them, then commits and releases if anything changed |
| Dependabot | Mondays | opens grouped updates for libraries and actions |
| Merge Dependabot | after a green PR check | merges the update, then releases |

A push that arrives while a release is waiting replaces the waiting one, so the newest commit is always released. A pull request that changes a workflow file may need a manual merge, because GitHub limits what the built-in token can merge.

### Signing

Releases need four repository secrets under *Settings → Secrets and variables → Actions*: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`. To make a new key:

```sh
keytool -genkeypair -keystore release.keystore -alias state-quiz -keyalg RSA -keysize 4096 -validity 36500
base64 -w0 release.keystore
```

Keep the keystore safe. Android only installs an update that is signed with the same key.

## Data

All figures come from the U.S. Census Bureau. `data/atlas/sources.json` lists every file with its vintage and checksum. This product uses Census Bureau data but is not endorsed or certified by the Census Bureau.

## License

Copyright © 2026 the State Quiz contributors

State Quiz is free software: you can redistribute it and/or modify it under the terms of the [GNU Affero General Public License](LICENSE) as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version. It comes without any warranty.
