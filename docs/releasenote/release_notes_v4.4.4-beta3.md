### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.4

### Added
- **Fixed corrections for 36 languages (#1195, #1196, #1198)**: Auto-correction now has a list of common slips for each language, mostly missing apostrophes and accents, such as `dont` to `don't`, `daccord` to `d'accord` or `nao` to `não`, and the lowercase English `i`. The languages are Afrikaans, Arabic, Basque, Belarusian, Bosnian, Bulgarian, Catalan, Croatian, Czech, Danish, Dutch, English, Esperanto, Estonian, French, Galician, German, Greek, Hungarian, Icelandic, Irish, Italian, Latvian, Lithuanian, Luxembourgish, Polish, Portuguese, Romanian, Russian, Serbian, Slovak, Slovenian, Spanish, Swedish, Turkish and Ukrainian. Words you added yourself, app names and corrections you recently reverted are left alone.
- **Select text with the space bar (#1194)**: Swipe up on the space bar and then sideways to extend the selection, for as long as your finger stays down. Turn it on in `Settings → Gestures & swipes → Vertical up spacebar swipe gesture → Select mode`.
- **Beta number in About (#1193)**: Beta builds now show their beta number next to the version on the About screen.

### Changed
- **Holding delete removes whole words (#1193)**: With this option on, word deletion now starts only after your `Key long press delay`, so a short hold no longer removes whole words by accident. The option has moved from `Settings → Text correction` to `Settings → Preferences`.
- **Layout and color pickers (#1200)**: Text fields now have rounded corners, and the plus icon for a new layout or color theme is now an `Add` button.

### Fixed
- **Stray capitals (#1195)**: Auto-correction now fixes unknown words with a capital hit by accident, such as `THe` or `chanGs`, and keeps the first capital you typed.
- **Number row slips (#1195)**: With the number row shown, a word of four or more letters with one digit typed instead of the letter below it, such as `w0rld`, is corrected when only one word fits.
- **Amharic and Tigrinya key width (#1201)**: The keys of these layouts now fill the width of the keyboard instead of leaving gaps at both sides.
- **Handwriting bottom row names (#1197, #1199)**: The two handwriting bottom row layouts now have proper names in the layout settings instead of names with underscores.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.4-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.4-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.4-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.4-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
