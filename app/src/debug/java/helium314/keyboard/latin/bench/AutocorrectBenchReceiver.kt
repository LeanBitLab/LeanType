// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.bench

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import com.android.inputmethod.latin.utils.BinaryDictionaryUtils
import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.KeyboardId
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.DictionaryFacilitator
import helium314.keyboard.latin.DictionaryFacilitatorImpl
import helium314.keyboard.latin.NgramContext
import helium314.keyboard.latin.Suggest
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.WordComposer
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.SubtypeSettings
import helium314.keyboard.latin.utils.getSecondaryLocales
import helium314.keyboard.latin.utils.prefs
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.roundToInt

/**
 * Debug builds only. Replays typed words through the shown keyboard, the native decoder and [Suggest], and writes
 * what auto-correction would commit. Driven by tools/autocorrect_bench/bench.py, which also describes the formats.
 *
 * Uses its own dictionaries without learned history, contacts and apps, so a run does not depend on earlier typing.
 */
class AutocorrectBenchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val dir = context.getExternalFilesDir(null) ?: return
        val threshold = intent.getStringExtra("threshold")?.toFloat() ?: THRESHOLD_DEFAULT
        // words committed before the cases, they set the confidence of each language like while typing
        val history = intent.getStringExtra("history").orEmpty().split(' ').filter { it.isNotEmpty() }
        val appContext = context.applicationContext
        val output = File(dir, "bench_out.tsv")
        output.delete()
        // not the shown keyboard: that one is shifted after a sentence end, and the decoder gets other results with it
        val keyboard = runCatching { unshiftedKeyboard() }.onFailure { Log.e(TAG, "no keyboard", it) }.getOrNull()
        thread(name = "autocorrect-bench") {
            val result = try {
                requireNotNull(keyboard) { "show the keyboard first" }
                run(appContext, keyboard, File(dir, "bench_in.tsv").readLines(), threshold, history)
            } catch (e: Exception) {
                Log.e(TAG, "bench failed", e)
                "#error\t$e\n"
            }
            // the host waits for the file, so it must appear complete
            val partial = File(dir, "bench_out.tmp")
            partial.writeText(result)
            partial.renameTo(output)
        }
    }

    private fun unshiftedKeyboard(): Keyboard {
        val field = KeyboardSwitcher::class.java.getDeclaredField("mKeyboardLayoutSet").apply { isAccessible = true }
        return (field.get(KeyboardSwitcher.getInstance()) as KeyboardLayoutSet).getKeyboard(KeyboardId.ELEMENT_ALPHABET)
    }

    private fun run(context: Context, keyboard: Keyboard, lines: List<String>, threshold: Float,
                    history: List<String>): String {
        val prefs = context.prefs()
        val overrides = mapOf(Settings.PREF_AUTO_CORRECTION to true)
        val previous = overrides.keys.associateWith { if (prefs.contains(it)) prefs.getBoolean(it, false) else null }
        val hadThreshold = prefs.contains(Settings.PREF_AUTO_CORRECT_THRESHOLD)
        val previousThreshold = prefs.getFloat(Settings.PREF_AUTO_CORRECT_THRESHOLD, THRESHOLD_DEFAULT)
        val facilitator: DictionaryFacilitator = DictionaryFacilitatorImpl()
        try {
            // the score limit used by Suggest is derived from these settings
            prefs.edit {
                overrides.forEach { putBoolean(it.key, it.value) }
                putFloat(Settings.PREF_AUTO_CORRECT_THRESHOLD, threshold)
            }
            Thread.sleep(SETTINGS_RELOAD_MILLIS)
            val locale = keyboard.mId.locale
            facilitator.resetDictionaries(context, locale, false, false, false, "", null)
            facilitator.waitForLoadingMainDictionaries(30, TimeUnit.SECONDS)
            require(facilitator.hasAtLeastOneInitializedMainDictionary()) { "no main dictionary for $locale" }
            val suggest = Suggest(facilitator).apply { setAutoCorrectionThreshold(threshold) }
            val keys = keyboard.sortedKeys.filter { it.code > 0 && Character.isLetter(it.code) }

            history.forEach { facilitator.adjustConfidences(it, false) }
            val confidences = facilitator.localesAndConfidences()

            val result = StringBuilder()
            val settings = Settings.getValues()
            val extraLocales = getSecondaryLocales(SubtypeSettings.getSelectedSubtype(prefs).extraValue)
            result.append("#meta\tlocales=${(listOf(locale) + extraLocales).joinToString(",")}" +
                    "\tgestureLib=${JniUtils.sHaveNativeGestureLib}\tconfidences=$confidences\temojis=${settings.mSuggestEmojis}\tmultiword=${!settings.mDisableMultiWordSuggestions}\tthreshold=$threshold\tkeyboard=${keyboard.mId.mWidth}x${keyboard.mOccupiedHeight}" +
                    "\tkeyWidth=${keyboard.mMostCommonKeyWidth}\n")
            var keyPresses = 0
            val start = SystemClock.elapsedRealtimeNanos()
            for (line in lines) {
                if (line.isBlank() || line.startsWith("#")) continue
                val case = runCase(suggest, keyboard, keys, line)
                keyPresses += case.substringAfter('\t').substringBefore('\t').length
                result.append(case).append('\n')
            }
            val millis = (SystemClock.elapsedRealtimeNanos() - start) / 1_000_000.0
            result.append("#time\t${"%.2f".format(Locale.ROOT, millis / keyPresses.coerceAtLeast(1))}\n")
            result.append("#done\n")
            return result.toString()
        } finally {
            facilitator.closeDictionaries()
            prefs.edit {
                previous.forEach { (key, value) -> if (value == null) remove(key) else putBoolean(key, value) }
                if (hadThreshold) putFloat(Settings.PREF_AUTO_CORRECT_THRESHOLD, previousThreshold)
                else remove(Settings.PREF_AUTO_CORRECT_THRESHOLD)
            }
        }
    }

    // input: id \t previous words (space separated, may be empty) \t text \t offsets "dx:dy,..." (in key sizes)
    private fun runCase(suggest: Suggest, keyboard: Keyboard, keys: List<Key>, line: String): String {
        val (id, previous, text, offsetText) = line.split('\t')
        val offsets = offsetText.split(',').map { pair -> pair.split(':').map { it.toFloat() } }
        val previousWords = previous.split(' ').filter { it.isNotEmpty() }.reversed()
        val ngramContext = if (previousWords.isEmpty()) NgramContext.BEGINNING_OF_SENTENCE
            else NgramContext(*previousWords.take(3).map { NgramContext.WordInfo(it) }.toTypedArray())

        val composer = WordComposer()
        composer.restartCombining("")
        composer.setCapitalizedModeAtStartComposingTime(
            if (previousWords.isEmpty() && text.first().isUpperCase()) WordComposer.CAPS_MODE_AUTO_SHIFTED
            else WordComposer.CAPS_MODE_OFF)
        var words: SuggestedWords? = null
        text.forEachIndexed { index, char ->
            val (dx, dy) = offsets[index]
            val (code, x, y) = tap(keys, char, dx, dy)
            val event = Event.createSoftwareKeypressEvent(code, KeyCode.NOT_SPECIFIED, 0, x, y, false)
            composer.applyProcessedEvent(composer.processEvent(event))
            // after each letter, like while typing: the decoder keeps state between the calls
            words = suggest.getSuggestedWords(composer, ngramContext, keyboard,
                Settings.getValues().mSettingsValuesForSuggestion, true, SuggestedWords.INPUT_STYLE_TYPING, 0)
        }
        val suggested = words!!
        val typed = composer.getTypedWord()
        val committed = if (suggested.mWillAutoCorrect) suggested.getWord(SuggestedWords.INDEX_OF_AUTO_CORRECTION) else typed
        val candidates = (0 until minOf(suggested.size(), 6)).joinToString("|") {
            val info = suggested.getInfo(it)
            val normalized = BinaryDictionaryUtils.calcNormalizedScore(typed, info.mWord, info.mScore)
            "${info.mWord}~${info.mSourceDict.mDictType}:${info.mSourceDict.mLocale?.language.orEmpty()}~${info.mScore}~${info.mKindAndFlags}~$normalized"
        }
        return "$id\t$typed\t$committed\t$candidates"
    }

    // the touch point is the key center moved by the offset, and the typed letter is the key it lands on
    private fun tap(keys: List<Key>, char: Char, dx: Float, dy: Float): Triple<Int, Int, Int> {
        val intended = keys.firstOrNull { Character.toLowerCase(it.code) == char.lowercaseChar().code }
            ?: return Triple(char.code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE)
        val x = (intended.x + intended.width / 2 + dx * intended.width).roundToInt()
        val y = (intended.y + intended.height / 2 + dy * intended.height).roundToInt()
        // nearest letter, so a point on space or shift still gives a letter
        val hit = keys.minBy { it.squaredDistanceToEdge(x, y) }
        val code = if (char.isUpperCase()) Character.toUpperCase(hit.code) else Character.toLowerCase(hit.code)
        return Triple(code, x, y)
    }

    private companion object {
        const val TAG = "AutocorrectBench"
        const val THRESHOLD_DEFAULT = 0.067f
        const val SETTINGS_RELOAD_MILLIS = 500L
    }
}
