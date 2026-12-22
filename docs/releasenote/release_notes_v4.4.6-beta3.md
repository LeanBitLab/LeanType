### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.6

### Added
- **Allow switching by other apps (#1264)**: New switch in Settings → Advanced → "Allow switching by other apps". Automation apps (Tasker, MacroDroid, ADB) can change the language, layout or mode only when it is on. Before, any installed app could do this. It is off for new installs and stays on for people updating from 4.4.5 or older. If you already use a 4.4.6 beta and switch the keyboard from Tasker, MacroDroid or ADB, turn it on yourself: the automatic step does not run between betas with the same version code.

### Changed
- **Certificate errors and AI servers (#1261, #1262)**: "Allow insecure connections" now ignores certificate errors only for servers on the local network, and its summary says so. A public server with a self-signed certificate needs its CA installed on the device.
- **Custom voice server address (#1261)**: An address without `/v1` or `/chat/completions` now shows an error. Before, the audio and your token went to OpenAI instead.
- **AI keys and password fields (#1261)**: Proofread, Translate and the custom AI keys do nothing in password fields, including visible ones.
- **Whisper model check (#1260)**: A voice model downloaded in the app is checked against its expected SHA-256. A damaged or replaced file is discarded and reported as "Download failed". Browser downloads, imported files and installed models are not checked.

### Fixed
- **Crash in the suggestion strip (#1265)**: With a text expander preview in the strip, a following word that did not fit could crash the keyboard at the next update. This also happens in 4.4.5.
- **Swiped word one step late (#1266)**: On slow phones a swiped word no longer arrives one decode late.
- **Select mode with the touchpad (#1263)**: Opening the touchpad no longer switches select mode off. It stays on until the touchpad is closed, and the toolbar key shows it.
- **Text lost after AI actions (#1261)**: Proofread, Translate and the AI keys now stop with "AI cancelled" when the whole field cannot be read (for example 60,000 or more characters on one side of the cursor), instead of replacing it with a part of the text.
- **AI replies and retries (#1261)**: An empty reply is no longer typed as the word "null", and retries with a token limit or a rejected setting now work as intended.
- **Typing and cursor (#1261)**: Typing over a selection or deleting with an unknown cursor position keeps the text right, the placeholder jump works with a selection, expanding an image ends the typed word, and Enter closes emoji search.
- **Dictionaries and suggestions (#1261, #1262)**: Blacklisted words survive a dictionary reset, rejecting a swiped word typed with a live text style unlearns it, next word suggestions keep their order, and dictionaries of removed languages are closed.
- **Clipboard (#1261)**: Deleting a screenshot entry no longer clears unrelated copied text, saved images are not removed when the clip list is unavailable, half written images are not reused, and a denied clipboard read no longer crashes.
- **Restore and imports (#1261)**: A failed restore keeps the clipboard. A failed swipe plugin update or language pack or model import keeps the old one, and a broken language pack no longer stops the keyboard from starting. A zipped handwriting model is recognised without its file name.
- **GIF and stickers (#1261)**: Clearing a GIF search no longer crashes, and only WebP files are sent as WebP stickers.
- **Voice typing (#1261)**: A retry after cancel no longer reaches the next dictation, stopping while connecting ends at once, and importing a model waits for a running dictation.
- **Smaller fixes (#1258, #1261)**: Long explanations in the currency and custom translation language dialogs are shown above the field instead of being cut off, and the emoji page indicator is corrected.

### Maintenance
- **Cleanup and tests (#1257, #1261, #1262)**: Removed the summary of the "Fade unavailable keys" switch and an unused import function, fixed leaks of files and listeners, and added plugin, dictionary, clipboard and voice tests to CI.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.6-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.6-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.6-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.6-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
