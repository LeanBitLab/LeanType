### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.7

### Added
- **Delete several personal words (#1350)**: Long press an entry in a personal dictionary to start selecting, tap other entries to add or remove them, and delete them together after a confirmation. A normal tap still opens the editor, and the list keeps its scroll position after an edit. Contributed by @Kommynct.

### Changed
- **More symbols popups (#1124)**: "More symbols" is now its own entry for popup keys and key hints, so it can be ordered and switched on or off separately from "Symbols". Existing orders get it right after "Symbols", in the same state.
- **Flick keys (#1188)**: In the separate flick APK, all choices of a key stay visible while you flick. They sit inside round keys, low rows such as in landscape leave room for them, and screen readers are not offered them in password fields. Based on work by @Kommynct.

### Fixed
- **Held keys (#1188)**: A pressed key is now visible in all themes, and its label stays readable. Based on work by @Kommynct.
- **Dictionary shortcuts and keyboard layout (#1358)**: A built-in dictionary shortcut is only applied automatically if the changed letters fit the keys of your layout, so typing `bern` on Colemak or Dvorak is no longer changed to `been`. The word can still be picked from the suggestions, and your personal dictionary shortcuts work as before. Contributed by @Kommynct.
- **Symbol at the end of a word**: A word ending in `%`, `#`, `$`, `~` or `^`, such as `%date%`, is no longer autocorrected and keeps the symbol, unless it is a shortcut of exactly that text.
- **Backwards selections (#1354)**: Shift, quotes and appended AI results now work on a selection made from right to left.
- **Delete in terminals (#1356)**: With whole word deletion on, holding delete now continues character by character in terminals.
- **Digit inside a word (#1343)**: Picking a suggestion for a word with a single digit between letters now replaces the whole word.
- **Toolbar after a toolbar key (#1349)**: After a key such as Undo, the toolbar stays open until you type the next letter.
- **Suggestion count with split toolbar**: The chosen number of suggestions is now used instead of at least five.
- **Clipboard suggestion (#1347)**: It fades in only when it appears, not again with every key.
- **Compressed screenshots**: With screenshot compression on, pasting from the screenshot suggestion now inserts the compressed image.
- **Swipe typing in two languages**: A newly added second language now works without restarting the keyboard.
- **Cancelled dictionary downloads**: Cancelling a dictionary download now stops it without a crash.
- **AI settings in backups (#1321)**: General settings backups now include the AI models, custom server address and translation languages. API keys and tokens are still only saved if you choose API keys. Restoring an older backup no longer resets these settings. Contributed by @aacero.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.7-beta3-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.7-beta3-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.7-beta3-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.7-beta3-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.7-beta3-standard-flick-release.apk`** | **Flick** (experimental, no gesture typing) | Cloud AI | Standard, without Swipe | Optional (AI/plugins) | View Release | - |
