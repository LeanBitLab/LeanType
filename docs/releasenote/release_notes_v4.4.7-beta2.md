### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.7

### Fixed
- **Crash in the keyboard switch setting (LeanType-Voice-Plugin#17, #1342)**: Opening "Direct Switch Target IME" could close the settings when the same language was enabled twice, for example because two phone languages use the same keyboard. Duplicates are now dropped, so switching languages also no longer lands on the same one twice.
- **Crash while typing (LeanType-Voice-Plugin#17, #1342)**: When getting suggestions failed, the error message itself could close the keyboard on Android 13 and newer. The message is now shown safely, and the most likely reason for that failure, text changing while suggestions were being read, is fixed too.
- **GIF search messages (#1336)**: Switching from local GIFs to a provider that failed drew the message over the old GIFs. The old ones are now cleared first.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.7-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.7-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.7-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.7-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.7-standard-flick-release.apk`** | **Flick** (experimental, no gesture typing) | Cloud AI | Standard, without Swipe | Optional (AI/plugins) | View Release | - |
