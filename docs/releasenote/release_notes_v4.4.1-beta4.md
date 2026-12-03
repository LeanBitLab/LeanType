### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.1

### Added
- **Longer voice recordings**: `Settings → Plugins → Voice Input` now offers 12 and 30 minutes under "Max Recording Duration". These two options need Voice Plugin v1.0.6.

### Changed
- **Unlimited voice recording**: Unlimited now stops after 30 minutes, because the whole recording is held in memory. It stays unlimited when "Transcribe while speaking" is on.
- **Proofreading punctuation**: Semicolons and long dashes that AI proofreading adds are turned into commas. Ones already in your text are kept, and custom prompts are not changed.
- **Handwriting enter key row**: The handwriting panel now shows the row with the enter key by default. Its layout setting is titled "Handwriting" instead of a second "Emoji bottom row".
- **Clipboard image previews**: Image previews in the clipboard history are sharper and evenly spaced.
- **Floating keyboard resize handle**: The touch area of the resize handle is larger, so it is easier to hit.
- **Rounded backspace icon**: The rounded style backspace icon is moved left and has a smaller X.

### Fixed
- **Short words with numbers (#1005)**: With "Auto-correction: Numbers" on, two and three letter words containing a digit are now corrected wherever the digit key was tapped, and a single digit followed by a letter becomes part of the word. Ordinals and plain numbers are never corrected.
- **Delete swipe on slow web pages (#1062)**: In some slow web editors, a delete swipe could leave the following text selected. The swiped text is now deleted in order, so the cursor stays in place.
- **Handwriting panel closing**: Pressing space or enter no longer closes the writing pad.
- **Suggestions over a background image (#1039)**: Suggested words and the more suggestions hint now have a solid outline, so they stay readable on busy images.
- **Reddit icon**: The broken Reddit icon is replaced.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.1-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.1-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.1-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.1-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
