# Help with Yomzan

[User guide](docs/GUIDE.md) · [Privacy](PRIVACY.md) · [Security reports](SECURITY.md)

## Common questions

**My charts are empty or a widget is behind.** Check the Usage Access status in Settings, return from Android settings and refresh the screen. Android can delay background work. Older hourly events may already have expired even if daily records remain.

**The total differs from my carrier or Android settings.** Compare a completed day with the same network and time zone. Yomzan uses IST. Your carrier may use a different cutoff or billing policy. Android can delay updates and include device traffic that doesn’t appear under a named app.

**Where is hotspot usage?** Choose **Data → Hotspot**. The figure depends on Android reporting tethering separately. It is already included in your network total. Yomzan cannot identify individual connected devices.

**I uninstalled an app.** Look under **Removed Apps** for saved records. Android may combine older traffic into a single entry. Uninstalling Yomzan itself removes its private database.

**My plan dates look wrong.** Choose **Cycle** instead of **Month** and check the original start date under **Edit plan**. [See renewal examples](docs/GUIDE.md#mobile-plans).

**My export contains too much history.** Start from **Export** on the screen you want and check the selection. Choose **Current view** to keep filters. **All three tabs** includes all apps on the selected dates. **Export usage history** in Settings starts with every recorded day. [Find saved files](docs/GUIDE.md#save-a-report).

**I only see Chronicle on GitHub.** Wait for a release containing `yomzan-vX.Y.Z.apk`. Save any history you want from Chronicle before uninstalling it. Yomzan is a separate app.

## Still need help?

[Search existing issues](https://github.com/zer0k7/Yomzan/issues) or [open a report](https://github.com/zer0k7/Yomzan/issues/new/choose). Include the app and Android versions, the screen, approximate steps and expected result. For a data question, include the time zone, network filter and a made-up example with the same discrepancy.

Reports are public. Leave out personal app lists, device identifiers, raw logs, exports and real usage screenshots.
