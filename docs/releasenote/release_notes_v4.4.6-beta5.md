### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.6

### Changed
- **Less memory use (#1295)**: Old keyboards no longer stay in memory after a theme, day/night or settings change, so memory use does not keep growing over the day. Learned words are also read in one pass.
- **Back on the custom AI key screen**: Going back now discards your changes instead of saving an empty prompt.
- **Missing translations**: 32 empty translations showed as blank text. They now show the English text.

### Fixed
- **Suggestion popup (#1276)**: A tap outside the popup now only closes it.
- **Space before brackets (#1236)**: A space you typed is kept before brackets, a colon or a semicolon.
- **Learned words (#1243)**: Capitalized forms of known words are no longer learned, and words learned at the start of a sentence stay valid.
- **Privacy**: A dismissed clipboard suggestion is no longer saved in settings or backups, logs hold text lengths instead of typed text, and incognito mode saves no recent GIFs. Camera photos are no longer taken for screenshots, and recent screenshots no longer return after you clear the history.
- **AI results and translation**: Text typed during a request is kept, a cancelled plugin translation is not inserted, and your own "Note:" lines and quotes stay. Complete translations from or into Chinese, Japanese and Korean are no longer rejected as cut off. Gemini follows the token limit from the settings, and offline custom AI keys work in an empty field.
- **Offline AI and translation import**: Fixed the checks on offline model output and on imported translation models.
- **Keyboard state**: Fixed an untouchable keyboard after docking a floating one in landscape, a Ctrl or Alt key that stayed marked as locked, blocked glide typing after a cancelled space or delete swipe, lost TalkBack focus, a moved cursor after rotating, kept text when typing over a selection, and email fields not recognized in web pages.
- **Typing**: Live text style no longer moves the cursor or adds a space before punctuation. Fixed typing errors with Hangul, Bengali and dead keys.
- **Delete**: Words in Hindi, Hebrew, Persian and with separate accents are deleted as whole words. In browsers, deleting an emoji no longer removes the text before it.
- **Swipe typing**: Words with vowel signs in Indic scripts can be swiped, shifted Turkish keyboards keep both kinds of i apart, and word lists refresh after a dictionary or emoji setting change.
- **Suggestions and dictionaries**: Fixed a missing best suggestion, clipboard and autofill suggestions replaced by unrelated setting changes, removed words still passing the spelling check, the personal dictionary not loading for some layouts, a crash when closing a dictionary, and blocking a word with a symbol also blocking the plain word.
- **Voice typing**: Dictated text no longer replaces a word you are still typing and gets a space before it. A failed online piece no longer ends the dictation, a muted microphone stays muted, slow answers are accepted, and a crashed voice plugin ends the dictation with a message. With smart punctuation off, numbers, times and addresses keep their dots, commas and colons.
- **Handwriting**: A late result after Clear or after leaving the field is dropped, a second finger no longer bends a stroke, and a rejected plugin file keeps the working plugin loaded.
- **Backup and restore**: Clipboard images and the newest clips are now in the backup. A restore removes the layouts, fonts and typing history it replaces and applies the restored fonts, background and emoji support.
- **Clipboard**: Deleted or changed clips no longer stay in search results, emoji are no longer split in the clip editor and search, and a newly copied image no longer pastes the previous one.
- **Text expander**: A shortcut that already exists can no longer be overwritten when adding one. Unsaved edits are kept on rotation, and shortcuts are no longer offered inside words. Fixed tags replacing the wrong text after selecting backwards, and cut emoji in clipboard text and previews.
- **Settings**: Fixed the auto-correction levels, the long press slider, a theme picker crash, the night theme after a restore, blocked words with a comma, a failed update check shown as up to date, words with an empty shortcut that could not be deleted, and the keyboard height being lost when upgrading from very old versions.
- **GIF and emoji**: The GIF panel no longer keeps loading when the plugin does not answer. Fixed GIF and emoji search, recent emoji and emoji long press errors.
- **Layouts**: Fixed wrong popups, editing qwertz+ opening qwerty, broken layout files being saved, a wrong bracket on Arabic symbols, and the Chinese, Japanese and Korean symbols layout not being selectable.
- **Sounds and downloads**: A broken sound pack no longer replaces a working one, deleted sound packs no longer play in previews, and plugin and language pack downloads no longer hang forever. Fixed a text scanner crash after a failed photo.
- **Wallpaper background**: The keyboard now updates when the system wallpaper changes.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.6-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.6-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.6-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.6-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
