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

### Weekly Review

Open **Analytics → Weekly Review** for the last seven completed days in IST. Use the arrows to move by seven days. The review includes all apps, including removed apps, regardless of the search or category in Analytics.

Screen time, mobile data and Wi-Fi each show their own saved totals and coverage. Changes use only matching weekdays with readings in both weeks. A missing reading stays blank. For example, if both weeks have six screen time readings but only five weekdays in common, the change covers five days. The goal counts use your current goals, even when reviewing an older week.

Expand a day with screen time to see the most-used app and recorded launches. **Open daily analytics** resets the search and category to show the entire day. **Export week** opens the combined history export for those seven dates.

### App Lock

Open **Settings → App Lock** and select **Turn on App Lock**. Android verifies your identity using your device screen lock or a supported strong biometric. Android 8–10 use the system credential confirmation screen. A secure screen lock must be set up on the phone.

Yomzan locks when it goes into the background or the screen turns off. You can also choose **Lock now**. Returning from another app, including the document picker, can require unlocking again. To turn App Lock off, confirm your identity again. If you remove the device screen lock, set up a secure screen lock again to unlock Yomzan.

App Lock protects access to Yomzan. It hides usage amounts on widgets, usage tiles and plan alerts and requests screenshot protection. Tracking continues. Exported files remain accessible wherever you saved them. This setting stays on the device and is excluded from backups.

### App Journey

In **Timeline → Day**, select a date and open **App Journey** below the chart. Select an hour first to see just that hour. Times use IST. A visit that crosses an hour boundary contributes only its overlap with the selected hour.

**Sessions** lists the newest session first. Within each session, visits run from earliest to latest. Tap a row to open that app’s details for the selected day or hour. Screen off, lock, restart or a gap longer than 20 seconds starts a new session. Consecutive visits to the same package within one session are combined. Gaps never count as active time.

**Patterns** shows switches made at least twice in the same direction. For example, if you went from Messages to Photos three times, tap that pair to see each switch and how long you stayed in Photos. Returning to Messages counts separately. The sequence shows which app was in the foreground. It cannot tell why an app opened.

**Returns** shows how much active time you spent back in an app shortly after leaving it. Choose **1 min**, **5 min** (default) or **15 min**. For example, if you leave Messages at 09:00, return at 09:04 and stay for six minutes, the five-minute view counts one return and six minutes of activity. The time away is excluded.

Both visits must appear in the selected day or hour. Switching to another app or ending a session separates visits. The clock starts at the end of the previous visit. Apps are ranked by time spent on returns. The percentage uses only recorded activity in this view. Tap an app to inspect the times, then tap a return to highlight it in **Sessions**. The app details button opens the existing activity and goal controls.

Yomzan builds the sequence from Android events available on this phone. A day can have saved totals and only a partial sequence, or none. Restoring a backup cannot recreate expired events. App Journey does not save a separate event log.

## Data usage

**Data** combines bytes received and sent. Choose **Day**, **Week**, **Month** or **Cycle**, then select a network or app. Open an app to see uploads and downloads. The overnight breakdown covers midnight to 07:00 IST.

| Reading | How to interpret it |
| --- | --- |
| All | Mobile plus Wi-Fi. Android can count traffic without assigning it to a visible app. When several packages share one Android user ID, Yomzan shows their combined traffic under the first package Android returns. |
| Hotspot | Traffic Android attributes to tethering. If 2 GB of a 5 GB mobile total went through the hotspot, the total is still 5 GB. The breakdown can’t identify connected devices or their apps. |
| Removed Apps | Saved usage remains in totals after you uninstall another app. If Android supplies only a combined figure, Yomzan can’t recover individual names from it. |
| Prefer Wi-Fi | Highlights mobile traffic from apps you mark. It leaves Android network access unchanged. |

Android can publish counters late. Compare the same network and dates in IST before investigating a discrepancy. Your carrier determines the amount billed.

### Data Spikes

Open **Data → Day** with **All** or **Mobile** selected. Clear any search or hour filter. Yomzan compares each app’s mobile downloads and uploads for the selected date with its previous seven full days in IST. Today includes only usage reported so far. Refresh to check for newer readings.

An app needs at least three previous days with mobile traffic. Its usual amount is the median of those active days. A spike requires **both** twice the usual amount and at least **25 MB extra**. For example, an app that usually uses 10 MB is flagged at 35 MB. The headline adds only the excess for flagged apps.

Tap an app and select a date to see downloads, uploads and exact total bytes. **Export app usage** saves the selected app’s mobile usage for that date. **Show all apps** includes eligible apps still building history.

The scan runs locally while viewing a qualifying day. It uses existing Usage Access and sends no alerts. Gaps are skipped. Android may delay or discard old readings. Apps must have a launcher icon, a unique ID in the current profile and an installation predating the reading. Shared IDs, removed apps, hotspot and unassigned bytes stay outside this comparison. This does not change your normal Data totals.

### Silent Data Drain

Open **Data → Silent Data Drain** to see which apps used mobile data on days with no recorded screen time or launches for that app. The report always checks the last seven completed days in IST, independent of your Data filters. Tap a bar to rank apps for just that day. Choose **All days** to reset. Tap an app to see the dates, downloads, uploads and total bytes. **Review background data** opens Android settings. Yomzan never changes these settings for you.

A dash marks a skipped day. Yomzan requires screen activity from before the day began, a completed daily record and readable mobile counters. Android keeps detailed activity events for a limited time, so coverage can grow after installation or an upgrade. Only installed, launchable apps with a single identifiable owner for the day are eligible. Wi-Fi, shared IDs, hotspot traffic and removed apps are excluded from this report.

Music playback, backups and messages can all use data legitimately. Android can delay or miss records. This comparison cannot prove when the transfer happened or whether it was unwanted.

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

Keep exported reports private. To restore your history later, create a Yomzan backup.

## Tracking health

Open **Settings → Tracking health** to check Usage Access, the background job and recent history. Returning from Android settings refreshes these checks. If Android reports a background restriction, **Open app info** takes you to the system controls.

**Last successful sync** updates when a manual or background sync gets fresh readings for both screen time and network usage today. **Last background sync** advances only when the scheduled job does this. Opening a chart or restoring a backup leaves these times unchanged. They are local to this installation and start empty after installing this version. Yomzan flags a delay after three hours. Android controls when the hourly job runs.

Select any of the last seven completed IST days to inspect screen time and combined mobile and Wi-Fi usage separately.

- **Recorded** means Yomzan has a saved reading with evidence of day coverage.
- **Limited** means Yomzan has a total but cannot verify the entire day. This can include older screen records and partial network readings.
- **No record** can mean inactivity, missing access or expired Android history. Yomzan leaves the value blank.

**Sync now** checks today, revisits yesterday and retries missing or limited readings for the rest of the week. It also requests the hourly job again if the schedule is missing. Android may no longer have the older records. Manual sync sends no alerts.

## Backup and restore

1. Go to **Settings → Backup and restore → Create backup**. Enter the same password twice (at least 10 characters). Store it separately. Yomzan cannot recover a forgotten password.
2. Tap **Choose where to save** and select a folder outside the app. Wait for **Backup verified**. Yomzan reads the saved file back and checks it against the encrypted copy. Transfer the entire `.yomzan` file to the new phone before removing the old installation.
3. Complete setup if needed. Choose **Settings → Backup and restore → Restore from file**, select the file and enter your password. **Review backup** checks the file and shows the dates, recorded day counts and number of app goals.
4. **Replace data and restore** replaces all saved records and preferences together. This includes changes made after the backup. Create a separate backup of the current phone first if you want to keep them. Cancel before confirming to leave the current data untouched.

Backups contain saved daily screen time, launches, mobile, Wi-Fi and hotspot figures, removed apps, categories, distraction and Wi-Fi flags, app goals, daily goals, theme, accent, billing plan and warning settings. Disabled limits stay disabled. Hourly events held only by Android, OS permissions, system app timers, active quick-settings sessions and launcher widget placement cannot be transferred. Recheck Usage Access and any optional notification access after changing phones. Android may provide additional recent readings on the next sync.

Use a location that supports reading and writing. Allow free space for a temporary encrypted copy and the database transaction. The file limit is 1 GiB. Only `.yomzan` backups can be restored. PDF, CSV, PNG and older Chronicle exports remain reports.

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

After setup, Yomzan checks the latest stable GitHub release when you open or return to the app. A successful check covers the next 15 minutes. Open **Settings → Check for updates** for a manual check. If an update is already available, choose **View update** and use the refresh button to check again.

Turn on **Release notifications** in the update sheet to check while the app is closed. This is off by default and independent of mobile data warnings. Yomzan schedules a check every six hours with a network connection. Android may delay it. A new version gets one automatic announcement, either in Yomzan or as a silent notification. Tap the notification to review the update after unlocking Yomzan. Turning this option off cancels background checks and clears the release notification.

Choose **Download update** to fetch the APK. You can hide the progress and reopen it in Settings. Yomzan checks the file size and SHA-256 before offering installation. If Android asks for installation access, allow it for Yomzan and return to **Install update**. Android asks you to confirm the installation.
