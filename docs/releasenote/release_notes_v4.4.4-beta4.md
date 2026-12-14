### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.4

### Added
- **Keep the sum in the calculator (#1203)**: Long press the calculator result to keep the sum you typed and add the result after it. A tap still replaces the sum with the result.
- **Cancel downloads**: While a model, dictionary, sound pack, language pack or plugin is downloading, a `Cancel` button now takes the place of `Download`.

### Changed
- **Voice model downloads keep running**: A voice model download now continues when you close its dialog, and its settings row shows the progress.

### Fixed
- **Keyboard hiding on toolbar taps (#1184)**: A quick tap that slid a little on a toolbar button could count as a swipe and hide the keyboard. Toolbar swipes now need the distance set in `Vertical swipe threshold`, under `Settings → Gestures & swipes`. It now goes from 5 to 100 dp in steps of 5 (default 25).
- **Arrow keys leaving the text field (#1158)**: Pressing an arrow key at the start or end of the text no longer moves the focus out of the field or closes the keyboard. Empty fields, fields with a selection and apps without normal text input, such as terminals, still get every arrow.
- **Voice plugin errors**: When voice input fails, the reason is now also shown as a short message on screen, since the suggestion strip can be hidden or cut it off.
- **Voice model shown as installed**: A model is no longer reported as installed when the voice plugin refuses the keyboard.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.4-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.4-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.4-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.4-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
