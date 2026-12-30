# Privacy in Yomzan

Yomzan is an Android app that keeps your usage history on your device. You can review, compare and export it offline without an account.

## What stays on the phone

Daily records can include app names, package identifiers, categories, foreground time, launch counts, unlock counts and network bytes sent and received. Yomzan reads Android’s usage counters. It does not inspect the contents of network traffic. Your preferences, app goals and billing plan are stored locally.

App Journey uses recent foreground events in memory. Yomzan does not store a separate sequence of app switches or include that sequence in reports or backups.

There is no automatic expiry for saved daily records. Gaps are possible when Android restricts sync or Usage Access is off. Tracking health keeps the latest sync attempt, its results and successful sync times locally. These diagnostics stay out of backups. Android backup is disabled for the app. You can see a summary on the home screen if you add a widget, and the optional warning can appear in notifications.

**App Lock** is optional. Android handles authentication. Yomzan receives the result and stores only the on/off preference on this device. The preference is excluded from manual backups. App Lock hides usage amounts on widgets, usage tiles and plan alerts. It restricts access to the app interface. It does not encrypt the local database or protect reports you already exported.

## Android permissions

| Access | Why Yomzan uses it |
| --- | --- |
| Device authentication (`USE_BIOMETRIC`) | Android verifies your identity when you choose to use App Lock. |
| Usage Access (`PACKAGE_USAGE_STATS`) | Read app activity and network statistics. This is the only special access requested during setup. You can revoke it in Android settings. |
| Package visibility (`QUERY_ALL_PACKAGES`) | Resolve labels, icons and categories and detect uninstalls, including apps without launcher icons. |
| Notifications (`POST_NOTIFICATIONS`) | On Android 13+, requested when you enable the optional mobile data warning or release notifications. Both are off by default. |
| Internet (`INTERNET`) | Check GitHub for releases and download an update you select. |
| Install packages (`REQUEST_INSTALL_PACKAGES`) | Hand the chosen update to Android for installation. Android controls permission and confirmation. |

See the [Android manifest](app/src/main/AndroidManifest.xml) and [updater source](app/src/main/java/io/yomzan/app/core/updater).

## What can leave the phone

- **Updates.** After onboarding, Yomzan checks GitHub when you open the app and when you ask for a check. Enabling release notifications also schedules background checks every six hours when connected. This preference stays on this device. APK downloads start only when you choose to download. GitHub and its download hosts receive connection information including your IP address. Yomzan sends no usage records with these requests.
- **Manual backups.** Yomzan encrypts saved usage, goals and settings with a password before writing the file to the location you choose. A provider you select may sync the encrypted file. Yomzan uses a temporary encrypted copy in private cache during backup and restore. It does not save your password or send it to a server. [Backup instructions](docs/GUIDE.md#backup-and-restore).
- **Exports.** Saved files may contain app names, package identifiers, dates and usage totals. A destination you select may sync files elsewhere. **Share a copy** gives the chosen app access to the report. Saving uses Android’s media collection or file picker without broad storage access.
- **Support.** GitHub issues are public. Use sample data and remove personal details from screenshots and logs. [Report security concerns privately](SECURITY.md).

## Remove your records

Use the history deletion control in **Settings → Data & privacy** to erase saved usage and per-app settings. Global preferences such as your theme and mobile plan remain. A later sync can read recent activity still held by Android if Usage Access remains enabled.

Clearing Yomzan’s app data or uninstalling Yomzan removes its private records. Delete exported reports and backup files separately from the locations where you saved or shared them.
