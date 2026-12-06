### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.2

### Added
- **Open-source swipe typing (#1098)**: Swipe typing can now use the open-source OpenSwipe engine (MIT) as an optional companion plugin. It is a separate APK, so the keyboard APK did not grow. The keyboard checks the plugin's signing key before loading it, then decodes swipes through it at runtime. To use it, go to Settings → Gesture typing → Open-source swipe typing and choose Download or Load. It works for every language that has a dictionary: English, French, German and Spanish use the trained model, other languages are matched by the shape of the swipe, so accuracy varies with the dictionary. Please report languages that work badly. The plugin needs LeanType 4.4.2 beta or newer.

### Changed
- **One swipe engine at a time**: Installing the open-source swipe typing plugin removes a gesture typing library you loaded yourself, and loading a library removes the plugin, so the engine in use is always the one that shows as active in Settings → Gesture typing. A library that your phone provides itself cannot be removed, the plugin is used instead while it is installed.
- **Japanese and Chinese input plugin**: The keyboard now passes the full language, so the plugin can tell Traditional Chinese (zh-TW, zh-HK) from Simplified.

### Fixed
- **Swipe plugin crash in release builds**: Loading the open-source swipe typing plugin could crash the keyboard in release builds, because the code shrinker changed the interface the plugin relies on. The interface is now kept intact. This was checked in the release build's code, not yet on a device.
- **Font style strip**: The strip shown when picking a font style now follows the keyboard theme, and its close button matches the style chips. Without key borders it keeps the toolbar button color so it stays visible.

### Maintenance
- **Docs**: The README mentions the layout and UI language counts.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.2-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.2-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.2-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.2-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |

A note: funding is running low while the work keeps growing. If LeanType is useful to you, please consider supporting its development. It stays free either way.
