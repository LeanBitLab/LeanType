### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.8

### Added
- **Keep space bar whole (#1391, #1398)**: A new option for the split keyboard keeps the space bar as one key across the gap instead of splitting it in two. The other bottom row keys keep the size and position they have in a normal split row. It is off by default and shown when split mode is on, under `Settings → Appearance → Size, layout & fonts`, and also under `Foldable & large display` on foldables. Thanks @gnacho.
- **Keyboard picker key for custom layouts (#1388)**: Custom layouts can use key code `-221`, on a key or in its long-press popup, to open the list of enabled keyboards, like a long press on the space bar. Older versions reject layouts that use this code.
- **Romanian words typed without a hyphen (#1389)**: Romanian corrections now add the missing hyphen, for example `nam` becomes `n-am` and `nau` becomes `n-au`. This applies to typed words only, not to swiped words, and only to Romanian.

### Fixed
- **Crash when folding or unfolding (#1392, #1396)**: The keyboard could crash when the screen configuration changed, for example on folding or unfolding a phone, if the system changed its views while the keyboard was looking for the navigation bar area. Those views are now skipped, also while the navigation bar frame is being hidden. Thanks @gnacho.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.8-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.8-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.8-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.8-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
