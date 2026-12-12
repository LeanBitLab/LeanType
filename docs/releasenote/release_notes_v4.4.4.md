### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.4

### Added
- **Text editing (HeliBoard) layout (#1158)**: A fourth layout for the text editing panel, after the HeliBoard one, with arrows, word, line and page jumps, selection, clipboard, undo and redo keys. Its Shift key turns selection mode on and shows the shifted icon while it is on. Choose it in `Settings → Secondary layouts`. The default layout is unchanged.
- **Auto number of suggestions (#1171)**: `Settings → Suggestions → Number of suggestions` has a new Auto choice that shows as many words as fit on the bar without cutting one, and a single centered word when not even three fit.
- **Installed build on About and Updates (#1163)**: Both screens now name the installed build: Standard, Offline, Standard Lite or Offline Lite.

### Changed
- **Auto is the default number of suggestions (#1171)**: If you never changed the number of suggestions, the bar now uses Auto instead of 3. A number you chose yourself is kept.
- **Text editing panel**: Keys no longer show a press preview. Keys with a long-press action show the long-press bar of the toolbar keys, following `Settings → Toolbar → Show long-press hint pills`.

### Fixed
- **Swipe delete selecting text again (#1062)**: In apps that report the cursor position late, an old report arriving during a swipe on Backspace could reset the swipe. Such reports are now ignored while you swipe. Reporters of #1062: please try this beta.
- **Overlapping emoji (#1164)**: An emoji wider than its key, such as a joined emoji that the font splits, is now shrunk to fit even with emoji scaling off, so it no longer covers the next key.
- **Personalized suggestions off (#1042)**: With `Personalized suggestions` off, words you typed or picked recently are no longer ranked higher.
- **Selecting with the jump keys**: In the text editing panel, the word, line and page jump keys now extend the selection while selection mode is on.
- **Back to text editing**: `ABC` on the clipboard or numpad now returns to the text editing panel when you opened them from it.
- **Close button for autofill suggestions (#1126)**: The password manager's suggestions and the close button are now inside one pill, like the clipboard suggestion.

### Maintenance
- **Security: dictionary export (#1165)**: A crafted or damaged dictionary with a very long chain of previous words could write past the end of a buffer when its word pairs were exported. The chain depth is now capped. Thank you pedrxd.
- **Docs**: The README and feature guide cover 4.4.2 and 4.4.3, the swipe plugin and the dictionaries repository.
- **CI**: Stable releases are now announced on Telegram.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.4-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.4-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.4-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.4-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
