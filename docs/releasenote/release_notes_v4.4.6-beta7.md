### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.6

### Added
- **Split condition for custom layouts (#1319)**: `keyboard_state_selector` in custom main and functional layouts accepts a new optional `split` key. It can show or resize keys only when the keyboard is split, for example a key repeated on both halves that should not appear twice on the unsplit keyboard. Hexagonal, kana and number layouts stay whole in split mode, so the condition does not apply to them. Contributed by @gnacho.

### Changed
- **Faster first swipe loading (#1322)**: Swipe typing now reads the dictionary words in one pass. This happens the first time and after an app or dictionary update. On a POCO M2 Pro with a debug build, Romanian (2.4 million words) went from 64.7 s to 7.1 s and English from about 8 s to 3.2 s. The words are unchanged. An imported gesture library keeps the old reading.
- **Lower memory use (#1320)**: The swipe word lists are now freed from memory 15 minutes after the keyboard is hidden, and load again when the keyboard shows. Converting a dictionary now frees the old structure too.
- **Swipe plugin 1.1.1**: If you use the swipe plugin, update it to 1.1.1, which halves its memory use for big languages such as German.

### Fixed
- **Memory growing when switching keyboards**: Each switch to another keyboard and back could leave a whole old copy of LeanType in memory. Old copies are now released.
- **Lowercase forms when swiping (#1318, #1243)**: Swiping a word that exists both as a noun and in lowercase offered only the more frequent spelling, for example "Unternehmen" but never "unternehmen" in German. The lowercase form is now offered too.
- **Download button for a missing dictionary (#1317)**: While the dictionary is missing, the few words found without it squeezed the download button in the suggestion bar. The bar now shows only the download button. Handwriting alternatives, text expander offers, physical key choices and words from a second language that has a dictionary are still shown.

### Maintenance
- **README (#1316)**: Fixed the Obtainium link.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.6-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.6-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.6-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.6-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
