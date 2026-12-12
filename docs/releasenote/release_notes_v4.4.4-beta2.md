### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.4

### Added
- **Amharic and Tigrinya layouts (#1183)**: New Ethiopic layouts for Amharic and Tigrinya. The consonants are on the keys and their other vowel forms are on long-press, so there is no Shift key. Ethiopic punctuation is on the long-press of the period key, ends sentences and takes part in autospacing. Add them in `Settings → Languages & Layouts`. There are no word dictionaries for these two languages yet, so no suggestions.

### Fixed
- **Shift in password fields (#1179)**: Pressing Shift for the next letter could also change the capitalization of what you had already typed in a password, where the change is not visible. Shift no longer recapitalizes the typed word in password fields.
- **Swipes after switching keyboards (#1128)**: After you switched to another keyboard and back, the first swipes could give no words while the swipe engine was loading again. The engine is now kept and works right away.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.4-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.4-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.4-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.4-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
