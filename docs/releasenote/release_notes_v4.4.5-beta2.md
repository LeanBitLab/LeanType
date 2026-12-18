### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.5

### Changed
- **Transcribe while speaking for online voice (#1231)**: The `Transcribe while speaking` voice setting now also works with the online providers (Groq, OpenAI, Gemini), not only offline. Your dictation is sent in pieces while you talk, pieces that wait in the queue are merged into one request, and a piece that fails is retried once. Audio that could not be sent is kept for the retry action. The setting is shown when online or offline voice is on. It is not a live connection: the OpenAI realtime connection is not used.

### Fixed
- **Autospace after text expansion (#1225)**: Picking a text expansion chip now adds the space the same way picking a normal suggestion does, following the existing `Autospace after picking a suggestion` setting. No new setting.
- **Password manager suggestions (#1126)**: Autofill suggestions from a password manager no longer show a second pill behind the chips.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.5-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.5-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.5-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.5-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
