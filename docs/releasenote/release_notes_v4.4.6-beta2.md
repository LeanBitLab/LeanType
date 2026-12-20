### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.6

### Added
- **Fade unavailable keys switch (#1227)**: New switch in Settings → Toolbar → "Fade unavailable keys", on by default. When on, Cut fades without a selection and Paste fades without text on the clipboard. Turn it off to keep Cut and Paste looking active. The keys work either way.

### Changed
- **User-Agent with version and beta number (#1231)**: Every network request (updates, plugin and language downloads, dictation, AI and translation) now sends one User-Agent, `LeanType/<version>` plus `-betaN` on beta builds, so servers can tell a beta from the stable release. Before, five different hard-coded values were sent.

### Fixed
- **Toolbar scroll on open (#1238)**: The toolbar now starts at its first key each time the keyboard opens, unless "Remember toolbar state" is on.

### Maintenance
- **Translations (#1251)**: Removed the leftover color level translations in 36 languages whose base strings no longer exist, which had failed the release lint.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.6-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.6-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.6-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.6-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
