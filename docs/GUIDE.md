# Using Yomzan

[Home](../README.md) · [Troubleshooting](../SUPPORT.md) · [Privacy](../PRIVACY.md)

Yomzan groups activity by Indian Standard Time (UTC+05:30), even if your phone uses another time zone. Each day begins at midnight IST. A custom range includes both dates.

## Screen time

In **Timeline**, pick a year, then a month and a day. Tap an hour to see the apps used during that hour. Android keeps detailed events for a limited time, so a saved day can have a total even when its hourly breakdown is unavailable.

When several apps are visible, Yomzan follows the most recently resumed app. Unlocks come from Android keyguard events.

In **Analytics**, choose today, the last 7 or 30 days, or a custom range. Search by name or package, select a category or compare two apps. **What changed** pairs dates with the preceding period of the same length. It skips today while it’s in progress and excludes a pair if either day has no records. Check the number of compared days alongside the result.

Under **Settings → App goals and timers**, choose an app and set a daily goal in minutes. Clear the field and save to remove the goal. Yomzan tracks the time remaining. For an enforced limit, use **Open Android app timer** where your device supports it. Android manages that timer on its own schedule.

## Data usage

**Data** combines bytes received and sent. Choose **Day**, **Week**, **Month** or **Cycle**, then select a network or app. Open an app to see uploads and downloads. The overnight breakdown covers midnight to 07:00 IST.

| Reading | How to interpret it |
| --- | --- |
| All | Mobile plus Wi-Fi. Android can count traffic without assigning it to a visible app. When several packages share one Android user ID, Yomzan shows their combined traffic under the first package Android returns. |
| Hotspot | Traffic Android attributes to tethering. If 2 GB of a 5 GB mobile total went through the hotspot, the total is still 5 GB. The breakdown can’t identify connected devices or their apps. |
| Removed Apps | Saved usage remains in totals after you uninstall another app. If Android supplies only a combined figure, Yomzan can’t recover individual names from it. |
| Prefer Wi-Fi | Highlights mobile traffic from apps you mark. It leaves Android network access unchanged. |

Android can publish counters late. Compare the same network and dates in IST before investigating a discrepancy. Your carrier determines the amount billed.

## Mobile plans

Open **Settings → Mobile plan** or **Data → Cycle → Edit plan**. Enter the start date, renewal interval and allowance. **Today** includes mobile traffic since midnight IST, including usage before you saved the plan.

| Interval | Example |
| --- | --- |
| 1 month | A 31 January start renews on 28 February in a non-leap year, then on 31 March. |
| 28 days | A 1 April start covers 1–28 April and renews at midnight on 29 April. |

**Month** always follows the calendar. Changing the plan recalculates cycles without deleting daily records. The balance covers mobile usage across all apps, even with an app filter active. The suggested daily allowance includes today. Enter a download size in MB or GB to estimate the balance afterward.

**Low data warning** is off by default. If enabled, Yomzan checks during normal sync and can send one silent warning per cycle when mobile usage reaches 90%. Dismissing it or toggling the setting won’t repeat the warning for the same cycle. Tap it to open the cycle across all apps.

## Save a report

Choose **Export** from Timeline, Analytics or Data. Check the dates, app count and total. Keep the selection to export the current view, or choose a new range for whole days. Pick a paginated PDF, PNG image or CSV file.

| Action | Destination |
| --- | --- |
| Save PDF or CSV on Android 10+ | `Downloads/Yomzan` |
| Save PNG on Android 10+ | `Pictures/Yomzan` |
| Save on Android 8 or 9 | Choose a location in the Android file picker |
| Share a copy | Select a receiving app in the share sheet |
| Settings → Export history as CSV | A separate archive of daily screen time, launches and network bytes by package |

The history export is for reading or analysis. There is no restore or import feature. Keep copies somewhere private.

## Widgets and refreshes

Open your launcher’s widget picker and look for Yomzan. Choose screen time, time left, hourly activity, top apps, unlocks, mobile data or combined totals. Widgets refresh after sync, when leaving Yomzan and when Android requests an update. Android schedules background work and may delay the usual hourly sync.

## Verify a download

Use the [release page](https://github.com/zer0k7/Yomzan/releases) for the version you want. Look for `yomzan-vX.Y.Z.apk` and the matching `.apk.sha256` and `.apk.sha512` files. Replace `X.Y.Z` with that release’s version in the commands below.

On Linux, save the APK and SHA-256 file together and run this in their directory.

```sh
sha256sum -c yomzan-vX.Y.Z.apk.sha256
```

In PowerShell, compare the resulting hash with the SHA-256 in the release notes.

```powershell
Get-FileHash .\yomzan-vX.Y.Z.apk -Algorithm SHA256
```

If the values differ, discard the file. A matching checksum confirms the download matches the published bytes. Android checks the signing identity when updating an existing installation.

After setup, Yomzan checks GitHub on launch, at most once per IST day after a successful check. Each new version gets one automatic prompt. Use **Settings → Check for updates** to check manually. The updater verifies size and SHA-256 before opening the Android installer.
