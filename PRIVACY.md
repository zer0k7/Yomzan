# Privacy in Yomzan

Yomzan is an Android app that keeps your usage history on your device. You can review, compare and export it offline without an account.

## What stays on the phone

Daily records can include app names, package identifiers, categories, foreground time, launch counts, unlock counts and network bytes sent and received. Yomzan reads Android’s usage counters. It does not inspect the contents of network traffic. Your preferences, app goals and billing plan are stored locally.

There is no automatic expiry for saved daily records. Gaps are possible when Android restricts sync or Usage Access is off. Android backup is disabled for the app. You can see a summary on the home screen if you add a widget, and the optional warning can appear in notifications.

## Android permissions

| Access | Why Yomzan uses it |
| --- | --- |
| Usage Access (`PACKAGE_USAGE_STATS`) | Read app activity and network statistics. This is the only special access requested during setup. You can revoke it in Android settings. |
| Package visibility (`QUERY_ALL_PACKAGES`) | Resolve labels, icons and categories and detect uninstalls, including apps without launcher icons. |
| Notifications (`POST_NOTIFICATIONS`) | On Android 13+, requested when you enable the optional mobile data warning. |
| Internet (`INTERNET`) | Check GitHub for releases and download an update you select. |
| Install packages (`REQUEST_INSTALL_PACKAGES`) | Hand the chosen update to Android for installation. Android controls permission and confirmation. |

See the [Android manifest](app/src/main/AndroidManifest.xml) and [updater source](app/src/main/java/io/yomzan/app/core/updater).

## What can leave the phone

- **Updates.** After onboarding, the app checks GitHub for releases. As with any web request, GitHub and its download hosts receive connection information including your IP address. Yomzan sends no usage records with these requests.
- **Exports.** Saved files may contain app names, package identifiers, dates and usage totals. A destination you select may sync files elsewhere. **Share a copy** gives the chosen app access to the report. Saving uses Android’s media collection or file picker without broad storage access.
- **Support.** GitHub issues are public. Use sample data and remove personal details from screenshots and logs. [Report security concerns privately](SECURITY.md).

## Remove your records

Use the history deletion control in **Settings → Data & privacy** to erase saved usage and per-app settings. Global preferences such as your theme and mobile plan remain. A later sync can read recent activity still held by Android if Usage Access remains enabled.

Clearing Yomzan’s app data or uninstalling Yomzan removes its private records. Delete exported files separately from the locations where you saved or shared them.
