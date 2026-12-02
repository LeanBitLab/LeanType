### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.1

### Changed
- **Learned words are kept**: Turning off `Settings → Suggestions → Personalized suggestions` used to delete the learned data. The words are now kept. The dialog shown when turning it off points to the Learned words screen, and confirming opens that screen, where they can be viewed and deleted.
- **Learned words menu and sorting**: The Learned words screen now has a menu with Clear All and with sorting alphabetically or by last added. Most used first stays the default and returns the next time you open the screen.
- **New version first**: When an update is available, its card on the updates screen now appears above the support card (standard version).
- **Image suggestion chips**: Images in the suggestion strip are now sized from the strip height with an even margin, also on the floating keyboard, and their corners follow the keyboard's corner setting. The thumbnail on the screenshot chip with the text extraction button is centred.
- **Clipboard images**: Images in the clipboard history no longer show their file name, and their corners match the other entries.
- **Dictionary order**: The dictionaries of a language are now listed with the main dictionary first, then emoji, then the others by name.
- **Rounded menus**: Dropdown menus in settings are rounded like the cards.

### Fixed
- **Rotation and hardware keyboards**: Orientation changes and connecting or disconnecting a hardware keyboard could go unnoticed by the keyboard, because it compared against the already reloaded settings. It now compares against the previous ones.
- **Pasting images**: An image that has to be converted for the target app is now converted in the background, so typing no longer freezes. It is not inserted if you have moved to another field in the meantime.
- **Settings switches**: A switch whose change was first refused and later applied from a dialog could act on an outdated value at the next tap. It now uses the stored value.
- **Backup restore**: A failed restore no longer leaves settings changes unnoticed by the keyboard, and files are only deleted after their path has been checked.
- **Downloads**: Plugin downloads refuse redirects to unencrypted addresses and handle relative redirects, and libraries unpacked from a plugin stay in the plugin's folder. A failed emoji dictionary download or import no longer leaves a partial file, and a cancelled voice model download no longer keeps the download buttons disabled.
- **AI connections**: Certificates of OpenAI, Groq and Gemini are always checked, even with insecure connections allowed. An empty reply is no longer shown as the text "null", and a mistyped endpoint gives an error message.
- **Stability**: Fixed possible crashes when switching languages before any text field was used, when the clipboard database was closed during a read or write, and when reading a damaged language pack.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.1-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.1-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.1-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.1-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
