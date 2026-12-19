### 💖 Support Our Work

Keep LeanType fast and independent. As a community-funded, open-source project, we rely on users like you to stay alive. If LeanType saves you time every day, consider backing us on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org) or simply share it with a friend!

## LeanType 4.4.6
## LeanType 4.4.6

### Changed
- **Color editor in sections (#1247)**: The Main, More and All tabs are gone. Every color is listed in one view with a card per section: Keyboard, Functional keys, Suggestions, Toolbar, Text editing, Clipboard, Emoji and Gesture typing. The main colors keep their auto switch. Saved themes keep working, and old overrides left over from switching back to Main are dropped. A theme with main and other colors exports both.
- **Emoji group tabs (#1249)**: The emoticon and unicode symbol group tabs show a symbol each instead of English names, and the 15 emoticon group names are removed from the translations.

### Fixed
- **Online dictation pieces (#1231)**: Whisper-style models started every piece of an online dictation as a new sentence with a capital letter. The last 200 characters of the dictation are now sent as context: as the prompt for Groq and OpenAI-style endpoints (after your vocabulary hints) and as a continuation line for Gemini. Servers that ignore the prompt are not changed.
- **Capital letter in a continued sentence (#1231)**: Servers such as Parakeet ignore the prompt and start every piece with a capital letter. When the piece before did not end a sentence, the first word now loses its capital if its lowercase form is a main dictionary word. Names, acronyms, mixed case words and I keep it.

### Choose Your Flavor

| Flavor | Primary Focus | AI Engine | Plugins Setup | Internet | Release Updater | Size |
|:---|:---|:---|:---|:---|:---|:---:|
| **`1-LeanType_4.4.6-standard-release.apk`** | **Recommended** | Cloud AI | In-app download or file import | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.6-offline-release.apk`** | **Offline** | Local LLM plugin | Browser download + file import | Zero Internet (no permission) | None | - |
| **`1-LeanType_4.4.6-standard-lite-release.apk`** | **Lite** (English-only) | Cloud AI | Standard + app language import (Android 11+) | Optional (AI/plugins) | View Release | - |
| **`2-LeanType_4.4.6-offline-lite-release.apk`** | **Offline Lite** (English-only) | Local LLM plugin | Offline + app language import (Android 11+) | Zero Internet (no permission) | None | - |
