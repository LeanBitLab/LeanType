### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.7

### Added
- **Flick typing (#1355, #1187, #1188)**: `Settings → Gestures & swipes → Configuration → Swipe on letters` now has three choices: Gesture typing, Flick typing or None. The setup wizard has the same choice. With Flick typing, a short flick up on a key types its symbol and a flick down types the capital letter, and you can swap the two or change the flick distance. Your current choice is kept. If you tried the separate flick APK of an early beta, install the standard one over it and choose Flick typing once. Thanks to @Kommynct for flick typing and to @AsafMah for shortcut actions (#241), which it builds on.
- **TinyASR voice models (LeanType-Voice-Plugin#15)**: 38 small speech models of 30 to 40 MB for more than 70 languages, at the top of `Settings → Plugins → Voice Input → Manage & Download Models`. They need Voice plugin 1.1.2 or newer. TinyASR can't detect the spoken language, so it uses the language of your keyboard. A Whisper model you already use keeps working.
- **Several TinyASR models at once (#1376)**: Keep one model per language, and LeanType uses the one that matches your keyboard.
- **Text while you speak (LeanType-Voice-Plugin#15)**: With "Transcribe while speaking" on and a TinyASR model for the language, the text shows up as you speak and is corrected as the sentence goes on.
- **More sound packs (#1385)**: The sound pack list keeps showing our own packs, and "All" opens the packs from other projects too, 32 in total. In the standard version they appear in the same list, and search looks through all of them. The offline version opens the list in your browser. New packs show up without an app update, and downloads now come from the releases of the sound pack project.
- **Delete several personal words (#1350)**: Long press an entry in a personal dictionary to start selecting, tap other entries to add or remove them, and delete them together. Contributed by @Kommynct.

### Changed
- **Cancel during voice input**: The cancel button now also removes the text of that dictation. Closing the keyboard or an error keeps it.
- **More symbols popups (#1124)**: "More symbols" is now its own entry for popup keys and key hints, so it can be ordered and switched on or off separately from "Symbols".
- **Japanese 12-key flicks (#1355)**: The Japanese 12-key layout always has its flicks, whatever you choose for "Swipe on letters". Only a full keyboard swipe gesture replaces them.

### Fixed
- **Crashes (LeanType-Voice-Plugin#17, #1342)**: Opening "Direct Switch Target IME" with the same language enabled twice no longer closes the settings, and failed suggestions no longer close the keyboard on Android 13 and newer.
- **Capitals in search and sign-in fields (#1375)**: Fields that do not ask for capitals, such as user names, sign-in fields and Google's search box, no longer start with one. If a chat box that does not ask for capitals should get them, turn on "Force auto-capitalization".
- **Voice plugin reported as not installed (LeanType-Voice-Plugin#12)**: On some Motorola phones the "Manage background apps" battery setting hides the installed voice plugin. LeanType can't prevent this, but it now names the setting to turn off.
- **Leaving caps lock (#1331, #883)**: After a long press on shift turned caps lock on, one tap on shift now turns it off again.
- **Dictionary shortcuts and keyboard layout (#1358)**: Typing `bern` on Colemak or Dvorak is no longer changed to `been`: a built-in shortcut is only applied automatically if the changed letters fit the keys of your layout. Contributed by @Kommynct.
- **Symbol at the end of a word**: A word ending in `%`, `#`, `$`, `~` or `^`, such as `%date%`, is no longer autocorrected, unless it is a shortcut of exactly that text.
- **Digit inside a word (#1343)**: Picking a suggestion for a word with a single digit between letters now replaces the whole word.
- **Backwards selections (#1354)**: Shift, quotes and appended AI results now work on a selection made from right to left.
- **Delete in terminals (#1356)**: With whole word deletion on, holding delete now continues character by character in terminals.
- **Cleared text came back in Japanese and Chinese**: When an app empties its text field, for example after sending a message, the old text no longer returns with the next key.
- **Swipe typing in two languages**: A newly added second language now works without restarting the keyboard.
- **Toolbar and suggestions (#1349, #1347)**: After a key such as Undo, the toolbar stays open until you type the next letter. The clipboard suggestion fades in only when it appears, and the chosen number of suggestions is used with a split toolbar too.
- **Held keys and screen readers (#1188)**: A pressed key is now visible in all themes, and screen readers are offered only the actions a key really has. Based on work by @Kommynct.
- **AI settings in backups (#1321)**: General settings backups now include the AI models, custom server address and translation languages. API keys and tokens are still only saved if you choose API keys. Contributed by @aacero.
- **Border around suggestions (#1386)**: With a background image, suggestions no longer get a border if the suggestion strip has its own solid color. If the image is visible behind the strip, the border stays, and it is now black or white depending on the color of the text.
- **Smaller fixes (#1336, #1371)**: GIF search errors are no longer drawn over old GIFs, pasting from the screenshot suggestion uses the compressed image when compression is on, cancelling a dictionary download no longer crashes, and the day and night theme colors are labelled.

### Maintenance
- **Release posts (#1328, #1329, #1330, #1332)**: Stable releases are now also posted to Discord, with clearer labels and links.
- **Build (#1279)**: Pull request builds reuse the saved Gradle cache instead of downloading everything again.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.7-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.7-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.7-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.7-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
