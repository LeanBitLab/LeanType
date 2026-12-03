### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.1

### Added
- **Auto-correct words with numbers (#1005)**: A new option lets auto-correction apply to typed words that contain numbers, for example when a number row key was hit by accident. Two and three letter words containing a digit are corrected too, such as "th3" to "the", and a single digit followed by a letter becomes part of the word. Ordinals and plain numbers are never corrected. It is off by default because it can also change codes and usernames, and it covers typed words only, not gesture typing. Turn it on in `Settings → Text correction` with "Auto-correction: Numbers", shown while auto-correction is on.
- **Longer voice recordings**: `Settings → Plugins → Voice Input` now offers 12 and 30 minutes under "Max Recording Duration". These two options need Voice Plugin v1.0.6.
- **Social links in About**: `Settings → About` now has the Community & Socials row with links to the website, Telegram, Discord, Reddit, X and YouTube. Discord is new, and also appears in the same row on the updates screen.

### Changed
#### Setup and settings
- **Redesigned setup wizard**: The heading and the buttons stay in place while a page scrolls. Main dictionaries can be downloaded while choosing languages, and offline builds can also import the files there. Appearance and text correction settings have their own new pages.
- **Learned words are kept**: Turning off `Settings → Suggestions → Personalized suggestions` used to delete the learned data. The words are now kept. The dialog shown when turning it off points to the Learned words screen, and confirming opens that screen, where they can be viewed and deleted.
- **Learned words menu and sorting**: The Learned words screen now has a menu with Clear All and with sorting alphabetically or by last added. Most used first stays the default and returns the next time you open the screen.
- **New version first**: When an update is available, its card on the updates screen now appears above the support card (standard version).
- **Dictionary order**: The dictionaries of a language are now listed with the main dictionary first, then emoji, then the others by name.
- **Rounded menus**: Dropdown menus in settings are rounded like the cards.

#### Keyboard
- **Unlimited voice recording**: Unlimited now stops after 30 minutes, because the whole recording is held in memory. It stays unlimited when "Transcribe while speaking" is on.
- **Proofreading punctuation**: Semicolons and long dashes that AI proofreading adds are turned into commas. Ones already in your text are kept, and custom prompts are not changed.
- **Handwriting enter key row**: The handwriting panel now shows the row with the enter key by default. Its layout setting is titled "Handwriting" instead of a second "Emoji bottom row".
- **Image suggestion chips**: Images in the suggestion strip are now sized from the strip height with an even margin, also on the floating keyboard, and their corners follow the keyboard's corner setting. The thumbnail on the screenshot chip with the text extraction button is centred.
- **Clipboard images**: Image previews in the clipboard history are sharper and evenly spaced, no longer show their file name, and have the same corners as the other entries.
- **Floating keyboard resize handle**: The touch area of the resize handle is larger, so it is easier to hit.
- **Rounded backspace icon**: The rounded style backspace icon is moved left and has a smaller X.

### Fixed
#### Typing and keyboard
- **Auto-correction after deleting a number (#1005)**: After deleting a number with Backspace, the word was still treated as containing one and was not auto-corrected. It can now be auto-corrected again. Deleted capital letters also no longer count when the keyboard checks whether a word is in all caps or mostly caps.
- **Delete swipe on slow web pages (#1062)**: In some slow web editors, a delete swipe could leave the following text selected. The swiped text is now deleted in order, so the cursor stays in place.
- **Space swipe in terminals (#1038)**: Swiping on the space bar to move the cursor did nothing in terminal apps such as Termux. Horizontal and vertical cursor swipes work there again. In normal text fields the cursor still stops at the start and end of the text.
- **Handwriting panel closing**: Pressing space or enter no longer closes the writing pad.
- **Suggestions over a background image (#1039)**: Suggestion words could be hard to read when a background image was set. The words and the more suggestions hint now have a solid outline that contrasts with the text colour.
- **Learning with suggestions hidden (#1042)**: With suggestions turned off and auto-correction on, typed words were not learned. They are now.
- **Pasting images**: An image that has to be converted for the target app is now converted in the background, so typing no longer freezes. It is not inserted if you have moved to another field in the meantime.

#### Rotation and layout
- **Landscape layout staying in portrait**: After a video app forced landscape, the keyboard could stay split and small in portrait until it was opened again. The keyboard now loads the settings that match the current orientation.
- **Empty strip below the keys in landscape (#1029)**: This is a possible fix. With 3-button navigation, the keyboard could keep an empty strip below the keys after rotating to landscape, where the navigation bar moves to the side. The problem was reproduced and the fix checked on another phone, not on the reporter's Galaxy A36.
- **Rotation and hardware keyboards**: Orientation changes and connecting or disconnecting a hardware keyboard could go unnoticed by the keyboard, because it compared against the already reloaded settings. It now compares against the previous ones.

#### Setup, plugins and settings
- **Popups over first-time setup**: The support and What's New dialogs could cover the setup wizard. They now wait until it is closed.
- **Plugin and library loading**: Plugin and library download buttons could stay stuck after rotating the screen, and the gesture library status could be out of date after importing or deleting it. A gesture library file that cannot be read now shows an error.
- **Offline AI plugin during setup**: Loading the Offline AI plugin in the setup wizard restarted the app and left the wizard. The restart now waits until you finish.
- **Emoji dictionary in offline builds**: Downloading the emoji dictionary from the library loader now opens the browser, and the file can then be imported with "Load from file".
- **Gesture library on x86 devices**: The expected checksums of the x86 and x86_64 gesture typing libraries were swapped, so the correct file did not match on these devices.
- **Gesture typing library removed after a restore (#1027)**: Restoring a backup could remove or replace the checksum of an installed gesture typing library, and the keyboard then deleted the library on its next start. The checksum is now neither written to backups nor changed by a restore.
- **Learned words not updating (#1042)**: The Learned words screen kept showing the old list when you came back to it after typing in another app. It now reloads each time you return.
- **Settings switches**: A switch whose change was first refused and later applied from a dialog could act on an outdated value at the next tap. It now uses the stored value.
- **Backup restore**: A failed restore no longer leaves settings changes unnoticed by the keyboard, and files are only deleted after their path has been checked.

#### Downloads, AI and stability
- **Downloads**: Plugin downloads refuse redirects to unencrypted addresses and handle relative redirects, and libraries unpacked from a plugin stay in the plugin's folder. A failed emoji dictionary download or import no longer leaves a partial file, and a cancelled voice model download no longer keeps the download buttons disabled.
- **AI connections**: Certificates of OpenAI, Groq and Gemini are always checked, even with insecure connections allowed. An empty reply is no longer shown as the text "null", and a mistyped endpoint gives an error message.
- **Stability**: Fixed possible crashes when switching languages before any text field was used, when the clipboard database was closed during a read or write, and when reading a damaged language pack.

### Maintenance
- **Documentation and screenshots**: New device mockup screenshots for the store listing and the README, and the README and feature guide are updated for this release.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.1-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.1-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.1-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.1-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |

A note: funding is running low while the work keeps growing. If LeanType is useful to you, please consider supporting its development. It stays free either way.
