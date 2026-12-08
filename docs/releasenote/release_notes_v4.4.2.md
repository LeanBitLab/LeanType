### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.2

### Added
- **Open-source swipe typing (#1098)**: Swipe typing can now use the open-source OpenSwipe engine (MIT) as an optional companion plugin. It is a separate APK, so the keyboard APK did not grow. The keyboard checks the plugin's signing key before loading it, then decodes swipes through it at runtime. To use it, go to Settings → Gesture typing → Load gesture typing library and choose Download or Import for the Default engine. It works for every language that has a dictionary: English, French, German and Spanish use the trained model, other languages are matched by the shape of the swipe, so accuracy varies with the dictionary. Please report languages that work badly. The plugin needs LeanType 4.4.2 or newer.
- **One swipe engine at a time**: The gesture engine dialog lists the Default (open-source plugin) and Google engines, each with its own status and Download, Import and Delete buttons. Installing one removes the other, so the engine in use is always the one shown as active. A library that your phone provides itself cannot be removed, the plugin is used instead while it is installed.
- **Gesture typing plugin in Updates**: The gesture typing plugin is now listed in Settings → Updates, so you can see its version and update it like the other plugins.
- **Clipboard history limits as sliders (#1099)**: History retention is now a stepped slider from 1 minute up to 1 year, plus a no limit option. The item limit is a stepped slider from 5 to 500, plus no limit. Pinned clips are still kept and do not count toward the limit. Find it in the clipboard history retention setting.
- **Long texts with offline AI**: In the offline build, proofreading now works through a long text line by line, splitting long lines after sentences, and shows how far it is. List markers, blank lines and indentation stay as they are, and a line the model cannot correct keeps its original text. Translation runs in larger parts and only replaces the text if all of them succeed. The limit for these two is raised from 12,000 to 30,000 characters, with bigger parts on phones with more than 7 GB of memory. Custom key prompts still send the whole text and keep the 12,000 limit.

### Changed
- **Consistent Import, Download and Delete buttons**: Dialogs for plugins, language packs, dictionaries, translation models, sound packs and handwriting models now use the same Import, Download and Delete buttons in the same style, with Delete in the error color.
- **Dictionary downloads and personal dictionaries**: The download buttons on the dictionary pages are filled buttons, and Import for personal dictionaries moved from the floating button to the three-dot menu. Search fields in settings have rounded corners.
- **Check for updates in offline builds**: The Updates screen of the offline build now has a Check for updates row that opens the GitHub releases page, instead of only a notice that offline builds cannot check by themselves.
- **Toolbar look**: The toolbar scrollbar is thinner, lighter and rounded, and the gap after the expand key is gone.
- **Chat format for offline models**: The offline build now sends the instruction and your text as chat messages, so the plugin can use the format stored in the model. This needs Offline AI Plugin v1.0.2. Older plugins keep using the plain prompt.
- **Toolbar toggle keys**: Toggle keys that are off, such as incognito or selection mode, now have the same icon color as the other keys. The highlighted background still shows when one is on.
- **Toolbar icons (#1080)**: Several toolbar icons are evened out in size, including autocorrect, proofread, translate, numpad, settings and one-handed mode. The GIF and Font style icons are redrawn.
- **Selected font style**: The selected font style no longer shows a tick.
- **Japanese and Chinese input plugin**: The keyboard now passes the full language, so the plugin can tell Traditional Chinese (zh-TW, zh-HK) from Simplified.
- **Select Word and word lookups follow the layout (#1110)**: After switching to a layout with another script, Select Word and the word lookups now use the script of that layout instead of the previous one.

### Fixed
- **Select Word in any script (#1110)**: Select Word now selects the word at the caret in any script.
- **Text expander shortcuts made of digits (#1092)**: Digit-only shortcuts are now offered in the suggestion strip and replace the typed digits when chosen. The chip stays in the strip after the strip refreshes.
- **Numbers typed by mistake inside a word (#1005)**: A low tap on a number key in the middle of a word is taken as the letter below it when that makes a dictionary word. The Numbers toggle is unchanged.
- **Pinned clipboard images blanked by cache cleaners (#1094)**: Clipboard and pinned images are now stored in the app's files folder instead of the cache, so cache cleaners no longer turn them blank.
- **OCR plugin crash on mixed-ABI devices (#1105)**: Plugin native libraries are extracted only for the ABIs the process can load, which fixes the OCR plugin crash on devices that support more than one ABI.
- **OCR Paste (#1030)**: Paste in the OCR scan result inserts only the text that is selected.
- **Floating keyboard and the gesture navigation bar (#1090)**: The floating keyboard can no longer be dragged or resized behind the gesture navigation bar, and its handle stays above it.
- **Shrinking a selection with the space swipe**: A selection made from the end of the text can now be shrunk with the space swipe.
- **Swipe plugin crash in release builds**: Loading the open-source swipe typing plugin could crash the keyboard in release builds, because the code shrinker changed the interface the plugin relies on. The interface is now kept intact. This was checked in the release build's code, not yet on a device.
- **Font style strip**: The strip shown when picking a font style now follows the keyboard theme, and its close button matches the style chips. Without key borders it keeps the toolbar button color so it stays visible.
- **Backup restore**: Restoring a wrong or damaged file deleted the selected data before anything was read. The file is now read completely first, and only the kinds of data it contains are replaced.
- **AI actions keep your text**: Proofreading and translation of the whole text no longer select it while the AI works. The result is dropped if the text changed in the meantime. A proofread result shorter than 70% of the input is rejected, and translation introductions are only removed at the start of the answer when they end with a colon.
- **Failed plugin imports**: When a new offline AI, text recognition or Japanese input plugin file fails to load, the previous one is kept.
- **Offline model loading and cancelling**: A model whose last load never finished is no longer loaded again in advance, and it is not unloaded while a request is using it. Cancelling a request now also stops the model with Offline AI Plugin v1.0.2, so the next request does not wait for it.
- **Extra space below the keys in landscape (#1029)**: With 3 button navigation and the navigation bar at a side, the keyboard no longer adds bottom padding.
- **Reverted accent changes (#1074)**: When you revert an autocorrection that only changed the accent of a one or two letter word, such as "e" to "è", it is now remembered until the learned words are cleared. Nothing is stored in incognito mode.
- **Voice dictation (#1078)**: Dictated text is no longer written into another field or a password field after the input restarts. Recording stops at once when the plugin cannot start a session, and a pending silence timeout no longer cancels a later or finishing dictation.
- **Voice input app language (#1078)**: Switching to a voice input app now picks its entry for the keyboard language, if it has one.

### Maintenance
- **Docs and store listing**: The README mentions the layout and UI language counts, and the store titles and English short description now mention the keyboard.
- **CI**: The badge update rebases onto main before pushing.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.2-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.2-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.2-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.2-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |

A note: funding is running low while the work keeps growing. If LeanType is useful to you, please consider supporting its development. It stays free either way.
