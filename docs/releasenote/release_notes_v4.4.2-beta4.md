### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.2

### Added
- **Clipboard history limits as sliders (#1099)**: History retention is now a stepped slider from 1 minute up to 1 year, plus a no limit option. The item limit is a stepped slider from 5 to 500, plus no limit. Pinned clips are still kept and do not count toward the limit. Find it in the clipboard history retention setting.

### Changed
- **Select Word and word lookups follow the layout (#1110)**: After switching to a layout with another script, Select Word and the word lookups now use the script of that layout instead of the previous one.

### Fixed
- **Pinned clipboard images blanked by cache cleaners (#1094)**: Clipboard and pinned images are now stored in the app's files folder instead of the cache, so cache cleaners no longer turn them blank.
- **Numbers typed by mistake inside a word (#1005)**: A low tap on a number key in the middle of a word is taken as the letter below it when that makes a dictionary word. The Numbers toggle is unchanged.
- **Text expander shortcuts made of digits (#1092)**: Digit-only shortcuts are now offered in the suggestion strip and replace the typed digits when chosen.
- **OCR plugin crash on mixed-ABI devices (#1105)**: Plugin native libraries are extracted only for the ABIs the process can load, which fixes the OCR plugin crash on devices that support more than one ABI.
- **Floating keyboard and the gesture navigation bar (#1090)**: The floating keyboard can no longer be dragged or resized behind the gesture navigation bar, and its handle stays above it.
- **Shrinking a selection with the space swipe**: A selection made from the end of the text can now be shrunk with the space swipe.
- **OCR Paste (#1030)**: Paste in the OCR scan result inserts only the text that is selected.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.2-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.2-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.2-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.2-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |

A note: funding is running low while the work keeps growing. If LeanType is useful to you, please consider supporting its development. It stays free either way.
