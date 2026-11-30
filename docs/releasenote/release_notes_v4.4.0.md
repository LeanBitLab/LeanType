### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.0

### Changed
- **Suggestion strip chips**: The clipboard, screenshot, calculation and text expander chips now share one design and are as high as the visible background of a toolbar key. The close button has a lighter background with equal margins at the end of the chip, and the clipboard chip no longer shows an icon.
- **Text expander list**: The redundant Photo badge is gone from the shortcut list.

### Fixed
- **Short word auto-correction (#1005)**: Unknown three letter words can now be corrected when one letter was hit on a neighboring key and the suggestion is confident enough, like "hry" to "hey". Two swapped neighboring letters are still corrected, slang like "omg", "idk" or "lol" stays, and two letter words are unchanged.
- **Unwanted all caps when typing**: When the dictionary only knows the all caps form of a word (such as "btw", "usa" or "tv" in English), typing it in lower case or with only the first letter capitalized no longer replaces it. The all caps word remains a suggestion. Dictionary whitelist entries, exact shortcuts and a single capital like "I" are still applied, and words in your personal dictionary keep their capitals.
- **Unwanted all caps when swiping**: A swiped word is no longer committed in all caps unless asked for. The word without all caps is put first, with the all caps form as the next suggestion. Words added to the personal dictionary keep their capitals.
- **Text expander undo (#1000)**: After backspace undoes an expansion, the next space no longer expands that shortcut again. It stays unexpanded until you delete part of it or move the cursor. Deleting the space after it also no longer leaves the keyboard out of sync with the text.
- **Several expansions in the strip (#998)**: A long expansion preview in the center no longer shrinks the suggestion strip to a single suggestion; it is shortened with an ellipsis. Partial matches show only the expansion, without the shortcut prefix.
- **Number of expansion matches (#998)**: The text expander now follows the "Number of suggestions" setting instead of offering at most 3 matches. It still offers at least 3, so a third one stays reachable in more suggestions.
- **Auto show toolbar on open (#1004)**: The setting now applies only when the keyboard opens. A toolbar closed by auto hide no longer comes back over the next word suggestions.
- **Wallpaper in floating mode (#1007)**: Floating mode shows your keyboard wallpaper with rounded corners instead of a solid color. Over a wallpaper, the floating controls get an opaque backing so they stay visible.
- **Wallpaper and navigation bar**: On Android 15 and newer the wallpaper now shows behind the navigation bar. Setting a wallpaper switches "Color navigation bar" off, and you can switch it on again. Removing the last wallpaper restores it, unless you changed it in the meantime.
- **Picking a wallpaper**: Fixed a crash when a wallpaper was picked while the keyboard was showing.
- **Dialog titles**: Message and confirmation dialogs that showed an empty header next to the close button now have a title.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.0-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.0-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.0-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.0-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
