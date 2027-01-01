// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.content.SharedPreferences
import com.leanbitlab.leantype.voice.VoiceConstants
import java.util.Locale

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
    private const val TINYASR_ID_PREFIX = "tinyasr-"
    // the version that the voice plugin contains
    private const val TINYASR_COMMIT = "c2e03f26442ab2e4b9e14c3919a85eede2f86d84"

    private val whisperModels = listOf(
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

    /**
     * TinyASR models, named after the languages they contain; none is good at a language outside its name.
     * Same engine type as Whisper: the plugin sees from the file which engine it is for.
     * Older plugins refuse the file, the import then fails with the hint to update the plugin.
     */
    val tinyAsrModels = listOf(
        tinyAsr("en-es-it-pt", 31, "7f2dcfcf16abd076769291aff538afa48ae08697c1ec69b90c7b9896f28b2e20"),
        tinyAsr("fr-de", 31, "bad824503ae2250abab9004e36e863746e540209e01200a2294314e185a6b226"),
        tinyAsr("am", 35, "51a75b6df8bdc1b1d220015c5a9849499dfe63b8e1c59b7e9d4fa5777f6bb827"),
        tinyAsr("ar", 30, "5fe1ead077de58c3ad899b9ca8f25bf64797872ca8f8a380d41a8ed927e8cbb4"),
        tinyAsr("be", 35, "550c75a2e67f7d9a8f9a294a30d174ea3d4e6823035ce7905581f034c406f744"),
        tinyAsr("bg-sr-hr-bs-sl-mk", 35, "633afa5ce0d5f8395bf340c40d74135e8c688e9039d7a29b2f3793ceb1fe55a9"),
        tinyAsr("bn", 34, "acf676cdf33b97072f83224a5af7af105f1a4d86d7e448b6a4afc5d387cba791"),
        tinyAsr("el", 34, "d3f8672c1908d2bcc34c92ee33b32ea89deea0c0e94559b923d5b4a7f3cc2361"),
        tinyAsr("fa", 34, "aaec798b1752cac92070a21f76ade1eb5773d118990345006f92891978a81514"),
        tinyAsr("gu-bn-pa-si-or-as", 37, "5199fb8981ed019731d7baa1b078043607814b9c10ee76f0ef741a4583d9c83d"),
        tinyAsr("he", 36, "dcda824d137c690816796803af6dfccaab82beb3a1d9387e446803b12aa2d365"),
        tinyAsr("hi-mr-ur", 30, "5f537351717b1770462a9d5b5c073e02a8f861b7610afcf517f7b7127cff3840"),
        tinyAsr("hu-fi-et", 36, "1a9748a89206e1dd0d34111d36e9c26e6ce81118da9258287601adcaaebca353"),
        tinyAsr("id-ms", 30, "6182c427226c7ac59e92690fb86cde8414eba8ecb41af1d048bfb19d0e552756"),
        tinyAsr("ja", 37, "a45ae9ceefd835f445129186d305162ee40a2c7603b2c8bd762e4a51cbb303d7"),
        tinyAsr("ka-hy", 35, "28977ea8f4dae34968e1bc8f717dc8c34773fdbad97e5991c4fa369e22e5d73b"),
        tinyAsr("kk-ky", 36, "8cebf29c2f128fbbeed46a93681f47303dc80d0418a723671ba56fe2c2da1f06"),
        tinyAsr("ko", 36, "90628502ceb88b0d06f7d47a0d01f2a2c5be7ff5df940050c8a58837396a24f0"),
        tinyAsr("ku", 35, "9036cad19914bbdef6e57e75632c397bfea8a38fa2c247ac07098deb73e4b04a"),
        tinyAsr("lt-lv", 35, "908d833e27a77289c20ff114b9567e45836d33eb7b79af037df649906b7d6991"),
        tinyAsr("mn", 35, "4ad0c074a4996f2e7de27a96504b5967fb53dc218b1c701c7c7b34d87f50f295"),
        tinyAsr("my", 34, "d0deec7b8c745e5f66424c3b98e745d300b0c5f881372a040216dfcbdffda7ce"),
        tinyAsr("nl-sv-no-da-is-af", 37, "f3953e13b986071c11fc333ae6d9ca973fc0a67e9364fb5203e4ac7082e8d234"),
        tinyAsr("pl-cs-sk", 30, "571550b959e5214de3d8426db75cf108eda63bb532795200c32f0838fbb91849"),
        tinyAsr("ro-sq", 35, "3ded1e7a2330cf38ebabbf1521d90f91ab6f3c32fbf01be009910fc190546d91"),
        tinyAsr("ta-te-kn-ml", 37, "650a602c38c3472f0edc7aed79419fa059dc1b8887dc2e49e2333503add04853"),
        tinyAsr("tg", 35, "33eaf337b15c98673606e8865be06aa5847c329aed16fd623ac80cdf46592785"),
        tinyAsr("th-lo", 35, "eb8454822468b5d6b84846cd51ad92b1714278d435cefb818f8b43de68916e5c"),
        tinyAsr("tk", 35, "17c8a03f92f6a80f3d20536fea81b685b8fe801f7b2226c767cf0f27fb27c967"),
        tinyAsr("tr-az", 30, "84120b4649fa4d0d44888ef149d03cac9e4cdfd895d3dd17739f07cc63c85f67"),
        tinyAsr("tt-ba", 36, "ef115fb5378a2dfed47504c39383fb64a57561fdc417044e1732a2959b7feb7c"),
        tinyAsr("uz", 33, "525696fb30a35ca5adb5615faec55553f451b9c2aa5401b33fa15bec2ae833b6"),
        tinyAsr("vi", 35, "3181dd5e2382c447fb09e204b90dd43f5cf93d44dab32ee20bb2b162cee139bb"),
        tinyAsr("yue", 38, "8e7cce5aed5c546930259bb7f0eb5073b72194c2a403775b5b30e00c32fec29e"),
        tinyAsr("zh", 36, "5c381dab6ed388ac485c957835e3fe0d67edaebf00c98163b0666dabab478eea"),
        tinyAsr("en-fa", 29, "026ec5da9f9eede7619f2c18e1fe2766a389dd6368f998572d2edc7cb9e36411"),
        tinyAsr("en-km", 29, "3c967ecf85208ef859f8610084df306b844f01a82f072aeda1413f960774d590"),
        tinyAsr("en-ru-uk", 32, "5215d4e6c90b9c119f1267862d83833ba5b6ea9c28c5df4ebefe4265e26f2f53")
    )

    val models = tinyAsrModels + whisperModels

    private fun tinyAsr(languages: String, sizeMb: Int, sha256: String) = VoiceModelItem(
        id = "$TINYASR_ID_PREFIX$languages",
        displayName = "TinyASR (${languages.uppercase(Locale.ROOT).replace("-", ", ")})",
        engineType = VoiceConstants.ENGINE_WHISPER,
        language = languages.split("-").joinToString { code ->
            val locale = Locale.getDefault()
            Locale.forLanguageTag(code).getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) }
        },
        languageCode = languages,
        sizeMb = "$sizeMb MB",
        downloadUrl = "https://raw.githubusercontent.com/dkaraush/tinyasr/$TINYASR_COMMIT/models/$languages.tzf.gz",
        browserUrl = "https://github.com/dkaraush/tinyasr/tree/$TINYASR_COMMIT/models",
        sha256 = sha256
    )

    private val variants = mapOf("nb" to "no", "nn" to "no", "ckb" to "ku")

    /** Plugins from this contract on keep each TinyASR model next to the others, choose by the language, and can transcribe live */
    private const val CONTRACT_MODEL_PER_LANGUAGE = 2

    /** The name under which the plugin keeps the model: older plugins have only one place for all */
    fun slotOf(model: VoiceModelItem, contractVersion: Int?) =
        if (isTinyAsr(model.id) && (contractVersion ?: 1) >= CONTRACT_MODEL_PER_LANGUAGE) model.id else model.engineType

    fun installedModelKey(slot: String) = "installed_model_$slot"

    /** The TinyASR models that were imported under their own name */
    fun installedPacks(prefs: SharedPreferences) = tinyAsrModels.filter { prefs.contains(installedModelKey(it.id)) }

    fun hasInstalledModel(prefs: SharedPreferences) =
        prefs.contains(installedModelKey(VoiceConstants.ENGINE_WHISPER)) || installedPacks(prefs).isNotEmpty()

    /** Whether the language can be detected: Whisper does it, TinyASR can't */
    fun canDetectLanguage(prefs: SharedPreferences): Boolean {
        val main = prefs.getString(installedModelKey(VoiceConstants.ENGINE_WHISPER), null)
        return if (main == null) installedPacks(prefs).isEmpty() else !isTinyAsr(main)
    }

    /**
     * Whether the plugin can show the words of a dictation in [languageTag] while they are spoken: TinyASR does it, Whisper
     * needs the whole recording. The plugin takes a model made for the language, else the main one.
     */
    fun canTranscribeLive(prefs: SharedPreferences, languageTag: String?, contractVersion: Int?): Boolean {
        if ((contractVersion ?: 1) < CONTRACT_MODEL_PER_LANGUAGE) return false
        val code = languageTag.orEmpty().substringBefore('-').lowercase().let { variants[it] ?: it }
        return isTinyAsr(prefs.getString(installedModelKey(VoiceConstants.ENGINE_WHISPER), null))
            || installedPacks(prefs).any { code in it.languageCode.split("-") }
    }

    fun isTinyAsr(id: String?) = id?.startsWith(TINYASR_ID_PREFIX) == true

    /** The TinyASR models for the languages (of locales), for each language the one that has most of the others too */
    fun recommendedFor(languages: Collection<String>): List<VoiceModelItem> {
        // Locale has the old codes of some languages, and some keyboards have the code of a variant
        val codes = languages.map { Locale.forLanguageTag(it).toLanguageTag() }
            .map { variants[it] ?: it }.distinct()
        return codes.mapNotNull { code ->
            tinyAsrModels.filter { code in it.languageCode.split("-") }
                .maxByOrNull { model -> codes.count { it in model.languageCode.split("-") } }
        }.distinct()
    }

    fun findById(id: String): VoiceModelItem? {
        return models.firstOrNull { it.id == id }
    }
}
