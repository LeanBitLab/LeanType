### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.3.9

### Added
- **Japanese 12-key kana layout (#936, #938)**: Japanese now has a four-row kana grid layout named 12-key (かな), with its own side keys. Long-press gives the rest of each kana row, including voiced and small kana, and these popups stay even if layout popups are turned off. Split mode and gesture typing are off on this grid, and a custom copy of the layout keeps this behaviour if you keep its kana-grid line. Kanji suggestions need CJK plugin v1.0.3 or later.
- **Hold physical keys for popup characters (#969)**: With a physical keyboard, the first press types as before, and holding the key shows the popup characters of the matching on-screen key in the suggestion bar, using your popup settings and layouts and following the number of suggestions in the bar. Tap one or use the suggestion shortcut to replace the typed character, without adding a space, learning or auto-correction. On keyboards that type digits with Alt, such as the Titan 2 Elite, Alt plus the key that types 1-9 also picks while the choices are shown, if the shortcut is set to Alt + number or the number keys. Typing something else or moving the cursor keeps the typed character. It does not work with CJK or Korean keyboards. It is off by default, in `Settings → Advanced → Hold physical keys for popup characters` under Physical keyboards and experimental.
- **Language switch on space long press (#790)**: The old on/off switch for opening the input method picker is now a choice in `Settings → Preferences → Change input method with space key`: Choose input method (the default), Switch language, or None. Switch language does what the language switch key does, following Language switch key behavior. Your earlier on or off choice is kept.
- **Learned words screen (#948)**: `Settings → Languages & Layouts → Dictionaries → Learned words` (also reachable from `Settings → Suggestions → Learned words`) lists the words learned from typing for your current languages, most used first. You can search them, delete single words, or use the trash can in the top bar to clear all learned words and next-word suggestions in all languages after a confirmation. Your personal dictionary and blocked words are kept. This replaces the separate Clear learned words entries.
- **Clipboard history entry limit (#987)**: The History retention setting (formerly History retention time) has a second slider that limits how many unpinned clips are kept, from 10 to 500, with no limit by default. The oldest clips above the limit are removed, but not while the clipboard is shown. Pinned clips are kept and don't count. It is in `Settings → Preferences → History retention`.
- **Cursor swipe distance (#942)**: `Settings → Gestures & swipes → Cursor swipe distance` sets how far the finger moves for each character when you move the cursor on the space bar or with the full keyboard swipe, or delete by character on the delete key. It ranges from 5 to 40 dp and defaults to 10 dp, which behaves as before. Word-by-word delete and the language swipe distance are unchanged.
- **Text expander sorting (#962)**: A Sort by control above the shortcut list offers Oldest (the default), Last added and Alphabetical. The bulk editor lists shortcuts in the chosen order, and saving it keeps the order in which they were added.
- **Better settings search (#901, #902)**: Search terms of 3 or more letters also match parts of words in setting titles and descriptions, such as inside German compound words. Some settings can also be found by extra related words in English and German.

### Changed
- **Learning from retyped swipes (#946)**: If you delete a swiped word and type one of the swipe's other candidates in its place, LeanType now learns from it, also with suggestions hidden. Nothing is learned in incognito mode, in fields without suggestions, or with Personalized suggestions off, which now also applies to picking another suggestion after a swipe.
- **Delete swipe travel (#951)**: A sideways word delete swipe needs more finger travel for the first words, so a short flick no longer removes several. Moving back a little past the point that selected a word deselects it.
- **Toolbar folds for swipe suggestions (#870)**: With Auto hide toolbar on, an open toolbar now also folds away to show the suggestions of a finished swipe.
- **Auto-add learned words (#975)**: The setting Add words to personal dictionary is renamed Auto-add learned words, and its description says that learned words go to the device's personal dictionary.
- **Key corner radius**: Chips, cards, buttons and panels on the keyboard now follow the key corner radius setting.
- **Dialogs**: The clear recent emoji, missing dictionary and keyboard picker dialogs follow the keyboard theme's colours and corners. Settings dialogs use the screen width and stay above the keyboard, so their buttons remain visible. Text expander dialogs match the other settings dialogs, with a warning colour for delete and discard.
- **Text expander and menus**: The bulk editor is restyled to match the other settings screens, with system bar icons that follow the theme, and its placeholder chips are lighter and scroll to the screen edge. Menus use a three-dot button, and the bulk editor's load, save and restore actions are named menu entries.
- **Cleaner popups**: Long-pressing a clipboard item no longer dims the list, and its action popup has the same rounded corners as the clipboard cards without an outline or card shadow. The handwriting close key shows no key preview, the missing dictionary dialog has no second Close button, and the dialog close button is clearer.
- **Battery (camera and voice)**: The camera no longer stays on if text scanning is closed or the keyboard is hidden while it is still starting. Voice input can no longer leave the microphone on after an early stop, silence or a plugin that never answers, and the voice plugin is released after it crashes or a call fails.

### Fixed
#### Typing and input
- **Suggestions after backspace in browsers (#937)**: After a space and a backspace in a web text field, tapping a suggestion could add it to the end of the word. The keyboard now picks the word up again.
- **Capital I (#961)**: With auto-correct on, a typed "i" could stay lowercase since v4.3.7. The dictionary's correction to "I" is kept again.
- **Space after delete swipe (#950)**: A word delete swipe no longer removes the space before the word. Right after the swipe, sentence punctuation replaces that space so it attaches to the previous word, unless your setting to preserve the space before punctuation applies.
- **Held delete in slow apps (#972, #971)**: Holding delete could keep deleting after you released it in slow apps such as browsers. The extra deletes now wait for the app to catch up, while apps that keep up still get full speed.
- **Learned words (#983)**: Apostrophes were saved as commas, so "I'm" was learned as "I,m", and certain real letters and separately typed accent marks could be changed when a word was learned. Words already learned with a comma stay until you delete them in Learned words.
- **Undone corrections**: If you undo more than one correction for the same typed word, all of them are now remembered. Picking one of them by hand only allows that one again.
- **Japanese comma and period (#933)**: With the Japanese CJK engine, picking the Latin comma from the popup of 、 or the Latin period from the popup of 。 now inserts it instead of turning it back into the Japanese mark.
- **Incognito detection**: Settings now reload when a text field's input options change. A field that asks for no personalized learning, such as a private browser tab, is treated as incognito even after a similar field in the same app, and incognito no longer stays on afterwards.

#### Keyboard, panels and AI
- **Split keyboard settings on tablets (#940)**: On large screens without a hinge, the Enable split keyboard switches (portrait and landscape) and Split distance now work, and the duplicate unfolded split settings are hidden. Tablets still start split by default. This has not been tested on a tablet.
- **Split settings on foldables and phones (#940)**: The toolbar split key on an unfolded foldable no longer changes the folded screen, and Split keyboard when unfolded applies to both orientations again. On phones, a value saved with the toolbar key no longer overrides the landscape split switch. This has not been tested on a foldable.
- **Floating mode**: Some apps close the keyboard right after you switch to floating, which ended floating mode when Remember floating mode was off. Floating mode is now kept so the keyboard comes back floating. This has not been confirmed on a device.
- **Readability and visibility**: Clipboard and calculator suggestion chips are visible again with dynamic colours. The touchpad close button, text on accent buttons and the selected GIF tab are readable.
- **Panels and search bars**: The handwriting, OCR and GIF screens for a missing plugin show only a heading and button and fit their area, and the OCR one can be closed. Keyboard search bars have a background, emoji search drops an extra icon, and the clipboard strip's close and selection buttons match the size of its other keys.
- **AI cancel key (#890)**: The cancel X now shows only on the toolbar key that started an AI request. Tapping the translate key or a custom AI key while a request runs cancels it, as the proofread key already did.
- **Offline AI requests (#949)**: A new Offline AI request now waits for the previous generation to finish instead of failing with "Context is busy". A request cancelled while waiting does not start.

### Maintenance
- **Docs and tests (#939)**: Corrected feature claims and settings paths in the README and feature guide, added unit tests for the new and fixed behaviour, and updated an outdated layout test.
- **Release checks (#952)**: Beta releases no longer require social posts in the release check.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.3.9-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.3.9-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.3.9-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.3.9-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
