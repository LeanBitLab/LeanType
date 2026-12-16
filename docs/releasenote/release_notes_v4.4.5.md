### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.5

### Added
- **Undo for deleted clips (#1213)**: A clip you delete now turns into an `Item deleted · Undo` card in its place. It stays until the keyboard closes or you delete something else, instead of disappearing after 5 seconds. Clear all now runs at once and shows the same card, replacing the confirmation bar. Pinned clips stay. Undo does not restore the system clipboard, which clear all also empties.
- **Keyboard preview in the color editor (#1220)**: The keyboard opens with the color editor, so you see your changes on it, and comes back after you pick a color, flip a switch or change the color level. The level is now picked with the Main, More and All chips instead of menu items.

### Changed
- **One Theme page (#1221)**: `Settings → Appearance → Theme` is now grouped into Colors and Style, and the key border and corner radius settings are part of it. The separate Key borders page is gone. Your settings are kept.
- **New color themes start from the selected one (#1223)**: Adding a color theme used to give one with all colors automatic. It now copies the theme you have selected, so you only adjust what you want to change.
- **Color picker (#1224)**: The dialog is more compact, with a smaller color wheel, the before and after bar below it and clearer slider handles. It scrolls, so the keyboard no longer cuts off its lower part when you type a hex value.
- **Clearing recent emojis (#1215)**: Long-pressing the recents tab now shows a `Clear emoji history` pill under it instead of a dialog in the middle. A tap outside closes it without clearing.
- **Dictionary downloads (#1222)**: When a language has a LeanType dictionary, the HeliBoard downloads in its dictionary dialog are folded. Tap the header to open them. The offline version keeps the list open.

### Fixed
- **Translation without internet (#1210)**: On-device translation with the plugin failed with "No internet connection" when the app had no network access. It no longer asks for a network.
- **Text expander (#1219)**: A regex shortcut that matched only the end of a word no longer deletes the whole word, and tapping its suggestion inserts the replaced text instead of the raw template. Backspace no longer expands a shortcut when `Suggestion only` is on, old expander suggestions are no longer shown for a new word, and placeholders inside copied text stay as they are.
- **Text expander previews (#1093)**: Long previews in the suggestion bar are now cut only at the end, not twice, and get the width their text needs.
- **Dialogs (#1216, #1224)**: Dialogs use less spacing in landscape, the ones with text fields can be scrolled, and a name field in a dialog title no longer sits against the close button.

### Maintenance
- **Beta file names (#1209)**: APK names and release notes of beta builds now include the beta number.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.5-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.5-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.5-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.5-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
