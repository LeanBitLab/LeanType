### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.7

### Added
- **Flick version (experimental)**: `1-LeanType_4.4.7-standard-flick-release.apk` is LeanType with short flicks on the keys instead of gesture typing, which it does not have. Like Lite, it replaces the installed standard version and keeps your settings, and installing the standard APK again brings gesture typing back. Flick up on a letter for the symbol shown on it, down for its capital. Comma moves by word and to the start or end of the line, period has the arrows, Enter has Tab, Esc, undo and redo, and flicking down on Backspace undoes. The choices are drawn on the keys, and screen readers offer them as actions. Custom layouts can set up to eight flicks per key, for example `!swipe_ne!x` as a popup entry. To stay on Flick, download the flick APK for each update: other APKs and F-Droid updates replace it with the version that has gesture typing.
- **Thanks to the contributors behind Flick**: @Kommynct (flick typing, #1187, and flick hints on the keys, #1188) and @AsafMah (shortcut actions, #241), whose ideas and pull requests it is based on.

### Fixed
- **Voice plugin reported as not installed (LeanType-Voice-Plugin#12)**: On some Motorola Edge 50 phones Android tells LeanType that the voice plugin's service does not exist, although the plugin is installed, until it is reinstalled. LeanType now looks for the service in a second way when the first one finds nothing. We can't reproduce this ourselves, so please tell us whether it helps. If voice input still fails, the log from the About screen now shows what each attempt found.
- **Leaving caps lock (#1331, #883)**: After a long press on shift turned caps lock on, one tap on shift now turns it off again.

### Maintenance
- **Release posts (#1328, #1329, #1330, #1332)**: Stable releases are now also posted to Discord, with clearer labels and links.
- **Build (#1279)**: Pull request builds reuse the saved Gradle cache instead of downloading everything again.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.7-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.7-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.7-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.7-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.7-standard-flick-release.apk`** | **Flick** (experimental, no gesture typing) | Cloud AI | Standard, without Swipe | Optional (AI/plugins) | View Release | - |
