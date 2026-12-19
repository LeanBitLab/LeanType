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
- **Transcribe while speaking for online voice (#1231)**: The `Transcribe while speaking` voice setting now also works with the online providers (Groq, OpenAI, Gemini), not only offline. Your dictation is sent in pieces while you talk, pieces that wait in the queue are merged into one request, and a piece that fails is retried once. Audio that could not be sent is kept for the retry action. The setting is shown when online or offline voice is on. It is not a live connection: the OpenAI realtime connection is not used.
- **Dimmed Cut and Paste toolbar keys (#1227)**: Cut fades when nothing is selected, and Paste fades when the clipboard has no text (empty or image-only). The state refreshes when you switch to another text field. Copy never fades, because without a selection it copies the whole field. The keys stay tappable, so nothing changes in how they work.
- **Clipboard pin and unpin icons**: In the long-press pill and the multi-select bar, pinned clips show the pin icon tilted 45 degrees as the unpin action, and pin and unpin use the normal icon colour instead of the accent colour.
- **Select mode key icon (#1242)**: The Select mode toolbar key had the same icon as Select word. It now uses the select icon turned by 45 degrees, so the two keys can be told apart.
- **Dictionary downloads (#1222)**: When a language has a LeanType dictionary, the HeliBoard downloads in its dictionary dialog are folded. Tap the header to open them. The offline version keeps the list open.

### Fixed
- **Translation without internet (#1210)**: On-device translation with the plugin failed with "No internet connection" when the app had no network access. It no longer asks for a network.
- **Autospace after text expansion (#1225)**: Picking a text expansion chip now adds the space the same way picking a normal suggestion does, following the existing `Autospace after picking a suggestion` setting. No new setting.
- **Toolbar swipe distance (#1184)**: One slider (`Vertical swipe threshold`) set both the spacebar swipe step and the toolbar swipe distance, so a value long enough for the toolbar made the spacebar hard to use. Toolbar swipes now need twice the vertical swipe threshold, so you can keep the spacebar step short.
- **Autofill suggestions (#1126)**: Suggestions from a password manager no longer show a second pill behind the chips, and the autofill and screenshot chips leave the same margin on the left, top and bottom around the app icon. The margin is not yet verified with an autofill provider on a device.
- **Text expander (#1219)**: A regex shortcut that matched only the end of a word no longer deletes the whole word, and tapping its suggestion inserts the replaced text instead of the raw template. Backspace no longer expands a shortcut when `Suggestion only` is on, old expander suggestions are no longer shown for a new word, and placeholders inside copied text stay as they are.
- **Text expander previews (#1093)**: Long previews in the suggestion bar are now cut only at the end, not twice, and get the width their text needs.
- **Text editor keys in Holo style (#1244)**: In the Holo style the text editor panel keys (Cut, Copy, Paste, Select, Undo, Redo and the others) had no visible fill, so their labels were nearly invisible in many colour themes. The keys now get a visible fill and the labels are readable again.
- **Dictionary download and missing dictionary dialog (#1245)**: A LeanType dictionary that is installed now shows Delete instead of Download. The dialog shown when you enable a language without a dictionary now lists the LeanType download first, with the HeliBoard dictionaries folded below it like in the dictionary dialog.
- **Settings search is not learned (#1246)**: Words typed into the search fields in settings, for example when searching the learned words to delete one, are no longer learned by the keyboard.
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
