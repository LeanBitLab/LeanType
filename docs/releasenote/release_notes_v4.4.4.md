### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.4

### Added
- **Text editing (HeliBoard) layout (#1158)**: A fourth layout for the text editing panel, after the HeliBoard one, with arrows, word, line and page jumps, selection, clipboard, undo and redo keys. Its Shift key turns selection mode on and shows the shifted icon while it is on. The word, line and page jump keys extend the selection while selection mode is on. Choose it in `Settings → Secondary layouts`. The default layout is unchanged.
- **Fixed corrections for 36 languages (#1195, #1196, #1198)**: Auto-correction now has a list of common slips for each language, mostly missing apostrophes and accents, such as `dont` to `don't`, `daccord` to `d'accord` or `nao` to `não`, and the lowercase English `i`. The languages are Afrikaans, Arabic, Basque, Belarusian, Bosnian, Bulgarian, Catalan, Croatian, Czech, Danish, Dutch, English, Esperanto, Estonian, French, Galician, German, Greek, Hungarian, Icelandic, Irish, Italian, Latvian, Lithuanian, Luxembourgish, Polish, Portuguese, Romanian, Russian, Serbian, Slovak, Slovenian, Spanish, Swedish, Turkish and Ukrainian. Words you added yourself, app names and corrections you recently reverted are left alone. Auto-correction also fixes unknown words with a capital hit by accident, such as `THe` or `chanGs` (keeping the first capital you typed), and, with the number row shown, a word of four or more letters with one digit typed instead of the letter below it, such as `w0rld`, when only one word fits.
- **Amharic and Tigrinya layouts (#1183)**: New Ethiopic layouts for Amharic and Tigrinya. The consonants are on the keys and their other vowel forms are on long-press, so there is no Shift key. The keys fill the width of the keyboard (#1201). Ethiopic punctuation is on the long-press of the period key, ends sentences and takes part in autospacing. Add them in `Settings → Languages & Layouts`. There are no word dictionaries for these two languages yet, so no suggestions.
- **Select text with the space bar (#1194)**: Swipe up on the space bar and then sideways to extend the selection, for as long as your finger stays down. Turn it on in `Settings → Gestures & swipes → Vertical up spacebar swipe gesture → Select mode`.
- **Auto number of suggestions (#1171)**: `Settings → Suggestions → Number of suggestions` has a new Auto choice that shows as many words as fit on the bar without cutting one, and a single centered word when not even three fit.
- **Keep the sum in the calculator (#1203)**: Long press the calculator result to keep the sum you typed and add the result after it. A tap still replaces the sum with the result.
- **Cancel downloads**: While a model, dictionary, sound pack, language pack or plugin is downloading, a `Cancel` button now takes the place of `Download`.
- **Installed build on About and Updates (#1163)**: Both screens now name the installed build: Standard, Offline, Standard Lite or Offline Lite. Beta builds also show their beta number next to the version on the About screen (#1193).

### Changed
- **Auto is the default number of suggestions (#1171)**: If you never changed the number of suggestions, the bar now uses Auto instead of 3. A number you chose yourself is kept.
- **Holding delete removes whole words (#1193)**: With this option on, word deletion now starts only after your `Key long press delay`, so a short hold no longer removes whole words by accident. The option has moved from `Settings → Text correction` to `Settings → Preferences`.
- **Text editing panel**: Keys no longer show a press preview. Keys with a long-press action show the long-press bar of the toolbar keys, following `Settings → Toolbar → Show long-press hint pills`.
- **Voice model downloads keep running**: A voice model download now continues when you close its dialog, and its settings row shows the progress.
- **Layout and color pickers (#1200)**: Text fields now have rounded corners, and the plus icon for a new layout or color theme is now an `Add` button.

### Fixed
- **Voice dictation lost after cancel (#1208)**: When voice processing timed out, the plugin kept recognizing in the background and could lose the next dictation. The keyboard now cancels the plugin's recognition. This needs voice plugin 1.0.7, which fixes the lost dictation after a cancel. Based on the change in #1002 by 4di-hello.
- **Voice plugin errors**: When voice input fails, the reason is now also shown as a short message on screen, since the suggestion strip can be hidden or cut it off. A refused plugin connection now gives a reason.
- **Voice model shown as installed**: A model is no longer reported as installed when the voice plugin refuses the keyboard.
- **Keyboard hiding on toolbar taps (#1184)**: A quick tap that slid a little on a toolbar button could count as a swipe and hide the keyboard. Toolbar swipes now need the distance set in `Vertical swipe threshold`, under `Settings → Gestures & swipes`. It now goes from 5 to 100 dp in steps of 5 (default 25).
- **Arrow keys leaving the text field (#1158)**: Pressing an arrow key at the start or end of the text no longer moves the focus out of the field or closes the keyboard. Empty fields, fields with a selection and apps without normal text input, such as terminals, still get every arrow.
- **Shift in password fields (#1179)**: Pressing Shift for the next letter could also change the capitalization of what you had already typed in a password, where the change is not visible. Shift no longer recapitalizes the typed word in password fields.
- **Swipes after switching keyboards (#1128)**: After you switched to another keyboard and back, the first swipes could give no words while the swipe engine was loading again. The engine is now kept and works right away.
- **Swipe delete selecting text again (#1062)**: In apps that report the cursor position late, an old report arriving during a swipe on Backspace could reset the swipe. Such reports are now ignored while you swipe.
- **Overlapping emoji (#1164)**: An emoji wider than its key, such as a joined emoji that the font splits, is now shrunk to fit even with emoji scaling off, so it no longer covers the next key.
- **Personalized suggestions off (#1042)**: With `Personalized suggestions` off, words you typed or picked recently are no longer ranked higher.
- **Back to text editing**: `ABC` on the clipboard or numpad now returns to the text editing panel when you opened them from it.
- **Close button for autofill suggestions (#1126)**: The password manager's suggestions and the close button are now inside one pill, like the clipboard suggestion.
- **Handwriting bottom row names (#1197, #1199)**: The two handwriting bottom row layouts now have proper names in the layout settings instead of names with underscores.

### Maintenance
- **Security: dictionary export (#1165)**: A crafted or damaged dictionary with a very long chain of previous words could write past the end of a buffer when its word pairs were exported. The chain depth is now capped. Thank you pedrxd.
- **Docs**: The README and feature guide cover 4.4.2 and 4.4.3, the swipe plugin, the dictionaries repository, and list dictionaries, sound packs and language packs in a table.
- **CI**: Stable releases are now announced on Telegram.
- **Tests**: The input test message lists are now thread-safe, which fixes a rare random test crash.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.4-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.4-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.4-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.4-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
