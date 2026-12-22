// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import com.leanbitlab.leantype.voice.VoiceConstants

data class VoiceModelItem(
    val id: String,
    val displayName: String,
    val engineType: String,
    val language: String,
    val languageCode: String = "",
    val sizeMb: String,
    val downloadUrl: String,
    val browserUrl: String,
    /** SHA-256 (hex) of the file, from catalog.json of leantype-whisper-models; the download is checked against it */
    val sha256: String,
    val description: String = ""
)

object VoiceModelRegistry {
    val whisperModels = listOf(
        VoiceModelItem(
            id = "whisper-tiny.en-q5_1",
            displayName = "Tiny (English)",
            engineType = VoiceConstants.ENGINE_WHISPER,
            language = "English",
            languageCode = "en",
            sizeMb = "31 MB",
            downloadUrl = "https://github.com/LeanBitLab/leantype-whisper-models/releases/download/v1.0.0/leantype-whisper-tiny.en-q5_1.bin",
            browserUrl = "https://github.com/LeanBitLab/leantype-whisper-models/releases/tag/v1.0.0",
            sha256 = "cc393fd5d2055d00bed6b3a67f1f3393c88e731ded80bdeea2912985179b1c9b",
            description = "Ultra-fast English voice dictation"
        ),
        VoiceModelItem(
            id = "whisper-tiny-q5_1",
            displayName = "Tiny (Multilingual)",
            engineType = VoiceConstants.ENGINE_WHISPER,
            language = "Multilingual (99 languages)",
            languageCode = "mul",
            sizeMb = "31 MB",
            downloadUrl = "https://github.com/LeanBitLab/leantype-whisper-models/releases/download/v1.0.0/leantype-whisper-tiny-q5_1.bin",
            browserUrl = "https://github.com/LeanBitLab/leantype-whisper-models/releases/tag/v1.0.0",
            sha256 = "2fc2aa8e079b64dcab60dfd0d7bea8b9e18235ebc5137cb5ba0280adf6473b06",
            description = "Fast multilingual speech recognition for 99 languages"
        ),
        VoiceModelItem(
            id = "whisper-base.en-q5_1",
            displayName = "Base (English)",
            engineType = VoiceConstants.ENGINE_WHISPER,
            language = "English",
            languageCode = "en",
            sizeMb = "57 MB",
            downloadUrl = "https://github.com/LeanBitLab/leantype-whisper-models/releases/download/v1.0.0/leantype-whisper-base.en-q5_1.bin",
            browserUrl = "https://github.com/LeanBitLab/leantype-whisper-models/releases/tag/v1.0.0",
            sha256 = "121e76ad8f95c9b7dcfe0295527423d2523beee7b50d9679782fc907a7f0b3de",
            description = "High-accuracy English dictation"
        ),
        VoiceModelItem(
            id = "whisper-base-q5_1",
            displayName = "Base (Multilingual)",
            engineType = VoiceConstants.ENGINE_WHISPER,
            language = "Multilingual (99 languages)",
            languageCode = "mul",
            sizeMb = "57 MB",
            downloadUrl = "https://github.com/LeanBitLab/leantype-whisper-models/releases/download/v1.0.0/leantype-whisper-base-q5_1.bin",
            browserUrl = "https://github.com/LeanBitLab/leantype-whisper-models/releases/tag/v1.0.0",
            sha256 = "36a6bf6281261fec331fcc65235e0f466d855ea4dae1bbbfb28ed4c0cf72d8c0",
            description = "Balanced multilingual accuracy and performance"
        ),
        VoiceModelItem(
            id = "whisper-small.en-q5_1",
            displayName = "Small (English)",
            engineType = VoiceConstants.ENGINE_WHISPER,
            language = "English",
            languageCode = "en",
            sizeMb = "182 MB",
            downloadUrl = "https://github.com/LeanBitLab/leantype-whisper-models/releases/download/v1.0.0/leantype-whisper-small.en-q5_1.bin",
            browserUrl = "https://github.com/LeanBitLab/leantype-whisper-models/releases/tag/v1.0.0",
            sha256 = "29800b2e0d75721e8a0dd04f9dc5a7054661cf866e8578e0d980128f62de3ebd",
            description = "Maximum accuracy English recognition for complex terminology"
        ),
        VoiceModelItem(
            id = "whisper-small-q5_1",
            displayName = "Small (Multilingual)",
            engineType = VoiceConstants.ENGINE_WHISPER,
            language = "Multilingual (99 languages)",
            languageCode = "mul",
            sizeMb = "182 MB",
            downloadUrl = "https://github.com/LeanBitLab/leantype-whisper-models/releases/download/v1.0.0/leantype-whisper-small-q5_1.bin",
            browserUrl = "https://github.com/LeanBitLab/leantype-whisper-models/releases/tag/v1.0.0",
            sha256 = "a91fdf80f97a66b22dabe567d2be9f195285ea6de2e9b2e73f80eb5a6aa627d0",
            description = "Superior multilingual accuracy across 99 languages"
        )
    )

    fun findById(id: String): VoiceModelItem? {
        return whisperModels.firstOrNull { it.id == id }
    }
}
