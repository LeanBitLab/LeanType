### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.7

### Added
- **Flick typing in the normal app (#1355)**: `Settings → Gestures & swipes → Configuration → Swipe on letters` now has three choices: Gesture typing, Flick typing or None. The setup wizard has the same choice. With Flick typing, a short flick up on a key types its symbol and a flick down types the capital letter. Your current choice is kept, and flick typing is off until you pick it. Based on work by @Kommynct.
- **Flick settings (#1355)**: Flick distance sets how far the finger has to move, and "Flick down for symbols" swaps the two directions. Both show up once Flick typing is chosen.
- **TinyASR voice models (LeanType-Voice-Plugin#15)**: 38 small speech models of 30 to 40 MB for more than 70 languages, at the top of `Settings → Plugins → Voice Input → Manage & Download Models`. They need Voice plugin 1.1.0 or newer. The best model for each of your keyboard languages stays visible, and the full TinyASR and Whisper lists are folded. With automatic language detection, a TinyASR model uses the language of your keyboard, as it can't detect one itself. A Whisper model you already use keeps working. Requested by @iJahangard.

### Changed
- **No separate flick APK**: Flick typing is part of the standard and offline versions now. If you used the flick APK, install the standard one over it, your settings stay, and choose Flick typing once.
- **Japanese 12-key flicks (#1355)**: The Japanese 12-key layout has its flicks in every version now, whatever you choose for "Swipe on letters". Only a full keyboard swipe gesture replaces them.

### Fixed
- **Capitals in search and sign-in fields (#1375)**: Single-line fields that do not ask for capitals, such as user names, sign-in fields and some search bars, no longer start with one. Fields that ask for capitals and multi-line notes and chats still get them. A single-line chat box that does not ask for capitals no longer gets them either: turn on "Force auto-capitalization" if you want them everywhere.
- **Cleared text came back in Japanese and Chinese**: When an app emptied its text field, for example with a clear button or after sending a message, the text typed before no longer returns with the next key.
- **Voice plugin reported as not installed (LeanType-Voice-Plugin#12)**: On some Motorola phones the "Manage background apps" battery setting hides the installed voice plugin. LeanType can't prevent this, but it now names the setting to turn off instead of saying that the plugin is not installed, and it no longer downloads a model that the plugin can't use.
- **Theme colors (#1371)**: The day colors are now labelled as such, and the setup wizard also offers the night colors.
- **Key actions for screen readers (#1188)**: Only the actions that a key really has are offered and run. Based on work by @Kommynct.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.7-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.7-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.7-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.7-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
