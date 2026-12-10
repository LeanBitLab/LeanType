### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.3

### Added
- **Swipe typing in all active languages**: With multilingual typing and the open-source swipe engine plugin, a swipe can now produce words from every active language of the layout, not only the main one.
- **LeanType dictionaries**: The language's dictionary dialog (Settings → Languages & Layouts → Dictionaries) now lists a LeanType dictionary for 37 languages above the HeliBoard downloads, with autocorrect words and next-word suggestions in one download. Pick Lite or Full (Full has more next-word suggestions). The standard flavor downloads it in the app, checks the file's checksum and shows Upgrade when a newer version is published. The offline flavor opens the releases page so you can import the zip. Five languages are marked beta.
- **Choose the main dictionary**: A language can now hold the HeliBoard, LeanType and an imported main dictionary side by side, and a radio button picks the one in use. Next-word data belongs to the LeanType dictionary: it is used only while that one is selected and is deleted with it. A next-word dictionary that closes the keyboard while loading is removed on the next load instead of causing a crash loop.
- **Language zip import**: The dictionary import now also accepts a language zip holding a main dictionary and next-word data, and installs both as the LeanType dictionary. A zip that is damaged or incomplete is rejected.

### Changed
- **Dictionary backups**: Backups now include the next-word dictionary files.
- **Dictionary dialog**: The "Installed on device" subtitle under installed dictionaries is gone.
- **Only official plugins**: Release builds load only the official LeanType plugins and show a message when one is rejected. A rejected translation or handwriting import keeps the plugin that was already installed.
- **Swipe word lists saved ahead (#1128)**: The word lists of your enabled languages are saved when the dictionaries load, so the open-source swipe engine does not have to read them on the first swipe after you switch language.

### Fixed
- **Swipe plugin refused on Android 6 to 10**: Release builds rejected the correctly signed open-source swipe typing plugin on these Android versions. It now loads.
- **Plugins built for another processor (#1105)**: Importing a plugin made for a different CPU type succeeded and then crashed the keyboard on first use. Such a file is now rejected, and plugin downloads pick the file that matches your device.
- **Hidden keyboard window (#1006)**: The keyboard no longer makes its window visible while it is hidden when it refreshes the screen insets, which could leave an unseen full screen window behind.
- **Crash on configuration change (#1127)**: The keyboard now skips window changes on a configuration change while its window is not added, which could throw an error.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.3-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.3-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.3-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.3-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |

A note: funding is running low while the work keeps growing. If LeanType is useful to you, please consider supporting its development. It stays free either way.
