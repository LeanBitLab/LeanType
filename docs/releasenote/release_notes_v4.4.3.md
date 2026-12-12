### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.3

### Added
- **Swipe typing in all active languages**: With multilingual typing and the open-source swipe engine plugin, a swipe can now produce words from every active language of the layout, not only the main one.
- **LeanType dictionaries**: The language's dictionary dialog (Settings → Languages & Layouts → Dictionaries) now lists a LeanType dictionary for 37 languages above the HeliBoard downloads, with autocorrect words and next-word suggestions in one download. Pick Lite or Full (Full has more next-word suggestions). The standard flavor downloads it in the app, checks the file's checksum and shows Upgrade when a newer version is published. The offline flavor opens the releases page so you can import the zip. Five languages are marked beta.
- **Choose the main dictionary**: A language can now hold the HeliBoard, LeanType and an imported main dictionary side by side, and a radio button picks the one in use. Next-word data belongs to the LeanType dictionary: it is used only while that one is selected and is deleted with it. A next-word dictionary that closes the keyboard while loading is removed on the next load instead of causing a crash loop.
- **Language zip import**: The dictionary import now also accepts a language zip holding a main dictionary and next-word data, and installs both as the LeanType dictionary. A zip that is damaged or incomplete is rejected.
- **Color themes with previews (#1147)**: The theme list now shows a small preview for each theme and lists the LeanType themes first, then the HeliBoard ones. A saved custom theme with the same name as a new built-in theme stays and hides the built-in one.
- **Dictionaries for 71 languages**: The LeanType dictionaries repository (LeanBitLab/LeanType-Dictionaries) now holds 71 languages: 49 ready and 22 beta. New beta languages include Tamil, Kannada, Malayalam, Telugu, Kabyle, Tagalog and Serbian.
- **Emoji dictionary with the language pack (#1152)**: Each dictionary zip now contains the emoji dictionary (emoji.dict) for languages that have emoji names. It is installed together with the pack and removed with it, and also removed when you add your own emoji dictionary for that language.

### Changed
- **Dictionary backups**: Backups now include the next-word dictionary files.
- **Dictionary dialog**: The "Installed on device" subtitle under installed dictionaries is gone.
- **Only official plugins**: Release builds load only the official LeanType plugins and show a message when one is rejected. A rejected translation or handwriting import keeps the plugin that was already installed.
- **Swipe word lists saved ahead (#1128)**: The word lists of your enabled languages are saved when the dictionaries load, so the open-source swipe engine does not have to read them on the first swipe after you switch language.
- **Settings on their own pages (#1153, #1157)**: Appearance is split into seven screens: Theme, Key borders, Size, layout and fonts, Emoji, Foldable and large display, Key appearance and hints, and Key popups and previews. Preferences, Text correction, Suggestions, Gestures, Toolbar, Advanced and Secondary layouts now open each category on its own page instead of fold-out sections. Toolbar has Configuration, Layout and Toolbar behavior, and Secondary layouts has Symbols and Numbers groups. Saved settings are unchanged.
- **Dictionary list shown at once**: The dictionary dialog shows the last read list while it is fetched again, with a loading row only the first time. The setup wizard offers the LeanType dictionaries above the HeliBoard ones, and Import moved up.
- **Swipe engines kept for two keyboards (#1151)**: The open-source swipe engine now keeps the engines of the last two keyboards, so switching back and forth does not rebuild them.
- **Backspace after tapping a suggestion (#1154)**: With "Backspace reverts autocorrect" on, tapping a suggestion over a word you had started typing (for example compa to company) was taken back by Backspace. Backspace now edits it. Automatic corrections and suggestions tapped without typing first (next word) are still reverted. Reporters of #1154: please try this beta.
- **English dictionary only where it fits**: The LeanType English dictionary is offered only for regions whose spellings fit, instead of other English regions falling back to the US one. A region with its own dictionary in the list gets that one.

### Fixed
- **Crash on window change (#1127)**: The keyboard no longer sets window attributes or makes window changes while the system has removed its window, including on a configuration change and the rebuild after a theme change. Navigation and status bar changes are skipped in that case.
- **Swipe while another finger holds a popup (#1160)**: Swiping with one finger while another finger held a key popup (long press, then swipe with the other hand) lost the swipe preview and its tail result. The swipe now ends normally and its preview stays on the keyboard.
- **Swipe plugin refused on Android 6 to 10**: Release builds rejected the correctly signed open-source swipe typing plugin on these Android versions. It now loads.
- **Plugins built for another processor (#1105)**: Importing a plugin made for a different CPU type succeeded and then crashed the keyboard on first use. Such a file is now rejected, and plugin downloads pick the file that matches your device.
- **Hidden keyboard window (#1006)**: The keyboard no longer makes its window visible while it is hidden when it refreshes the screen insets, which could leave an unseen full screen window behind.
- **Learn a word the second time (#1150, #1061)**: An unknown word is now learned the second time you type it.
- **Accents and swapped letters in three-letter words**: A missing accent now counts as a typing slip, and a swapped-letter candidate that scores close to the first one is preferred, so autocorrect restores them in short words.
- **OCR without camera permission**: The OCR button used to show a toast, open the OCR settings and close the panel, which looked like a crash. The panel now stays open, says why, and has a button to the settings.
- **Sound packs and translation imports**: A sound pack with the id "." or ".." removed every installed pack, and a translation zip that could not be unpacked was reported as imported and could overwrite a working model. Both are now refused.

### Maintenance
- **Security: backup restore (#1149)**: Restoring a backup now rejects entry names containing ".." so a crafted backup cannot write files outside its folder. A backup with only such entries is rejected.
- **Security: dictionary reader (#1155)**: A crafted version 2 dictionary could write past the end of a buffer while reading words. Code point writes are now bounded. Reported by pedrxd, thank you.
- **CI**: The typing, backup and import unit tests run on pull requests.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.3-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.3-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.3-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.3-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |

A note: funding is running low while the work keeps growing. If LeanType is useful to you, please consider supporting its development. It stays free either way.
