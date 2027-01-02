# LeanType

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/leantype_banner_dark.svg">
  <source media="(prefers-color-scheme: light)" srcset="docs/images/leantype_banner_light.svg">
  <img alt="LeanType Banner" src="docs/images/leantype_banner_light.svg">
</picture>

<div align="center">

[![Latest Release](https://img.shields.io/github/v/release/LeanBitLab/LeanType?style=flat-square&color=4f46e5&label=Release)](https://github.com/LeanBitLab/LeanType/releases/latest)
[![Downloads](docs/badges/downloads.svg)](https://github.com/LeanBitLab/LeanType/releases)
[![Stars](https://img.shields.io/github/stars/LeanBitLab/LeanType?style=flat-square&color=dc2626&label=Stars)](https://github.com/LeanBitLab/LeanType/stargazers)
[![License: GPL v3](https://img.shields.io/badge/License-GPL_v3-blue.svg?style=flat-square)](https://www.gnu.org/licenses/gpl-3.0)
[![Sponsor](https://img.shields.io/badge/Sponsor-LeanBitLab-db2777?style=flat-square&logo=githubsponsors&logoColor=white)](https://github.com/sponsors/LeanBitLab)
[![Donate on Open Collective](https://img.shields.io/badge/Donate-Open_Collective-1f6feb?style=flat-square&logo=opencollective&logoColor=white)](https://opencollective.com/leanbitlab-org)

**A private, smart and deeply customizable open-source Android keyboard.**<br>
Built on [HeliBoard](https://github.com/Helium314/HeliBoard). No tracking, and a flavor with no internet permission at all.

[Download](#download) • [Features](#features) • [Plugins](#plugins) • [Full feature guide](docs/FEATURES.md) • [More LeanBitLab apps](#more-leanbitlab-apps) • [Support](#support)

</div>

<p align="center">
  <img src="docs/images/1.png" width="15%" alt="Suggestions and split toolbar"/>
  <img src="docs/images/2.png" width="15%" alt="Toolbar"/>
  <img src="docs/images/3.png" width="15%" alt="Text editing"/>
  <img src="docs/images/4.png" width="15%" alt="AI integration and floating keyboard"/>
  <img src="docs/images/5.png" width="15%" alt="Plugins"/>
  <img src="docs/images/6.png" width="15%" alt="Settings"/>
</p>

## Why LeanType

- **Private by design**: no tracking. The Offline flavor has no internet permission, so the keyboard cannot connect to the network (separately installed plugin apps have their own permissions).
- **AI writing tools**: proofread, rewrite and translate with Gemini, Groq, OpenAI, your own server (Ollama, LM Studio), or a model running on your phone.
- **Voice, handwriting and camera text**: on-device Whisper voice typing, handwriting recognition and OCR from the camera or screenshots, all offline.
- **Fast typing**: gesture typing, clipboard history, a text expander, inline math (`25*4=`) and full physical keyboard support.
- **Make it yours**: themes, wallpaper blur, downloadable key sound packs, hexagonal layouts, a floating keyboard and per-app profiles.
- **Many languages**: LeanType dictionaries for 80 languages, 28 of them beta (autocorrect and next-word suggestions in one download) next to the HeliBoard ones, built-in Korean Hangul, and Chinese and Japanese input through the CJK plugin.

## Download

<table border="0">
  <tr>
    <td align="center"><a href="https://github.com/LeanBitLab/LeanType/releases/latest"><img alt="Get it on GitHub" src="docs/images/get-it-on-github.png" height="70"></a></td>
    <td align="center"><a href="https://f-droid.org/en/packages/com.leanbitlab.leantype/index.html"><img alt="Get it on F-Droid" src="docs/images/get-it-on-fdroid.png" height="70"></a></td>
    <td align="center"><a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/LeanBitLab/LeanType"><img alt="Get it on Obtainium" src="docs/images/get-it-on-obtainium.png" height="48"></a></td>
    <td align="center"><a href="https://github.com/LeanBitLab/LeanType/releases"><img alt="Get Pre-release" src="docs/badges/get-pre-release.svg" height="48"></a></td>
  </tr>
</table>

**Which APK?**

| APK | Pick it if you want | Internet |
| :--- | :--- | :--- |
| `standard-release` (recommended) | Cloud AI, in-app plugin downloads and update checks | Yes, can be turned off |
| `offline-release` | No network at all; on-device AI through the Offline AI plugin | None (no permission) |
| `standard-lite-release` / `offline-lite-release` | The same, about 4 MB smaller: English only, other app languages as [language packs](https://github.com/LeanBitLab/LeanType-Language-Packs) (packs need Android 11+) | Same as above |

All builds, Lite included, run on Android 6.0+.

## Features

| Area | Highlights |
| :--- | :--- |
| **AI** | Proofreading and rewriting with cloud, self-hosted or on-device GGUF models; 10 custom AI keys with your own prompts; models fetched from your provider |
| **Translation** | Translate in the keyboard with the Translation plugin (offline ML Kit) or your AI provider |
| **Voice & handwriting** | On-device Whisper voice typing with a live waveform; handwriting canvas with offline models |
| **Camera & screenshots** | Scan text with an in-keyboard camera; a pill offers 1-tap text from new screenshots, with cleanup options |
| **Typing** | Gesture typing (open-source Swipe plugin or the Google library, loaded separately; words from all active languages), full-keyboard and backspace swipe gestures, touchpad mode, text editing panel, inline math, smart learning with a learned words list; hold a physical key for its popup characters (opt-in) |
| **Clipboard & shortcuts** | Searchable clipboard history with pinning, OTP filtering and limits by time and number of clips; sortable text expander with `%date%`, `%clipboard%` and more; emoji search; GIF and sticker search (GIF plugin) |
| **Look & feel** | Color themes with previews, wallpaper blur, key shape and spacing controls, sound packs, hexagonal layouts, floating keyboard (automatic in landscape), split suggestions |
| **Languages** | Keyboard layouts for 90+ languages and app UI in 30+ languages, LeanType and HeliBoard dictionaries with a choice of main dictionary and language zip import, built-in Korean Hangul, Chinese Pinyin and Japanese input from romaji or a 12-key kana layout (CJK plugin; kanji from the 12-key layout needs v1.0.3+), optional language switch on space long press, Gboard dictionary import |
| **Control** | Each settings category on its own page, release builds load only official plugins, per-app profiles (**Settings → Advanced → App Profiles**), selective backup with optional (unencrypted) API key export, storage and cache cleanup, word blacklist with regex, settings search |

Every feature and setting is described in the [full feature guide](docs/FEATURES.md).

<details>
<summary><b>More features</b></summary>

- **Typing**: swapped-letter autocorrect (`teh` to `the`), Shift cycles the capitalization of the typed word, and an option keeps the typed word in the middle of the suggestion strip.
- **Layouts and symbols**: Tamil V4 layout, input subtypes for Irish, Bosnian, Norwegian Nynorsk, Cebuano, Malagasy, Sardinian and Toki Pona, emoticon categories and a Unicode symbol palette next to the emoji.
- **Physical keyboards**: choose a layout mapping (QWERTY, QWERTZ, AZERTY, Dvorak, Colemak, Workman) under **Settings → Advanced**.
- **Passwords and AI keys**: inline autofill chips show above password fields, and custom AI keys stay hidden until you set them up.
- **Updates**: the swipe plugin is listed in **Settings → Updates**.

</details>

## Plugins

Optional features come as separate plugins, so the keyboard stays small.

- **Translation, Handwriting, OCR, CJK**: open the plugin's screen under **Settings → Plugins**. Standard can download the plugin there; for Offline, download the APK from its releases page and load it on the same screen.
- **Voice and GIF**: these are separate apps. Download the APK from their releases page (the plugin screen links there) and install it.
- **Swipe**: open the gesture setting under **Settings → Gestures & swipes → Configuration** and load the plugin APK from its releases page.
- **Offline AI** (Offline flavor only): download the APK from its releases page and load it on its plugin screen.

| Plugin | Adds | Settings screen |
| :--- | :--- | :--- |
| [Voice](https://github.com/LeanBitLab/Leantype-Voice-Plugin) | On-device voice typing with TinyASR (70+ languages) or Whisper ([models](https://github.com/LeanBitLab/leantype-whisper-models)) | **Settings → Plugins → Voice Input** |
| [Translation](https://github.com/LeanBitLab/LeanType-Translation-Plugin) | Offline translation | **Settings → Plugins → Translation** |
| [Handwriting](https://github.com/LeanBitLab/Leantype-Handwriting-Plugin) | Handwriting recognition | **Settings → Plugins → Handwriting Input Plugin** |
| [OCR](https://github.com/LeanBitLab/LeanType-Ocr-Plugin) | Camera and screenshot text | **Settings → Plugins → Text Recognition (OCR)** |
| [Offline AI](https://github.com/LeanBitLab/LeanType-Offline-AI-Plugin) | On-device GGUF models (Offline flavor) | **Settings → Plugins → Offline AI Plugin** |
| [GIF](https://github.com/LeanBitLab/LeanType-Gif-Plugin) | GIF and sticker search (GIPHY, KLIPY) | **Settings → Plugins → GIF Search** |
| [CJK](https://github.com/LeanBitLab/LeanType-CJK-Plugin) | Chinese, Japanese and Korean input | **Settings → Plugins → CJK Input** |
| [Swipe](https://github.com/LeanBitLab/LeanType-Swipe-Plugin) | Open-source swipe typing (arm64), with a neural model for English, French, German and Spanish | **Settings → Gestures & swipes → Configuration** |

Downloadable content, not separate plugins:

| Download | Adds | Where to get it |
|---|---|---|
| [LeanType dictionaries](https://github.com/LeanBitLab/LeanType-Dictionaries) | Autocorrect and next-word suggestions for 80 languages | **Settings → Languages & Layouts → Dictionaries** |
| [Sound packs](https://github.com/LeanBitLab/LeanType-SoundPacks) | Key press sounds | **Settings → Preferences → Input, sound & vibration → Keypress Audio** |
| [Language packs](https://github.com/LeanBitLab/LeanType-Language-Packs) | App translations for the Lite builds (Android 11+) | **Settings → Languages & Layouts → App translation** |

[Community themes](https://github.com/topics/leantype-theme) are listed on GitHub (tag your theme repo `leantype-theme`).

<details>
<summary><b>Quick setup: AI, dictionaries, gesture typing</b></summary>

- **Cloud or self-hosted AI**: get a key from [Google AI Studio](https://aistudio.google.com/apikey) or [Groq](https://console.groq.com/keys), or run [Ollama](https://ollama.com/) / [LM Studio](https://lmstudio.ai/) on your network. Then open **Settings → AI Integration → AI Provider**, pick a provider (**HF/OpenAI-compatible** for your own server) and a model.
- **On-device AI** (Offline flavor): load the Offline AI plugin, then pick a GGUF model file (for example `Qwen2.5-0.5B-Instruct-Q4_K_M.gguf`) under **Settings → Plugins → Offline AI Plugin**, in **Offline Model**.
- **First run**: the setup wizard covers languages and their dictionaries, libraries, appearance, text correction and AI. Run it again from **Settings → About → Setup wizard**.
- **Dictionaries**: **Settings → Languages & Layouts → Dictionaries**, or tap the dictionary icon in the toolbar when one is missing.
- **Gesture typing**: Standard downloads the library in **Settings → Gestures & swipes → Configuration**. Offline: [download the library](https://github.com/erkserkserks/openboard/tree/46fdf2b550035ca69299ce312fa158e7ade36967/app/src/main/jniLibs) and load it on the same screen.

</details>

## More LeanBitLab apps

| App | What it is |
| :--- | :--- |
| [L2TvLauncher](https://github.com/LeanBitLab/L2TvLauncher) | Ultra-lightweight Android TV launcher, fully in Kotlin |
| [LeanFiles](https://github.com/LeanBitLab/LeanFiles) | Fast, ultra-lightweight offline file manager for Android |
| [LtvLauncher](https://github.com/leanbitlab-org/LtvLauncher) | Fast, private and ad-free launcher for Android TV |
| [Lwidget](https://github.com/LeanBitLab/Lwidget) | Material You information widget with no internet permission |
| [RdTube](https://github.com/LeanBitLab/RdTube) | Private, fast video client for Reddit |

See [all LeanBitLab projects](https://github.com/LeanBitLab#-android-apps).

## Community

[Issues](https://github.com/LeanBitLab/LeanType/issues) • [Discussions](https://github.com/LeanBitLab/LeanType/discussions)

<p align="center">
  <a href="https://discord.gg/StrXS7PZqm"><img src="https://raw.githubusercontent.com/LeanBitLab/LeanBitLab/main/badges/social-discord.svg" alt="Discord"></a>
  &nbsp;
  <a href="https://t.me/LeanBitLab"><img src="https://raw.githubusercontent.com/LeanBitLab/LeanBitLab/main/badges/social-telegram.svg" alt="Telegram"></a>
  &nbsp;
  <a href="https://www.youtube.com/@LeanBitLab"><img src="https://raw.githubusercontent.com/LeanBitLab/LeanBitLab/main/badges/social-youtube.svg" alt="YouTube"></a>
  &nbsp;
  <a href="https://www.reddit.com/r/LeanBitLab_/"><img src="https://raw.githubusercontent.com/LeanBitLab/LeanBitLab/main/badges/social-reddit.svg" alt="Reddit"></a>
  &nbsp;
  <a href="https://x.com/LeanBitLab"><picture><source media="(prefers-color-scheme: dark)" srcset="https://raw.githubusercontent.com/LeanBitLab/LeanBitLab/main/badges/social-x-dark.svg"><img src="https://raw.githubusercontent.com/LeanBitLab/LeanBitLab/main/badges/social-x-light.svg" alt="X (Twitter)"></picture></a>
</p>

## Support

LeanType is community-funded. If it saves you time every day, consider backing it on [GitHub Sponsors](https://github.com/sponsors/LeanBitLab) or [Open Collective](https://opencollective.com/leanbitlab-org), or share it with a friend.

## Credits and license

Built on [HeliBoard](https://github.com/Helium314/HeliBoard) by Helium314, [OpenBoard](https://github.com/openboard-team/openboard) and [AOSP LatinIME](https://android.googlesource.com/platform/packages/inputmethods/LatinIME/), with [llama.cpp](https://github.com/ggerganov/llama.cpp), [llamacpp-kotlin](https://github.com/ljcamargo/llamacpp-kotlin) and [whisper.cpp](https://github.com/ggerganov/whisper.cpp). Thanks to all [contributors](https://github.com/LeanBitLab/LeanType/graphs/contributors).

Licensed under [GPL-3.0](LICENSE).
