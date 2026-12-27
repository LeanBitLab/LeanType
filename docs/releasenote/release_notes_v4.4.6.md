### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.6

### Added
- **Allow switching by other apps**: New switch in Settings → Advanced → "Allow switching by other apps". Automation apps (Tasker, MacroDroid, ADB) can change the language, layout or mode only when it is on. Before, any installed app could do this. It is off for new installs and stays on for people updating from 4.4.5 or older. If you ran a 4.4.6 beta and your automation no longer switches the keyboard, turn it on yourself. Contributed by @4di-hello.
- **Fade unavailable keys switch (#1227)**: New switch in Settings → Toolbar → "Fade unavailable keys", on by default. When on, Cut fades without a selection and Paste fades without text on the clipboard. Turn it off to keep both looking active. The keys work either way.
- **Loading bar for imports**: Importing a plugin, the gesture engine, a dictionary, a model, a sound pack, the background image or a backup now shows a loading bar. The imports that used to freeze the screen no longer do.
- **Swipe plugin update in its dialog**: The gesture engine dialog now says when a newer swipe plugin is available and has an Update button. The check needs a build with internet access.
- **Split condition for custom layouts**: `keyboard_state_selector` in custom main and functional layouts accepts a new optional `split` key. It can show or resize keys only when the keyboard is split, for example a key repeated on both halves. Hexagonal, kana and number layouts stay whole in split mode, so the condition does not apply to them. Contributed by @gnacho.
- **Monthly support option (#1267)**: The support dialog and support buttons now open the monthly options on GitHub Sponsors and Open Collective. After you open one, the support dialog stays away for 90 days.

### Changed
- **Less memory use (#1295)**: Old keyboards no longer stay in memory after a theme, day/night or settings change, or after switching to another keyboard and back, so memory use grows much less over the day. The swipe word lists are no longer held twice while loading, are freed 15 minutes after the keyboard is hidden and load again when it shows. Converting a dictionary frees the old data, and learned words are read in one pass.
- **Faster swipe dictionary loading**: Swipe typing now reads the dictionary words in one pass, which happens the first time and after an app or dictionary update. On a POCO M2 Pro with a debug build, Romanian (2.4 million words) went from 64.7 s to 7.1 s and English from about 8 s to 3.2 s. An imported gesture library keeps the old reading.
- **Swipe plugin 1.1.1**: If you use the swipe plugin, update it to 1.1.1, which halves its memory use for big languages such as German.
- **Color editor in sections (#1247)**: The Main, More and All tabs are gone. Every color is listed in one view with a card per section: Keyboard, Functional keys, Suggestions, Toolbar, Text editing, Clipboard, Emoji and Gesture typing. The main colors keep their auto switch, saved themes keep working, and a theme with main and other colors exports both.
- **Emoji group tabs (#1249)**: The emoticon and unicode symbol group tabs show a symbol each instead of names.
- **Certificate errors and AI servers**: "Allow insecure connections" now ignores certificate errors only for servers on the local network, and its summary says so. A public server with a self-signed certificate needs its CA installed on the device.
- **Custom voice server address**: An address without `/v1` or `/chat/completions` now shows an error. Before, the audio and your token went to OpenAI instead.
- **AI keys, text expander and password fields**: Proofread, Translate and the custom AI keys do nothing in password fields, including visible ones. Text expander shortcuts no longer expand in hidden password fields.
- **Whisper model check**: A voice model downloaded in the app is checked against its expected SHA-256, and a damaged or replaced file is reported as "Download failed". Browser downloads, imported files and installed models are not checked.
- **HeliBoard dictionary list**: The offline build now folds the HeliBoard downloads below the LeanType dictionary too.
- **User-Agent (#1231)**: Every network request now sends one User-Agent, `LeanType/<version>`, instead of five different hard-coded values.
- **Custom AI key screen**: Going back now discards your changes instead of saving an empty prompt.

### Fixed

#### Typing and suggestions
- **Words typed twice in some forms (#1326)**: In apps that change a field while you type, the next letter could insert the whole word again.
- **Empty suggestion bar (#1326)**: The bar no longer shows divider lines when there are no suggestions.
- **Deleted words (#1243)**: A deleted personal or learned word could stay in the suggestions or swipe results until the keyboard restarted. It is now forgotten at once, also after clearing the learned words. A word added to the personal dictionary reaches built-in swipe typing without a restart.
- **Learned words (#1243)**: Capitalized forms of known words are no longer learned, and words learned at the start of a sentence stay valid.
- **Lowercase forms when swiping (#1243)**: Swiping a word that exists both as a noun and in lowercase offered only the more frequent spelling, for example "Unternehmen" but never "unternehmen" in German. The lowercase form is now offered too.
- **Swipe typing**: A word no longer arrives one step late on slow phones. Words with vowel signs in Indic scripts can be swiped, shifted Turkish keyboards keep both kinds of i apart, and word lists refresh after a dictionary or emoji setting change.
- **Space before brackets (#1236)**: A space you typed is kept before brackets, a colon or a semicolon.
- **Suggestion popup (#1276)**: A tap outside the popup now only closes it.
- **Suggestion count and order**: With the number of suggestions set to Auto, a long word no longer leaves only one word in the strip when 2 or 3 fit. A missing best suggestion, the order of next word suggestions, and clipboard and autofill suggestions replaced by unrelated setting changes are fixed.
- **Missing dictionary**: The suggestion bar shows only the download button, instead of squeezing it next to a few words. Handwriting alternatives, text expander offers, physical key choices and words from a second language are still shown.
- **Crash in the suggestion strip**: With a text expander preview in the strip, a following word that did not fit could crash the keyboard.
- **Cursor, delete and input**: Words in Hindi, Hebrew, Persian and with separate accents are deleted as whole words, deleting an emoji removes all of it (in browsers it no longer removes the text before it), and typing errors with Hangul, Bengali and dead keys are fixed. Live text style no longer moves the cursor or adds a space before punctuation. Typing over a selection, an unknown cursor position, the placeholder jump with a selection, image expansion and Enter in emoji search behave correctly.
- **Dictionaries**: Blocked words survive a dictionary reset, blocking a word with a symbol no longer blocks the plain word, removed words no longer pass the spelling check, the personal dictionary loads for all layouts, and rejecting a swiped word typed with a live text style unlearns it. Fixed a crash when closing a dictionary.
- **Text expander**: An existing shortcut can no longer be overwritten when adding one, unsaved edits are kept on rotation, and shortcuts are not offered inside words. A dollar sign such as "$50" in a regex template is now plain text, and tags no longer replace the wrong text after selecting backwards.
- **Calculator**: Negative numbers are calculated correctly, and only the typed sum is replaced. Tapping the result after a space no longer leaves part of the sum ("12+30= " became "142"), and after moving the cursor it no longer deletes other text.

#### Keyboard, toolbar and layouts
- **Keyboard state**: Fixed an untouchable keyboard after docking a floating one in landscape, a Ctrl or Alt key that stayed marked as locked, blocked glide typing after a cancelled space or delete swipe, lost TalkBack focus, a moved cursor after rotating, and email fields not recognized in web pages.
- **Floating keyboard**: Lifting one finger while resizing keeps the size.
- **Toolbar (#1238)**: The toolbar starts at its first key each time the keyboard opens, unless "Remember toolbar state" is on. Opening the touchpad no longer switches select mode off. Based on work by @Zokii0.
- **Layouts**: Fixed wrong popups, editing qwertz+ opening qwerty, broken layout files being saved, a wrong bracket on Arabic symbols, and the Chinese, Japanese and Korean symbols layout not being selectable.
- **Appearance**: The keyboard updates when the system wallpaper changes, and large background images are scaled down.
- **Autofill icon (#1126)**: The autofill icon is back to its normal size, with the same margin at the side as above and below.

#### Voice, AI, handwriting and scanner
- **Online dictation pieces (#1231)**: Each piece of an online dictation started as a new sentence with a capital letter. The last 200 characters are now sent as context to Groq, OpenAI-style and Gemini services, and for servers that ignore it the first word of a continued sentence loses its capital. Names, acronyms, mixed case words and I keep it.
- **Voice typing**: When voice input is not set up, the voice settings now open instead of a message Android could hide. Dictated text no longer replaces a word you are still typing and gets a space before it. If you move the cursor or type, the rest of the dictation is dropped with a message instead of deleting other text. A failed online piece no longer ends the dictation, a muted microphone stays muted, slow answers are accepted, emoji are not split, and engine or plugin failures show an error instead of a stuck recording bar. With smart punctuation off, numbers, times and addresses keep their dots, commas and colons. A retry after cancel stays out of the next dictation.
- **AI results and translation**: Text typed during a request is kept, and Proofread, Translate and the AI keys stop with "AI cancelled" instead of replacing a very long field with part of its text. An empty reply is no longer typed as "null", retries work, a cancelled plugin translation is not inserted, and your own "Note:" lines and quotes stay. Complete translations from or into Chinese, Japanese and Korean are no longer rejected as cut off. Gemini follows the token limit from the settings, and offline custom AI keys work in an empty field.
- **Language detection for translation**: Korean text with Hanja is detected as Korean, and Ukrainian, Macedonian, Serbian, Kazakh and Belarusian text is no longer taken for Russian when it has their letters.
- **Handwriting**: A late result after Clear or after leaving the field is dropped, a second finger no longer bends a stroke, and Backspace after writing, or writing after a Backspace, keeps the earlier text.
- **Text scanner**: Results that arrive after closing the camera are ignored, dashes at line ends are kept, and a failed photo no longer crashes.

#### Clipboard, backup, downloads and devices
- **Privacy**: A dismissed clipboard suggestion is no longer saved in settings or backups, logs hold text lengths instead of typed text, and incognito mode saves no recent GIFs. Camera photos are no longer taken for screenshots, and recent screenshots do not return after you clear the history.
- **Clipboard (#1272)**: An expired clip could still be pasted. Android's clipboard is now cleared too, if you saved a retention time in the settings (Android 8 or newer). Deleting a screenshot entry no longer clears unrelated copied text, saved images are not removed or reused by mistake, deleted clips leave search results, emoji are not split, and a denied clipboard read no longer crashes.
- **Backup and restore**: The whole backup is checked before any data is replaced, so a damaged backup or full storage no longer leaves a half restore. Settings of categories a backup does not contain are kept. Clipboard images and the newest clips are now in the backup, and a failed restore keeps the clipboard.
- **Plugins, models and packs**: A failed or rejected plugin, language pack, model or sound pack import keeps the working one. CJK and OCR plugin downloads install without blocking the screen, downloads no longer hang forever, failed ones are removed, and update checks refresh. A broken language pack no longer stops the keyboard from starting.
- **Dictionary import**: An imported dictionary now shows as installed with a message, and a failed import shows an error.
- **GIF, stickers and emoji**: The GIF panel no longer keeps loading when the plugin does not answer, clearing a search no longer crashes, only WebP files are sent as WebP stickers, and GIF search, recent emoji, emoji search and long press errors are fixed.
- **Android 6**: The app could not start on Android 6 without the GIF plugin (also in 4.4.5 and earlier). Downloads of plugins, sound packs and dictionaries failed on Android 6 to 7.1.0, which do not know the Let's Encrypt root certificates. Other calls that Android 6 does not have were removed.
- **Other crashes and settings (#1253)**: Fixed crashes with the floating keyboard on very narrow displays and with some clipboard and text expander entries, plus auto-correction levels, the long press slider, the theme picker, the night theme after a restore, blocked words with a comma, personal words with an empty shortcut that could not be deleted, a failed update check shown as up to date, previews of deleted sound packs and the keyboard height after upgrading from very old versions. Long explanations in dialogs are shown above the field instead of being cut off.
- **Missing translations**: 32 empty translations showed as blank text. They now show the English text.

### Maintenance
- **Translations**: Removed leftover color level and emoticon group strings.
- **README (#1310, #1316)**: Added L2TvLauncher and LeanFiles to the app list, updated the dictionary language count to 80 and fixed the Obtainium link.
- **Cleanup and tests**: Fixed leaks of files and listeners, and added backup, plugin, dictionary, clipboard, voice and suggestion tests.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.6-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.6-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.6-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.6-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
