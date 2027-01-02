# Yomzan Android compatibility checks

This is a manual test plan. A configured Android version does not mean that version has passed.

## Running on GitHub Actions

Once the [workflow](../.github/workflows/android-compatibility.yml) is on the default branch, open **Actions → Android compatibility → Run workflow**. Select a trusted revision, choose coverage and leave the extra layouts enabled for a UI review. Pushes, pull requests and release tags do not start these jobs.

| Coverage | Requested Android images |
| --- | --- |
| `quick` (default) | Android 8.0, 15 and [17](https://developer.android.com/about/versions/17/setup-sdk) (API 26, 35 and 37) |
| `stable` | Every integer API from 26 through 37, including 27 and 32 |
| `preview` | [Android 18 preview](https://developer.android.com/about/versions/18/get?hl=en), subject to SDK image availability |
| `all` | Stable matrix plus the preview job |

Up to three jobs run concurrently. Each job uses JDK 17 and a fresh GitHub-hosted Linux emulator. The [runner script](../.github/scripts/android-compatibility.sh) checks the installed Android version. Missing images, boot failures, empty test runs and missing screenshots fail the job. Inspect the failed step before attributing a failure to the app.

The workflow enables Intel ABIs for its temporary debug build with `-PyomzanEmulator=true`. It does not use release keys, publish APKs or change the ARM64 release target. Existing CI and signed release workflows remain separate.

## Scenarios

| Profile | Display in dp | Font | Animations | What to check |
| --- | --- | --- | --- | --- |
| Denied | 360 × 800 | 100% | On | Welcome and Usage Access explanation. Continue stays unavailable. |
| Phone | 360 × 800 | 100% | On | Granted access, onboarding, all four tabs, Intelligence opt-in on the disposable emulator, dashboard screenshot, appearance and activity recreation. |
| Compact (optional) | 320 × 640 | 130% | Off | Same flow with narrow navigation, large labels and scrolling. |
| Tablet (optional) | 960 × 600 landscape | 150% | Off | Same flow with side navigation, wider settings and the two-pane Intelligence dashboard. |

The [activity test](../app/src/androidTest/java/io/yomzan/app/compatibility/CompatibilityTest.kt) starts each profile with empty app storage. The script sets Usage Access on the emulator. The test switches between light, dark, AMOLED and, on API 31+, dynamic color. It expands Storage and privacy without erasing history and verifies the saved theme after activity recreation.

The existing instrumentation suite also runs on the standard phone. It includes keyboard interactions, reporting, tracking, backup, PDF export and widget UI tests. The emulator runs offline to avoid live update prompts.

## Reading results

- Check the job summary for the image, actual OS, CPU and counts by scenario. Skipped tests provide no evidence of a pass. Comparisons that require yesterday's screen time or network counters can skip on a fresh emulator.
- Open the corresponding `android-*-reports` artifact within seven days. Review the text logs and compare screenshots for clipped text, obscured controls, overlap and incorrect insets. Screenshots require visual review.
- Record the commit, device, Android version and failed step when reporting a regression. Keep personal usage records out of public reports.

## Physical device checks

Use an ARM64 release on representative devices such as Pixel, Samsung One UI, Xiaomi HyperOS and Oppo ColorOS. Record each model and software version separately.

- Deny, grant, revoke and restore Usage Access in system settings. Confirm that tracking status follows each change.
- Compare a completed IST day of app sessions and Wi-Fi and SIM traffic against Android counters for the same interval. Check hotspot attribution where exposed, removed apps, and history across reboot and battery restrictions.
- Check gesture and three-button navigation, keyboard and TalkBack access, display scaling, split screen, rotation and foldable resizing.
- Verify launcher widget resizing and refresh, file pickers, backup and restore, app lock, and signed upgrades with existing data.

Emulators cannot certify vendor firmware, carrier accounting, background restrictions or release signing.
