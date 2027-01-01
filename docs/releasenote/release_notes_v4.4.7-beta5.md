### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.7

### Added
- **Text while you speak (LeanType-Voice-Plugin#15)**: With "Transcribe while speaking" on and a TinyASR model for the language, the text now shows up as you speak instead of after each pause, and is corrected as the sentence goes on. Needs Voice plugin 1.1.1 or newer. Reported by @RayBB.
- **Several TinyASR models at once (#1376)**: You can now keep several TinyASR models installed, one per language. Needs Voice plugin 1.1.1 or newer, older versions keep one model. Requested by @hountedmemory-spec.

### Changed
- **Cancel during voice input**: The cancel button now also removes the text of that dictation. Closing the keyboard or an error keeps it.

### Fixed
- **Capitals in web fields (#1375)**: Multi-line web fields that ask for no capitals, such as Google's search box, no longer get a forced capital. Fields that ask for capitals, such as Bing's, still do.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.7-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.7-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.7-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.7-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
