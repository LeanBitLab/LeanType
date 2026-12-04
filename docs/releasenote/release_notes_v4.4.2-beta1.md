### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.2

### Added
- **Long texts with offline AI**: In the offline build, proofreading now works through a long text line by line, splitting long lines after sentences, and shows how far it is. List markers, blank lines and indentation stay as they are, and a line the model cannot correct keeps its original text. Translation runs in larger parts and only replaces the text if all of them succeed. The limit for these two is raised from 12,000 to 30,000 characters, with bigger parts on phones with more than 7 GB of memory. Custom key prompts still send the whole text and keep the 12,000 limit.

### Changed
- **Chat format for offline models**: The offline build now sends the instruction and your text as chat messages, so the plugin can use the format stored in the model. This needs Offline AI Plugin v1.0.2. Older plugins keep using the plain prompt.
- **Toolbar toggle keys**: Toggle keys that are off, such as incognito or selection mode, now have the same icon color as the other keys. The highlighted background still shows when one is on.
- **Toolbar icons (#1080)**: Several toolbar icons are evened out in size, including autocorrect, proofread, translate, numpad, settings and one-handed mode. The GIF and Font style icons are redrawn.
- **Selected font style**: The selected font style no longer shows a tick.

### Fixed
- **Backup restore**: Restoring a wrong or damaged file deleted the selected data before anything was read. The file is now read completely first, and only the kinds of data it contains are replaced.
- **AI actions keep your text**: Proofreading and translation of the whole text no longer select it while the AI works. The result is dropped if the text changed in the meantime. A proofread result shorter than 70% of the input is rejected, and translation introductions are only removed at the start of the answer when they end with a colon.
- **Failed plugin imports**: When a new offline AI, text recognition or Japanese input plugin file fails to load, the previous one is kept.
- **Offline model loading and cancelling**: A model whose last load never finished is no longer loaded again in advance, and it is not unloaded while a request is using it. Cancelling a request now also stops the model with Offline AI Plugin v1.0.2, so the next request does not wait for it.
- **Extra space below the keys in landscape (#1029)**: With 3 button navigation and the navigation bar at a side, the keyboard no longer adds bottom padding.
- **Reverted accent changes (#1074)**: When you revert an autocorrection that only changed the accent of a one or two letter word, such as "e" to "è", it is now remembered until the learned words are cleared. Nothing is stored in incognito mode.
- **Voice dictation (#1078)**: Dictated text is no longer written into another field or a password field after the input restarts. Recording stops at once when the plugin cannot start a session, and a pending silence timeout no longer cancels a later or finishing dictation.
- **Voice input app language (#1078)**: Switching to a voice input app now picks its entry for the keyboard language, if it has one.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.2-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.2-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.2-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.2-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |

A note: funding is running low while the work keeps growing. If LeanType is useful to you, please consider supporting its development. It stays free either way.
