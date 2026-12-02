### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.1

### Added
- **Social links in About**: `Settings → About` now has the Community & Socials row with links to the website, Telegram, Discord, Reddit, X and YouTube. Discord is new, and also appears in the same row on the updates screen.

### Changed
- **Digit slips in three letter words (#1005)**: With "Auto-correction: Numbers" on in `Settings → Text correction`, a three letter word where a number row key was hit by mistake can now be corrected, for example "th3" to "the". It only applies when the tap was low on the number key, towards the letter below it. A number tapped in the middle of its key is kept, as in "2nd" or "co2".

### Fixed
- **Space swipe in terminals (#1038)**: Swiping on the space bar to move the cursor did nothing in terminal apps such as Termux. Horizontal and vertical cursor swipes work there again. In normal text fields the cursor still stops at the start and end of the text.
- **Suggestions over a background image (#1039)**: Suggestion words could be hard to read when a background image was set. They now have a light or dark halo that contrasts with the text colour.
- **Learned words not updating (#1042)**: The Learned words screen kept showing the old list when you came back to it after typing in another app. It now reloads each time you return.
- **Learning with suggestions hidden (#1042)**: With suggestions turned off and auto-correction on, typed words were not learned. They are now.
- **Gesture typing library removed after a restore (#1027)**: Restoring a backup could remove or replace the checksum of an installed gesture typing library, and the keyboard then deleted the library on its next start. The checksum is now neither written to backups nor changed by a restore.

### Maintenance
- **Screenshots and README**: New device mockup screenshots for the store listing and the README, shown in a single row.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.1-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.1-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.1-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.1-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
