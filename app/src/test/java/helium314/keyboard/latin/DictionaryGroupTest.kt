package helium314.keyboard.latin

import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.dictionary.ExpandableBinaryDictionary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.Mockito.RETURNS_DEFAULTS
import org.mockito.Mockito.mock
import org.mockito.Mockito.verify
import org.mockito.Mockito.never
import org.mockito.Mockito.`when`
import java.util.Locale

class DictionaryGroupTest {

    @Test
    fun testWeightForLocale() {
        val dictGroupClass = Class.forName("helium314.keyboard.latin.DictionaryGroup")
        val constructor = dictGroupClass.declaredConstructors.first { it.parameterCount == 4 }
        constructor.isAccessible = true
        val confidence = dictGroupClass.getDeclaredField("confidence").apply { isAccessible = true }
        val weight = dictGroupClass.getDeclaredMethod("getWeightForLocale", List::class.java, Float::class.java)
        weight.isAccessible = true
        fun weights(vararg confidences: Int): List<Float> {
            val groups = confidences.map { value ->
                constructor.newInstance(Locale.ENGLISH, null, emptyMap<String, ExpandableBinaryDictionary>(), null)
                    .also { confidence.setInt(it, value) }
            }
            return groups.map { weight.invoke(it, groups, 0.15f) as Float }
        }

        // a single language and the leading one keep the full weight
        assertEquals(listOf(1f), weights(0))
        assertEquals(listOf(1f, 1f - 0.15f), weights(2, 1))
        assertEquals(listOf(1f, 1f - 0.15f * 2), weights(1, 0))
        assertEquals(listOf(1f, 1f - 0.15f / 2), weights(21, 19))
        assertEquals(listOf(1f - 0.15f / 2, 1f, 1f - 0.15f * 2), weights(2, 17, 0))
        // when tied, only the first one does
        assertEquals(listOf(1f, 1f - 0.15f), weights(1, 1))
        assertEquals(listOf(1f, 1f - 0.15f * 2), weights(0, 0))
        assertEquals(listOf(1f, 1f - 0.15f / 2), weights(7, 7))
        assertEquals(listOf(1f - 0.15f, 1f, 1f - 0.15f / 2), weights(1, 2, 2))
    }

    @Test
    fun testCloseDict_MainDict() {
        val dictGroupClass = Class.forName("helium314.keyboard.latin.DictionaryGroup")
        val constructor = dictGroupClass.declaredConstructors.first { it.parameterCount == 4 }
        constructor.isAccessible = true

        val mockMainDict = mock(Dictionary::class.java)
        val instance = constructor.newInstance(Locale.ENGLISH, mockMainDict, emptyMap<String, ExpandableBinaryDictionary>(), null)

        val closeDictMethod = dictGroupClass.getDeclaredMethod("closeDict", String::class.java)
        closeDictMethod.isAccessible = true

        closeDictMethod.invoke(instance, Dictionary.TYPE_MAIN)

        verify(mockMainDict).close()
    }

    @Test
    fun testCloseDict_SubDict() {
        val dictGroupClass = Class.forName("helium314.keyboard.latin.DictionaryGroup")
        val constructor = dictGroupClass.declaredConstructors.first { it.parameterCount == 4 }
        constructor.isAccessible = true

        val mockSubDict = mock(ExpandableBinaryDictionary::class.java)
        val subDictsMap = mapOf(Dictionary.TYPE_USER_HISTORY to mockSubDict)

        val instance = constructor.newInstance(Locale.ENGLISH, null, subDictsMap, null)

        val closeDictMethod = dictGroupClass.getDeclaredMethod("closeDict", String::class.java)
        closeDictMethod.isAccessible = true

        val getSubDictMethod = dictGroupClass.getDeclaredMethod("getSubDict", String::class.java)
        getSubDictMethod.isAccessible = true

        assertEquals(mockSubDict, getSubDictMethod.invoke(instance, Dictionary.TYPE_USER_HISTORY))

        closeDictMethod.invoke(instance, Dictionary.TYPE_USER_HISTORY)

        verify(mockSubDict).close()
        assertNull(getSubDictMethod.invoke(instance, Dictionary.TYPE_USER_HISTORY))
    }

    @Test
    fun testCloseDict_MissingDict() {
        val dictGroupClass = Class.forName("helium314.keyboard.latin.DictionaryGroup")
        val constructor = dictGroupClass.declaredConstructors.first { it.parameterCount == 4 }
        constructor.isAccessible = true

        val instance = constructor.newInstance(Locale.ENGLISH, null, emptyMap<String, ExpandableBinaryDictionary>(), null)

        val closeDictMethod = dictGroupClass.getDeclaredMethod("closeDict", String::class.java)
        closeDictMethod.isAccessible = true

        // This should not throw any exceptions
        closeDictMethod.invoke(instance, "nonexistent_dict_type")
    }

    @Test
    fun testIsBlacklisted_BlankAndPunctuation() {
        val dictGroupClass = Class.forName("helium314.keyboard.latin.DictionaryGroup")
        val constructor = dictGroupClass.declaredConstructors.first { it.parameterCount == 4 }
        constructor.isAccessible = true

        val instance = constructor.newInstance(Locale.ENGLISH, null, emptyMap<String, ExpandableBinaryDictionary>(), null)
        val isBlacklistedMethod = dictGroupClass.getDeclaredMethod("isBlacklisted", String::class.java)
        isBlacklistedMethod.isAccessible = true

        assertFalse(isBlacklistedMethod.invoke(instance, "") as Boolean)
        assertFalse(isBlacklistedMethod.invoke(instance, "   ") as Boolean)
        assertFalse(isBlacklistedMethod.invoke(instance, ":") as Boolean)
    }

    @Test
    fun testIsBlacklisted_ExactAndRegexMatching() {
        val dictGroupClass = Class.forName("helium314.keyboard.latin.DictionaryGroup")
        val constructor = dictGroupClass.declaredConstructors.first { it.parameterCount == 4 }
        constructor.isAccessible = true

        val instance = constructor.newInstance(Locale.ENGLISH, null, emptyMap<String, ExpandableBinaryDictionary>(), null)
        val addToBlacklistMethod = dictGroupClass.getDeclaredMethod("addToBlacklist", String::class.java)
        val isBlacklistedMethod = dictGroupClass.getDeclaredMethod("isBlacklisted", String::class.java)
        addToBlacklistMethod.isAccessible = true
        isBlacklistedMethod.isAccessible = true

        addToBlacklistMethod.invoke(instance, "spam")
        addToBlacklistMethod.invoke(instance, "c++")
        addToBlacklistMethod.invoke(instance, ".*bad.*")

        assertTrue(isBlacklistedMethod.invoke(instance, "spam") as Boolean)
        assertTrue(isBlacklistedMethod.invoke(instance, "SPAM") as Boolean)
        assertFalse(isBlacklistedMethod.invoke(instance, "spammer") as Boolean)

        assertTrue(isBlacklistedMethod.invoke(instance, "c++") as Boolean)
        assertFalse(isBlacklistedMethod.invoke(instance, "c") as Boolean)

        assertTrue(isBlacklistedMethod.invoke(instance, "badword") as Boolean)
        assertTrue(isBlacklistedMethod.invoke(instance, "superbad") as Boolean)
        assertFalse(isBlacklistedMethod.invoke(instance, "goodword") as Boolean)
    }

    @Test
    fun testRemoveWord_MainDictWordIsOnlyHiddenFromPredictions() {
        val dictGroupClass = Class.forName("helium314.keyboard.latin.DictionaryGroup")
        val constructor = dictGroupClass.declaredConstructors.first { it.parameterCount == 4 }
        constructor.isAccessible = true

        // The main dictionary only has the capitalized form, like "I'm" in English (#861), and lowercase "of".
        val mockMainDict = mock(Dictionary::class.java)
        `when`(mockMainDict.isValidWord("I'm")).thenReturn(true)
        `when`(mockMainDict.isValidWord("of")).thenReturn(true)
        val instance = constructor.newInstance(Locale.ENGLISH, mockMainDict, emptyMap<String, ExpandableBinaryDictionary>(), null)
        val isMainDictWordMethod = dictGroupClass.getDeclaredMethod("isMainDictWord", String::class.java)
        val isLowercaseFormMethod = dictGroupClass.getDeclaredMethod("isLowercaseFormMainDictWord", String::class.java)
        val removeWordMethod = dictGroupClass.getDeclaredMethod("removeWord", String::class.java, Boolean::class.javaPrimitiveType)
        val isBlacklistedMethod = dictGroupClass.getDeclaredMethod("isBlacklisted", String::class.java)
        listOf(isMainDictWordMethod, isLowercaseFormMethod, removeWordMethod, isBlacklistedMethod).forEach { it.isAccessible = true }

        for (word in listOf("I'm", "I,m", "Of")) {
            removeWordMethod.invoke(instance, word, !(isLowercaseFormMethod.invoke(instance, word) as Boolean))
        }

        // "I'm" is blocked, but as a main dictionary word the facilitator only hides it from predictions
        assertTrue(isBlacklistedMethod.invoke(instance, "I'm") as Boolean)
        assertTrue(isMainDictWordMethod.invoke(instance, "i'm") as Boolean)
        assertTrue(isBlacklistedMethod.invoke(instance, "I,m") as Boolean)
        assertFalse(isMainDictWordMethod.invoke(instance, "I,m") as Boolean)
        // removing "Of" must not block the valid lowercase "of" (blocking ignores case)
        assertFalse(isBlacklistedMethod.invoke(instance, "of") as Boolean)
    }

    @Test
    fun testRemoveWord_SpecialCharactersAreNotReadAsRegex() {
        val dictGroupClass = Class.forName("helium314.keyboard.latin.DictionaryGroup")
        val constructor = dictGroupClass.declaredConstructors.first { it.parameterCount == 4 }
        constructor.isAccessible = true
        val instance = constructor.newInstance(Locale.ENGLISH, null, emptyMap<String, ExpandableBinaryDictionary>(), null)
        val removeWord = dictGroupClass.getDeclaredMethod("removeWord", String::class.java, Boolean::class.javaPrimitiveType)
        val removeFromBlacklist = dictGroupClass.getDeclaredMethod("removeFromBlacklist", String::class.java)
        val isBlacklisted = dictGroupClass.getDeclaredMethod("isBlacklisted", String::class.java)
        listOf(removeWord, removeFromBlacklist, isBlacklisted).forEach { it.isAccessible = true }
        fun blocked(word: String) = isBlacklisted.invoke(instance, word) as Boolean

        val words = listOf("US$", "(c)", "a.*", "x|y")
        words.forEach { removeWord.invoke(instance, it, true) }
        words.forEach { assertTrue(it, blocked(it)) }
        listOf("us", "c", "abc", "x", "y").forEach { assertFalse(it, blocked(it)) }

        words.forEach { removeFromBlacklist.invoke(instance, it) }
        words.forEach { assertFalse(it, blocked(it)) }
    }

    /** Learns [word] and returns what is stored as word to isValid, or null if nothing is. */
    private fun learn(mainFrequencies: Map<String, Int>, word: String, ngramContext: NgramContext): Pair<String, Boolean>? {
        val dictGroupClass = Class.forName("helium314.keyboard.latin.DictionaryGroup")
        val constructor = dictGroupClass.declaredConstructors.first { it.parameterCount == 4 }
        constructor.isAccessible = true
        val mainDict = mock(Dictionary::class.java) { call ->
            when (call.method.name) {
                "getFrequency" -> mainFrequencies[call.arguments[0]] ?: Dictionary.NOT_A_PROBABILITY
                "isValidWord", "isInDictionary" -> (mainFrequencies[call.arguments[0]] ?: -1) >= 0
                else -> RETURNS_DEFAULTS.answer(call)
            }
        }
        var learned: Pair<String, Boolean>? = null
        val history = mock(ExpandableBinaryDictionary::class.java) { call ->
            if (call.method.name == "updateEntriesForWord") learned = call.arguments[1] as String to call.arguments[2] as Boolean
            RETURNS_DEFAULTS.answer(call)
        }
        val group = constructor.newInstance(Locale.ENGLISH, mainDict, mapOf(Dictionary.TYPE_USER_HISTORY to history), null)
        val method = DictionaryFacilitatorImpl::class.java.declaredMethods.first { it.name == "addWordToUserHistory" && it.parameterCount == 6 }
        method.isAccessible = true
        method.invoke(DictionaryFacilitatorImpl(), group, ngramContext, word, false, 1, true)
        return learned
    }

    @Test
    fun testLearnedWordHasTheValidityOfTheStoredForm() {
        val start = NgramContext.BEGINNING_OF_SENTENCE
        val middle = NgramContext(NgramContext.WordInfo("and"))
        assertEquals("ok" to true, learn(mapOf("ok" to 150), "Ok", start))
        assertEquals("ok" to true, learn(mapOf("ok" to 150), "Ok", middle))
        assertEquals("zxyz" to false, learn(emptyMap(), "Zxyz", start))
        assertEquals("Paris" to true, learn(mapOf("Paris" to 150), "Paris", start))
        // frequency 0 is an offensive word
        assertNull(learn(mapOf("bad" to 0), "Bad", start))
    }
}
