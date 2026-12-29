# Using Yomzan

[Home](../README.md) · [Troubleshooting](../SUPPORT.md) · [Privacy](../PRIVACY.md)

Yomzan groups activity by Indian Standard Time (UTC+05:30), even if your phone uses another time zone. Each day begins at midnight IST. A custom range includes both dates.

## Screen time

In **Timeline**, pick a year, then a month and a day. Tap an hour to see the apps used during that hour. Android keeps detailed events for a limited time, so a saved day can have a total even when its hourly breakdown is unavailable.

When several apps are visible, Yomzan follows the most recently resumed app. Unlocks come from Android keyguard events.

In **Analytics**, choose today, the last 7 or 30 days, or a custom range. Search by name or package, select a category or compare two apps. **What changed** pairs dates with the preceding period of the same length. It skips today while it’s in progress and excludes a pair if either day has no records. Check the number of compared days alongside the result.

**Settings → Daily goals** lets you set screen time and mobile data goals independently. Both start off. To remove either goal, open it, turn off **Set a daily goal** and save. Tracking and exports continue.

Tap an app in **Timeline** or **Analytics** to see its activity for the selected period. Switch between **By hour** and **7 days** when both are available. Change its category, flag it as distracting, or highlight its mobile use with **Prefer Wi-Fi**. Choose **Save changes** to apply edits. Removed apps keep their history.

Use **Daily app goal** in the app sheet or **Settings → App goals and timers** to set a goal in minutes. Switch it off and save to remove it. Yomzan tracks the time remaining. For an enforced limit, use **Open Android app timer** where your device supports it. Android manages that timer on its own schedule.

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

Open **Settings → Mobile plan** or **Data → Cycle → Edit plan**. Choose a start date and renewal interval. Turn on **Set a data allowance** if you want a balance, forecasts or a low data warning. Turning it off disables the warning and keeps the cycle dates. **Today** includes mobile traffic since midnight IST, including usage before you saved the plan.

| Interval | Example |
| --- | --- |
| 1 month | A 31 January start renews on 28 February in a non-leap year, then on 31 March. |
| 28 days | A 1 April start covers 1–28 April and renews at midnight on 29 April. |

**Month** always follows the calendar. Changing the plan recalculates cycles without deleting daily records. When enabled, the balance covers mobile usage across all apps, even with an app filter active. The suggested daily allowance includes today. Enter a download size in MB or GB to estimate the balance afterward.

**Low data warning** is off by default. If enabled, Yomzan checks during normal sync and can send one silent warning per cycle when mobile usage reaches 90%. Dismissing it or toggling the setting won’t repeat the warning for the same cycle. Tap it to open the cycle across all apps.

## Save a report

Choose **Export** from Timeline, Analytics or Data. Check the dates before saving.

- **Current view** keeps the selected apps, filters and hour. Save a PDF, PNG or CSV. Choosing a new date range switches to whole days.
- **All three tabs** includes all apps for the selected calendar days in IST, even if you started from a filtered view. The PDF has separate sections for daily totals, app activity and data usage. The CSV combines screen time, launches and network bytes by date and package. A blank reading means no record was available. A row marked `UNASSIGNED` covers traffic Android reported without an app. Hotspot traffic is flagged when available and already counts toward the total.
- **Settings → Export usage history** starts with the full saved range. Choose a shorter range if needed and save a combined PDF or CSV.

| Action | Destination |
| --- | --- |
| Save PDF or CSV on Android 10+ | `Downloads/Yomzan` |
| Save PNG on Android 10+ | `Pictures/Yomzan` |
| Save on Android 8 or 9 | Choose a location in the Android file picker |
| Share a copy | Select a receiving app in the share sheet |

The history export is for reading or analysis. There is no restore or import feature. Keep copies somewhere private.

## Widgets and refreshes

Open **Settings → Home screen widgets** to preview eight layouts with sample data in your theme. Choose **Add to home screen** and confirm placement in your launcher. If the launcher does not support adding widgets from the app, touch and hold an empty spot on your home screen, open **Widgets** and choose **Yomzan**.

**Daily dashboard** shows screen time, hourly activity and the mobile and Wi-Fi split together. **Daily totals** fits both totals in one row and expands to show the breakdown when resized taller. On either combined widget, tap the time to open Timeline or the data total to open Data. The six other layouts focus on screen time, time left, hourly activity, top apps, unlocks or mobile data.

Use **Refresh placed widgets** in Settings to request an update. Widgets refresh after sync, when leaving Yomzan and when Android requests an update. Android schedules background work and may delay the usual hourly sync.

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
