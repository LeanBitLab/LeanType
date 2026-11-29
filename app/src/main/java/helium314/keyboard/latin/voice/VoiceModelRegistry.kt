// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.content.SharedPreferences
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
    val description: String = ""
)

object VoiceModelRegistry {
    /** file name of an imported Whisper model (the plugin stores every model under the same name) */
    const val PREF_IMPORTED_WHISPER_FILE = "installed_model_file_${VoiceConstants.ENGINE_WHISPER}"

    /** Name of the Whisper model in use: the listed model, or the file name of an imported one; null if unknown */
    fun installedWhisperName(prefs: SharedPreferences): String? {
        val id = prefs.getString("installed_model_${VoiceConstants.ENGINE_WHISPER}", null) ?: return null
        whisperModels.firstOrNull { it.id == id }?.let { return it.displayName }
        return prefs.getString(PREF_IMPORTED_WHISPER_FILE, null)?.let { cleanFileName(it) }
    }

    /**
     * A file name from the document picker as safe display text: it comes from whatever app provides the
     * file, so no control characters, line breaks or direction overrides (they could reorder what is shown),
     * and at most 80 characters, cut between whole characters.
     */
    fun cleanFileName(name: String): String? {
        val sb = StringBuilder()
        var i = 0
        while (i < name.length && sb.codePointCount(0, sb.length) < 80) {
            val cp = name.codePointAt(i)
            val type = Character.getType(cp)
            val bidiControl = cp == 0x061C || cp == 0x200E || cp == 0x200F || cp in 0x202A..0x202E || cp in 0x2066..0x2069
            if (type != Character.CONTROL.toInt() && type != Character.LINE_SEPARATOR.toInt() &&
                type != Character.PARAGRAPH_SEPARATOR.toInt() && !bidiControl) sb.appendCodePoint(cp)
            i += Character.charCount(cp)
        }
        return sb.toString().trim().ifEmpty { null }
    }

    /** like [installedWhisperName], but a model imported before the name was stored gets a hint instead of nothing */
    fun installedWhisperLabel(context: android.content.Context, prefs: SharedPreferences): String? =
        installedWhisperName(prefs)
            ?: if (prefs.getString("installed_model_${VoiceConstants.ENGINE_WHISPER}", null) == "custom")
                context.getString(helium314.keyboard.latin.R.string.voice_model_imported_unnamed) else null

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
            description = "Superior multilingual accuracy across 99 languages"
        )
    )

    fun findById(id: String): VoiceModelItem? {
        return whisperModels.firstOrNull { it.id == id }
    }
}
