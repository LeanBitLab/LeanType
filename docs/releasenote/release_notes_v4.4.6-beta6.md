### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.6

### Fixed
- **Deleted words (#1243)**: A deleted personal or learned word could stay in the suggestions or swipe results until the keyboard restarted. It is now forgotten without a restart, including after clearing the learned words. A word added to the personal dictionary also reaches built-in swipe typing without a restart.
- **Handwriting**: Pressing Backspace after writing could delete the text before the written word, and writing right after a Backspace could replace an earlier word. Earlier text is now kept.
- **Auto suggestion count**: With the number of suggestions set to Auto, a long word could leave only one word in the suggestion strip. It now shows 3 or 2 words when they fit, giving longer words more room.

### Maintenance
- **README (#1310)**: Added L2TvLauncher and LeanFiles to the app list, and updated the dictionary language count to 80.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.6-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.6-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.6-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.6-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
