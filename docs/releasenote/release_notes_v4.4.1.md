### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.1

### Added
- **Auto-correct words with numbers (#1005)**: A new option lets auto-correction apply to typed words that contain numbers, for example when a number row key was hit by accident. It is off by default because it can also change codes and usernames. Turn it on in `Settings → Text correction` with "Auto-correction: Numbers", shown while auto-correction is on. All other auto-correction checks still apply, and it covers typed words only, not gesture typing.

### Fixed
- **Auto-correction after deleting a number (#1005)**: After deleting a number with Backspace, the word was still treated as containing one and was not auto-corrected. It can now be auto-corrected again. Deleted capital letters also no longer count when the keyboard checks whether a word is in all caps or mostly caps.
- **Landscape layout staying in portrait**: After a video app forced landscape, the keyboard could stay split and small in portrait until it was opened again. The keyboard now loads the settings that match the current orientation.
- **Empty strip below the keys in landscape (#1029)**: This is a possible fix. With 3-button navigation, the keyboard could keep an empty strip below the keys after rotating to landscape, where the navigation bar moves to the side. The problem was reproduced and the fix checked on another phone, not on the reporter's Galaxy A36.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.1-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.1-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.1-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.1-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
