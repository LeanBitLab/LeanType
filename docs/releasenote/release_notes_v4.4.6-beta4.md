### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.6

### Added
- **Loading dialog for imports**: Importing a plugin, the gesture engine, a dictionary, a model, a sound pack, the background image or a backup now shows a loading bar. The imports that used to freeze the screen no longer do.
- **Swipe plugin update in its dialog**: The gesture engine dialog now says when a newer swipe plugin is available and has an Update button. The check needs a build with internet access.
- **Monthly support option (#1267)**: The support dialog and support buttons now open the monthly options on GitHub Sponsors and Open Collective. After you open one, the support dialog stays away for 90 days.

### Changed
- **Less memory for swipe typing**: The swipe word lists are no longer held in memory twice while they are loaded.

### Fixed
- **Start crash on Android 6 (#1271)**: The app could not start on Android 6 without the GIF plugin. This affected betas since beta-429-5 and stable releases up to v4.4.5.
- **Downloads on Android 6 to 7.1.0 (#1273)**: Downloading plugins, sound packs and dictionaries failed because these Android versions do not know the Let's Encrypt root certificates. Installing the CJK plugin and a sound pack was tested on Android 6.0 and 7.0 emulators.
- **Other Android 6 crashes**: Removed calls that Android 6 does not have from custom key sounds, swipe typing, plugin checks and language packs.
- **Expired clips (#1272)**: An expired clip could still be pasted. Android's clipboard is now cleared too, if you saved a retention time in the settings (the untouched 15 minute default changes nothing). Pinned clips stay. Needs Android 8 or newer.
- **Autofill icon (#1126)**: The autofill icon is back to its normal size, with the same margin at the side as above and below.
- **Backup restore**: The whole backup is checked before any data is replaced, so a damaged backup or full storage no longer leaves a half restore. Restoring a backup no longer resets settings of categories it does not contain.
- **Voice typing**: Corrections no longer delete text that was not dictated: if you move the cursor or type, the rest of the dictation is dropped with a message. An engine that fails right after starting now shows its error instead of a stuck recording bar, and recordings are freed earlier.
- **Plugin downloads and updates**: Downloaded CJK and OCR plugins are installed without blocking the screen, failed downloads are removed, the voice plugin update state refreshes, and an update check that got no answer is tried again the next time.
- **Crashes**: Fixed crashes with the floating keyboard on very narrow displays, with the unquote text expander modifier on a single quote, and with a clipboard entry that no longer exists.
- **Cursor and emoji**: Deleting an emoji now removes all of it in places that could split it, and an unknown cursor position is no longer treated as a real one.
- **Images, GIFs and emoji dictionaries**: Large background images are scaled down, GIFs no longer keep playing after the panel is closed, and an interrupted emoji dictionary download no longer leaves a damaged file.
- **Switching by other apps on new installs**: "Allow switching by other apps" now stays off for new installs. Before, their next update to a newer version would have switched it on.

### Maintenance
- **Tests**: Added tests for backup restore, voice typing, app upgrades and the support dialog timing.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.6-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.6-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.6-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.6-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
