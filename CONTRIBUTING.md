# Contributing to Yomzan

Start with a [bug report or feature request](https://github.com/zer0k7/Yomzan/issues/new/choose), or send a focused pull request for a fix. An example using invented data is especially useful for tracking issues. For sensitive reports, follow [SECURITY.md](SECURITY.md). Please read the [code of conduct](CODE_OF_CONDUCT.md).

## Set up the project

Install JDK 17 and Android SDK Platform 35 with the Android SDK Build Tools. Point Android Studio or `ANDROID_HOME` at the SDK. Fork the project, clone your fork and open the directory containing `settings.gradle.kts`. Use the included Gradle wrapper.

| Task | Linux or macOS | Windows PowerShell |
| --- | --- | --- |
| Unit tests | `bash ./gradlew testDebugUnitTest` | `.\gradlew.bat testDebugUnitTest` |
| Android lint | `bash ./gradlew lint` | `.\gradlew.bat lint` |
| Release build | `bash ./gradlew assembleRelease` | `.\gradlew.bat assembleRelease` |

CI runs these checks on pushes and pull requests. A clean checkout builds an unsigned release without signing credentials. Use [GitHub Releases](https://github.com/zer0k7/Yomzan/releases) for official signed APKs. Never include a signing key, local configuration, APK or personal usage record in a contribution.

## Find the code

| Path | Responsibility |
| --- | --- |
| [domain](app/src/main/java/io/yomzan/app/domain) | Usage math, report selection, billing cycles and use cases |
| [data](app/src/main/java/io/yomzan/app/data) | Android counters, Room snapshots, preferences, repositories and exports |
| [ui](app/src/main/java/io/yomzan/app/ui) | Compose screens, Material 3 themes, ViewModels and widgets |
| [core](app/src/main/java/io/yomzan/app/core) and [worker](app/src/main/java/io/yomzan/app/worker) | Time utilities, update checks and scheduled sync |
| [Unit tests](app/src/test) and [device tests](app/src/androidTest) | Local calculations and Android integration |
| [docs](docs) and [assets](assets) | Project website, user guide and README artwork |

Keep app code in Kotlin and preserve `io.yomzan.app`, Android 8.0 compatibility and IST day boundaries. Put user-facing text in [strings.xml](app/src/main/res/values/strings.xml). Keep system queries off the main thread. Avoid logging usage data or adding permissions for unrelated features.

## Check your change

- **Calculations** — Include a regression test with a small input and the expected result. Consider missing days, midnight IST, short months and an uninstalled app.
- **Network counters** — On a test device, compare the same completed IST day and network. [NetworkCounterDeviceTest](app/src/androidTest/java/io/yomzan/app/data/NetworkCounterDeviceTest.kt) compares upload and download totals with Android. It skips without Usage Access or traffic on the previous day. Check hotspot attribution and app removal separately.
- **UI** — Try a narrow screen, larger text, touch, keyboard navigation and reduced motion. Review light, dark, AMOLED and dynamic color. Use synthetic data in before and after images.
- **Exports** — Compare the selected apps, network, dates, hour and totals with the saved file. Confirm that saving and sharing are separate actions.

Describe your test environment and any checks you skipped in the pull request. Leave version bumps and release notes to the release change.

## How releases work

For a release, maintainers increment the version code, choose a semantic version and update [RELEASE_NOTES.md](RELEASE_NOTES.md). Keep the four headings and the `<!-- signed-apk -->` marker. The updater displays up to three short bullets from each of the first two sections.

For a matching version tag, the [release workflow](.github/workflows/release.yml) builds the signed ARM64 APK, checks its signature, package and version, then [renders](.github/scripts/render-release-notes.sh) the size and checksums into the runner’s copy of the notes. It publishes the APK and both checksum files together.
