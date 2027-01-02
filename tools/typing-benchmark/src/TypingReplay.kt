// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard

import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.core.content.edit
import com.android.inputmethod.latin.BinaryDictionary
import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.keyboard.KeyboardId
import helium314.keyboard.keyboard.KeyboardLayoutSet
import helium314.keyboard.keyboard.FlickDirection
import helium314.keyboard.keyboard.SwipeTypingProximity
import helium314.keyboard.latin.*
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.personalization.UserHistoryDictionary
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsValuesForSuggestion
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.RevertedCorrectionHistory
import helium314.keyboard.latin.utils.ScriptUtils
import helium314.keyboard.latin.utils.SubtypeUtilsAdditional
import helium314.keyboard.latin.utils.prefs
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.*
import kotlin.random.Random
import kotlin.test.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Real keyboard builder, dictionary, JNI trie, composer and suggestion decision.
// Synthetic, seeded movements. Does not measure a touchscreen or the editor.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [ShadowLocaleManagerCompat::class, ShadowInputMethodManager2::class])
class TypingReplay {
    private data class Stroke(val key: Key?, val slot: Int, val code: Char, val dx: Int, val dy: Int)
    private data class Trial(val group: String, val target: String, val keys: List<Stroke>,
                             val mode: String, val prev: String = "")

    private fun layout(ime: LatinIME, mode: String): Keyboard {
        val name = if (mode == "tap") "qwerty" else "thumbkey_twohands_english"
        val subtype = SubtypeUtilsAdditional.createEmojiCapableAdditionalSubtype(Locale.US, name, true)
        val params = KeyboardLayoutSet.Params().apply {
            mContext = ime
            mMode = KeyboardLayoutSet.Builder.getKeyboardMode(mEditorInfo)
            mKeyboardWidth = if (mode == "split") 1100 else 600
            mKeyboardHeight = 360
            mSubtype = RichInputMethodSubtype.get(subtype)
            mIsSplitLayoutEnabled = mode == "split"
            mOneHandedModeEnabled = mode == "compact"
            mFloatingModeEnabled = mode == "floating"
        }
        return KeyboardLayoutSet(ime, params).getKeyboard(KeyboardId.ELEMENT_ALPHABET).also {
            check(it.proximityInfo.nativeProximityInfo != 0L)
        }
    }

    private val step = 24
    private fun stroke(key: Key, slot: Int, code: Char, offset: Double, distance: Double): Stroke {
        val angle = (slot + offset) * PI / 4
        return Stroke(key, slot, code, (sin(angle) * step * distance).roundToInt(),
            (-cos(angle) * step * distance).roundToInt())
    }

    private fun trials(boards: Map<String, Keyboard>, dictionary: BinaryDictionary): List<Trial> {
        val split = System.getProperty("typing.split")
        require(split == "dev" || split == "test" || split == "challenge") { "Unknown split $split" }
        val test = split == "test"
        val random = Random(if (test) 73901 else 21043)
        val result = mutableListOf<Trial>()
        val modes = boards.keys.filter { it != "tap" }
        val sources = boards.mapValues { (_, board) ->
            board.sortedKeys.flatMap { key ->
                val list = mutableListOf(key.code.toChar() to (key to -1))
                for (dir in FlickDirection.entries) {
                    val code = key.layoutFlicks?.get(dir.ordinal)?.code ?: continue
                    if (code in 32..126) list.add(code.toChar() to (key to dir.ordinal))
                }
                list
            }.groupBy({ it.first }, { it.second })
        }
        fun spell(word: String, mode: String, side: Int? = null) = word.map { c ->
            val options = sources.getValue(mode)[c.lowercaseChar()]
            if (options == null) Stroke(null, -1, c, 0, 0) else {
                val (key, slot) = if (side == null) options.random(random) else options[side % options.size]
                stroke(key, slot, c, random.nextDouble(-.29, .29),
                    if (slot < 0) random.nextDouble(0.0, .5) else random.nextDouble(1.25, 3.1))
            }
        }
        // A separate, fixed vocabulary keeps the seeded reference trials byte-for-byte comparable.
        if (split == "challenge") {
            for (mode in modes) {
                fun probes(group: String, vararg words: String) {
                    for (word in words) result.add(Trial(group, word, spell(word, mode), mode))
                }
                probes("mixedCase", "iPhone", "GitHub", "NixOS", "OpenSSH", "Wayland", "PostgreSQL", "PyPI", "VoIP")
                probes("names", "Asha", "Tariq", "Daria", "Katya", "Malik", "Nadia", "O'Neil", "Mika")
                probes("multilingual", "merci", "grande", "hola", "genau", "hermano", "tiempo", "papel", "fatto")
                probes("short", "api", "ssh", "btw", "ty", "url", "brb", "imo", "faq")
                for ((typed, target) in listOf("cnt" to "cent", "frm" to "from", "tmrw" to "tomorrow",
                        "libary" to "library", "languge" to "language", "adress" to "address",
                        "exra" to "extra", "stret" to "street"))
                    result.add(Trial("missing", target, spell(typed, mode), mode))
                for ((previous, word) in listOf("you" to "can", "he" to "read", "next" to "week",
                        "rain" to "coat", "their" to "own", "right" to "now"))
                    result.add(Trial("context", word, spell(word, mode), mode, previous))
            }
            return result
        }
        // Regression examples are separate from the dictionary sample.
        for (mode in modes) for (side in 0..1) {
            for ((typed, target, offset) in listOf(Triple("pou", "you", .42), Triple("ifm", "I'm", .42))) {
                val keys = spell(typed, mode, side).toMutableList()
                val i = typed.indexOfFirst { it == 'p' || it == 'f' }
                val s = keys[i]
                check(s.slot >= 0 && s.key!!.layoutFlicks!![s.slot + 1]?.code == target[i].code)
                keys[i] = stroke(s.key!!, s.slot, s.code, offset, 1.6)
                result.add(Trial("example", target, keys, mode))
            }
        }
        for (word in listOf("I'm", "you", "YOU", "You", "James", "McKay", "Alexandra", "Kim", "will",
                "well", "its", "we're", "ill", "idk", "omg", "usb", "cpu", "Zevra", "RustDesk", "nixos",
                "kotlin", "florp", "zorbax", "GitLab", "café", "mañana", "hola", "gracias", "東京", "über"))
            result.add(Trial("protect", word, spell(word, "full"), "full"))
        for ((typed, target) in listOf("dont" to "don't", "im" to "I'm", "youre" to "you're",
                "Ive" to "I've", "THe" to "The", "heLlo" to "hello", "teh" to "the"))
            result.add(Trial("case", target, spell(typed, "full"), "full"))
        for ((prev, typed) in listOf("went" to "too", "want" to "too", "going" to "home", "I'm" to "going",
                "are" to "you", "like" to "your", "very" to "well", "thank" to "you", "it's" to "too"))
            result.add(Trial("validContext", typed, spell(typed, "full"), "full", prev))

        val words = mutableListOf<BinaryDictionary.WordAndFrequency>()
        var token = 0
        do {
            val next = dictionary.getNextWordAndFrequency(token)
            val entry = next.mWordAndFrequency
            val w = entry.mWord
            if (entry.mFrequency > 0 && w.length in 3..14 && w.all { it in 'a'..'z' }
                && ((w.hashCode() and 1) == 1) == test) words.add(entry)
            token = next.mNextToken
        } while (token != 0)
        words.sortWith(compareByDescending<BinaryDictionary.WordAndFrequency> { it.mFrequency }.thenBy { it.mWord })
        val sample = words.take(500) + words.drop(500).take(15000).shuffled(random).take(500)
        check(sample.size == 1000)
        val context = mutableMapOf<String, String>()
        for (prev in words.take(800)) {
            val links = dictionary.getWordProperty(prev.mWord, false)?.mNgrams.orEmpty()
            for (link in links.sortedByDescending { it.mTargetWord.getProbability() }.take(20))
                context.putIfAbsent(link.mTargetWord.mWord, prev.mWord)
        }
        for ((n, entry) in sample.withIndex()) {
            val word = entry.mWord
            val mode = modes[n % modes.size]
            val clean = spell(word, mode)
            result.add(Trial("clean", word, clean, mode))
            val i = random.nextInt(word.length - 1)
            fun edit(label: String, changed: List<Stroke>) {
                if (changed.map { it.code } != clean.map { it.code }) result.add(Trial(label, word, changed, mode))
            }
            when (n % 3) {
                0 -> edit("missing", clean.filterIndexed { j, _ -> i != j })
                1 -> edit("extra", clean.toMutableList().apply { add(i, clean[i]) })
                2 -> edit("swap", clean.toMutableList().apply { this[i] = clean[i+1]; this[i+1] = clean[i] })
            }
            val taps = spell(word, "tap").toMutableList()
            val k = taps[i].key!!
            val near = boards.getValue("tap").sortedKeys.filter { it.code in 97..122 && it != k }
                .sortedBy { hypot((it.x - k.x).toDouble(), (it.y - k.y).toDouble()) }.take(4).random(random)
            taps[i] = Stroke(near, -1, near.code.toChar(), 0, 0)
            result.add(Trial("tap", word, taps, "tap"))
            for (delta in 1..2) {
                val choices = clean.indices.shuffled(random)
                for (j in choices) {
                    val s = clean[j]
                    if (s.slot < 0) continue
                    val key = s.key!!
                    val move = listOf(-delta, delta).shuffled(random).firstOrNull {
                        val other = key.layoutFlicks!![(s.slot + it + 8) % 8]?.code
                        other != null && (other in 97..122 || other == 39)
                    } ?: continue
                    val slot = (s.slot + move + 8) % 8
                    val code = key.layoutFlicks!![slot]!!.code.toChar()
                    val error = stroke(key, slot, code, -move.sign * random.nextDouble(.03, .46),
                        random.nextDouble(1.08, 2.7))
                    check(FlickDirection.fromMovement(error.dx, error.dy).ordinal == slot)
                    val changed = clean.toMutableList().apply { this[j] = error }
                    edit(if (delta == 1) "adjacent" else "distant", changed)
                    if (delta == 1 && word.length >= 5) edit("combined", changed.filterIndexed { pos, _ -> pos != (j+2) % word.length })
                    break
                }
            }
            context[word]?.let { prev ->
                result.add(Trial("context", word, clean.filterIndexed { p, _ -> p != i }, mode, prev))
            }
            val tap = clean.indices.firstOrNull { clean[it].slot < 0 && clean[it].key?.layoutFlicks != null }
            if (tap != null) {
                val key = clean[tap].key!!
                val slot = FlickDirection.entries.filter { key.layoutFlicks!![it.ordinal]?.code in 97..122 }.randomOrNull(random)
                if (slot != null) edit("overshoot", clean.toMutableList().apply {
                    this[tap] = stroke(key, slot.ordinal, key.layoutFlicks!![slot.ordinal]!!.code.toChar(), -.14, 1.06)
                })
            }
            val j = clean.indices.firstOrNull { clean[it].slot >= 0 } ?: continue
            val s = clean[j]
            val key = s.key!!
            edit("short", clean.toMutableList().apply {
                this[j] = stroke(key, s.slot, key.code.toChar(), .12, .88).copy(slot = -1)
            })
        }
        // Append controls without perturbing the seeded main sample. Spell foreign words
        // with only English enabled to measure the harder unrecognized-vocabulary case.
        val cases = result.shuffled(random).toMutableList()
        fun controls(source: BinaryDictionary, label: String, eligible: (String) -> Boolean) {
            val entries = mutableListOf<BinaryDictionary.WordAndFrequency>()
            var cursor = 0
            do {
                val next = source.getNextWordAndFrequency(cursor)
                val entry = next.mWordAndFrequency
                val word = entry.mWord
                if (entry.mFrequency > 0 && word.length in 3..14 && ((word.hashCode() and 1) == 1) == test &&
                    eligible(word)) entries.add(entry)
                cursor = next.mNextToken
            } while (cursor != 0)
            entries.sortWith(compareByDescending<BinaryDictionary.WordAndFrequency> { it.mFrequency }.thenBy { it.mWord })
            val sampleWords = entries.asSequence().map { it.mWord }
                .filter { source === dictionary || !dictionary.isInDictionary(it) }.take(250).toList()
            check(sampleWords.size == 250)
            for ((index, word) in sampleWords.withIndex()) {
                val mode = modes[index % modes.size]
                cases.add(Trial(label, word, spell(word, mode), mode))
            }
        }
        controls(dictionary, "title") { it.first() in 'A'..'Z' && it.drop(1).all { c -> c in 'a'..'z' } }
        val file = File("src/main/assets/dicts/main_es.dict")
        val spanish = BinaryDictionary(file.absolutePath, 0L, file.length(), false,
            Locale.forLanguageTag("es"), Dictionary.TYPE_MAIN, false)
        controls(spanish, "foreign") { it.all { c -> c in 'a'..'z' } }
        spanish.close()
        return cases
    }

    private fun compose(composer: WordComposer, board: Keyboard, keys: List<Stroke>) {
        composer.reset()
        for (s in keys) {
            val key = s.key
            val x = if (key == null) Constants.NOT_A_COORDINATE else key.x + key.width / 2
            val y = if (key == null) Constants.NOT_A_COORDINATE else key.y + key.height / 2
            val alternatives = key?.let {
                SwipeTypingProximity.alternatives(it, s.code.code, FlickDirection.entries.getOrNull(s.slot),
                    s.dx, s.dy, step, board, x, y)
            }
            val event = Event.createSoftwareKeypressEvent(s.code.code, 0, x, y, false, alternatives)
            composer.applyProcessedEvent(composer.processEvent(event))
        }
    }

    // Outside the timed sample. Load the production combination of main and learned dictionaries.
    @Test fun learnedFlicks() {
        val ime = Robolectric.setupService(LatinIME::class.java)
        ime.prefs().edit { putBoolean(Settings.PREF_AUTO_CORRECTION, true) }
        val field = EditorInfo().apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
            packageName = ime.packageName
        }
        Settings.getInstance().loadSettings(ime, Locale.US, InputAttributes(field, false, ime.packageName),
            ScriptUtils.SCRIPT_LATIN)
        val board = layout(ime, "full")
        val dir = checkNotNull(DictionaryInfoUtils.getCacheDirectoryForLocale(Locale.US, ime))
        File("src/main/assets/dicts/main_en-US.dict").copyTo(File(dir, "main.dict"), overwrite = true)
        val dictionaries = DictionaryFacilitatorImpl()
        dictionaries.resetDictionaries(ime, Locale.US, false, true, true, "", null)
        dictionaries.waitForLoadingMainDictionaries(20, TimeUnit.SECONDS)
        check(dictionaries.hasAtLeastOneInitializedMainDictionary())
        val history = UserHistoryDictionary.getDictionary(ime, Locale.US, null, null)
        val suggest = Suggest(dictionaries)
        suggest.setAutoCorrectionThreshold(Defaults.PREF_AUTO_CORRECT_THRESHOLD)
        val settings = SettingsValuesForSuggestion(true, false, "fallback")
        val composer = ime.inputLogic.wordComposer
        val context = NgramContext.getEmptyPrevWordsContext(0)

        // Seed history from an older installation. New learning may reject these variants.
        fun seedHistory(vararg words: String) {
            val timestamp = (System.currentTimeMillis() / 1000).toInt()
            repeat(4) {
                for (word in words) UserHistoryDictionary.addToDictionary(history, context, word, false, timestamp)
            }
            history.awaitChanges()
            for (word in words) check(history.getFrequency(word) >= 0) { "History missing $word" }
        }
        fun expect(typed: String, target: String, offset: Double = 0.0, autoCaps: Boolean = false,
                   previous: NgramContext = context, travel: Double = 3.3) {
            val keys = typed.mapIndexed { i, c ->
                val code = c.lowercaseChar().code
                val angle = if (c.equals(target[i], ignoreCase = true)) 0.0 else offset
                board.sortedKeys.firstNotNullOfOrNull { key ->
                    val slots = key.layoutFlicks ?: return@firstNotNullOfOrNull null
                    if (key.code == code) stroke(key, -1, c, 0.0, 0.0)
                    else slots.indexOfFirst { it?.code == code }.takeIf { it >= 0 }?.let { stroke(key, it, c, angle, travel) }
                } ?: Stroke(null, -1, c, 0, 0)
            }
            compose(composer, board, keys)
            check(composer.typedWord == typed && composer.hasDirectionalInput())
            composer.setCapitalizedModeAtStartComposingTime(when {
                autoCaps -> WordComposer.CAPS_MODE_AUTO_SHIFTED
                typed.first().isUpperCase() -> WordComposer.CAPS_MODE_MANUAL_SHIFTED
                else -> WordComposer.CAPS_MODE_OFF
            })
            fun commit(enabled: Boolean): String {
                val words = suggest.getSuggestedWords(composer, previous, board, settings, enabled,
                    SuggestedWords.INPUT_STYLE_TYPING, 0)
                ime.inputLogic.setSuggestedWords(words)
                return composer.getAutoCorrectionOrNull()?.mWord ?: typed
            }
            val actual = commit(true)
            check(actual == target) { "Expected $typed to commit $target, got $actual at offset $offset" }
            if (typed == target) return
            check(commit(false) == typed)
            RevertedCorrectionHistory.record(typed, target, remember = false)
            check(commit(true) == typed)
            RevertedCorrectionHistory.remove(typed, target)
            check(commit(true) == target)
        }
        try {
            // A common phrase can put a history duplicate ahead of the main correction.
            val now = (System.currentTimeMillis() / 1000).toInt()
            for ((before, typo, word) in listOf(Triple("are", "pou", "you"), Triple("thank", "pou", "you"),
                    Triple("the", "qoy", "boy"))) {
                val previous = NgramContext(NgramContext.WordInfo(before))
                UserHistoryDictionary.addToDictionary(history, context, before, true, now)
                repeat(12) { UserHistoryDictionary.addToDictionary(history, previous, word, true, now) }
                history.awaitChanges()
                for (offset in listOf(-.46, 0.0, .42)) expect(typo, word, offset, previous = previous)
            }
            for ((typed, word) in listOf("b}t" to "but", "c}t" to "cut", "s}n" to "sun", "but" to "but",
                    "j/st" to "just", "m/st" to "must", "j/mp" to "jump",
                    "\\hatever" to "whatever", "\\orld" to "world", "/hatever" to "/hatever"))
                for (offset in listOf(-.46, 0.0, .42)) expect(typed, word, offset)
            expect("Pou", "You", -.46, autoCaps = true)
            seedHistory("i'm")
            expect("ifm", "I'm")
            seedHistory("ifm", "pou", "baja", "og")
            for (offset in listOf(-.46, 0.0, .42)) {
                expect("ifm", "I'm", offset)
                expect("pou", "you", offset)
                expect("Pou", "You", offset, autoCaps = true)
                expect("Pou", "You", offset)
            }
            // The dictionary gives these shortcuts maximum score. A short flick on
            // N can still mean a tap on N, but a long flick toward M rules it out.
            expect("mot", "not", travel = 1.1)
            expect("mot", "mot")
            expect("uf", "uf")
            expect("wierd", "weird")
            expect("bern", "bern")
            for (word in listOf("Bern", "Shel", "Mary", "Brian", "Kim")) {
                expect(word, word)
                expect(word, word, autoCaps = true)
            }
            for (word in listOf("if", "its", "we're", "You", "Ifm", "baja", "og")) expect(word, word)
        } finally {
            RevertedCorrectionHistory.clear()
            dictionaries.closeDictionaries()
        }
    }

    @Test fun replay() {
        val ime = Robolectric.setupService(LatinIME::class.java)
        ime.prefs().edit { putBoolean(Settings.PREF_AUTO_CORRECTION, true) }
        val boards = listOf("full", "split", "compact", "floating", "tap").associateWith { layout(ime, it) }
        if (System.getProperty("typing.legacy") == "true") {
            check(JniUtils.sHaveNativeGestureLib && JniUtils.hasSeparateFlickDecoder)
            for ((mode, board) in boards) {
                val proximity = board.proximityInfo
                check((mode == "tap") == (proximity.flickProximityInfo == 0L))
                check(proximity.flickProximityInfo != proximity.nativeProximityInfo)
            }
        }
        val file = File("src/main/assets/dicts/main_en-US.dict")
        val dict = BinaryDictionary(file.absolutePath, 0L, file.length(), false, Locale.US, Dictionary.TYPE_MAIN, false)
        check(dict.isValidDictionary)
        val suggest = Suggest(SingleDictionaryFacilitator(dict))
        suggest.setAutoCorrectionThreshold(Defaults.PREF_AUTO_CORRECT_THRESHOLD)
        val settings = SettingsValuesForSuggestion(true, false, "fallback")
        val cases = trials(boards, dict)
        // Replay the same examples at sentence start after the timed sample.
        val autoCaps = cases.filter { it.group == "example" }.map { t ->
            val keys = t.keys.toMutableList()
            keys[0] = keys[0].copy(code = keys[0].code.uppercaseChar())
            t.copy(group = "autoCaps", keys = keys, target = t.target.replaceFirstChar { it.uppercaseChar() })
        }
        val memory = Class.forName("java.lang.management.ManagementFactory").getMethod("getThreadMXBean").invoke(null)
        val readBytes = Class.forName("com.sun.management.ThreadMXBean").getMethod("getThreadAllocatedBytes", Long::class.javaPrimitiveType)
        fun bytes(id: Long) = readBytes.invoke(memory, id) as Long
        val thread = Thread.currentThread().id
        val composer = ime.inputLogic.wordComposer
        File(checkNotNull(System.getProperty("typing.report"))).bufferedWriter().use { out ->
            val warmup = cases.takeLast(300)
            for ((n, t) in (warmup + cases + autoCaps).withIndex()) {
                val board = boards.getValue(t.mode)
                val context = if (t.prev.isEmpty()) NgramContext.getEmptyPrevWordsContext(0) else NgramContext(NgramContext.WordInfo(t.prev))
                compose(composer, board, t.keys)
                if (t.group == "autoCaps") composer.setCapitalizedModeAtStartComposingTime(WordComposer.CAPS_MODE_AUTO_SHIFTED)
                val typed = composer.typedWord
                val before = bytes(thread)
                val start = System.nanoTime()
                val words = suggest.getSuggestedWords(composer, context, board, settings, true, SuggestedWords.INPUT_STYLE_TYPING, n)
                val elapsed = System.nanoTime() - start
                val allocated = bytes(thread) - before
                ime.inputLogic.setSuggestedWords(words)
                val commit = composer.getAutoCorrectionOrNull()?.mWord ?: typed
                if (t.group == "autoCaps") {
                    check(commit == t.target) { "Auto-shift $typed selected $commit instead of ${t.target} on ${t.mode}" }
                    continue
                }
                if (n < warmup.size) continue
                if (t.group == "example") {
                    fun repeatWord(enabled: Boolean): SuggestedWords {
                        val next = suggest.getSuggestedWords(composer, context, board, settings, enabled,
                            SuggestedWords.INPUT_STYLE_TYPING, n)
                        ime.inputLogic.setSuggestedWords(next)
                        return next
                    }
                    check(commit == t.target)
                    val disabled = repeatWord(false)
                    check(!disabled.mWillAutoCorrect && (1 until disabled.size).any { disabled.getInfo(it).mWord == commit })
                    // Same bounded signal as an explicit rejection. Exercise decision and commit again.
                    RevertedCorrectionHistory.record(typed, commit, remember = false)
                    check(!repeatWord(true).mWillAutoCorrect && composer.getAutoCorrectionOrNull()?.mWord == typed)
                    RevertedCorrectionHistory.remove(typed, commit)
                    check(repeatWord(true).mWillAutoCorrect && composer.getAutoCorrectionOrNull()?.mWord == commit)
                }
                val options = (1 until words.size).map { words.getInfo(it) }.filter { it.mWord != typed }
                out.appendLine(listOf(t.group, t.mode, t.prev, t.target, typed, commit, elapsed, allocated,
                    options.joinToString("|") { "${it.mWord}:${it.mScore}" }).joinToString("\t"))
            }
        }
        dict.close()
    }
}
