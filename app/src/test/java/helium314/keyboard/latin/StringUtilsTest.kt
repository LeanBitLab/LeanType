// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.ShadowInputMethodManager2
import helium314.keyboard.latin.common.StringUtils
import helium314.keyboard.latin.common.codePointAt
import helium314.keyboard.latin.common.codePointBefore
import helium314.keyboard.latin.common.endsWithWordCodepoint
import helium314.keyboard.latin.common.getFullEmojiAtEnd
import helium314.keyboard.latin.common.getTouchedWordRange
import helium314.keyboard.latin.common.isEmoji
import helium314.keyboard.latin.common.nonWordCodePointAndNoSpaceBeforeCursor
import helium314.keyboard.latin.common.moveByCharacters
import helium314.keyboard.latin.common.splitOnWhitespace
import helium314.keyboard.latin.common.startOfLastCharacter
import helium314.keyboard.latin.settings.SpacingAndPunctuations
import helium314.keyboard.latin.utils.ScriptUtils
import helium314.keyboard.latin.utils.TextRange
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

// todo: actually this test could/should be significantly expanded...
@RunWith(RobolectricTestRunner::class)
@Config(shadows = [
    ShadowInputMethodManager2::class,
])
class StringUtilsTest {
    @Test fun `backspace deletes a whole emoji but only one part of a syllable`() {
        fun left(text: String) = text.substring(0, startOfLastCharacter(text, text.length))
        assertEquals("a", left("a\uD83D\uDE00"))
        assertEquals("a", left("a👨‍👩‍👧"))
        assertEquals("a", left("ab"))
        assertEquals("क", left("कि"))
        assertEquals("", left("a"))
        assertEquals(0, startOfLastCharacter("abc", 0))
    }

    @Test fun `the cursor moves over whole characters`() {
        val text = "a👨‍👩‍👧b\uD83D\uDE00"
        val family = text.indexOf('b')
        assertEquals(1, moveByCharacters(text, family, -1))
        assertEquals(0, moveByCharacters(text, family, -2))
        assertEquals(0, moveByCharacters(text, family, -20))
        assertEquals(text.length, moveByCharacters(text, family, 2))
        assertEquals(text.length, moveByCharacters(text, text.length, 1))
        assertEquals(family + 1, moveByCharacters(text, text.length, -1))
        assertEquals(family, moveByCharacters(text, family, 0))
        assertEquals(0, moveByCharacters("", 0, -1))
    }

    @Test fun `not inside double quotes without quotes`() {
        assert(!StringUtils.isInsideDoubleQuoteOrAfterDigit("hello yes"))
    }

    @Test fun `inside double quotes after opening a quote`() {
        assert(StringUtils.isInsideDoubleQuoteOrAfterDigit("hello \"yes"))
    }

    @Test fun `inside double quotes with quote at start`() {
        assert(StringUtils.isInsideDoubleQuoteOrAfterDigit("\"hello yes"))
    }

    // maybe this is not that bad, should be correct after entering next text
    @Test fun `not inside double quotes directly after closing quote`() {
        assert(!StringUtils.isInsideDoubleQuoteOrAfterDigit("hello \"yes\""))
    }

    @Test fun `not inside double quotes after closing quote`() {
        assert(!StringUtils.isInsideDoubleQuoteOrAfterDigit("hello \"yes\" "))
    }

    @Test fun `not inside double quotes after closing quote followed by comma`() {
        assert(!StringUtils.isInsideDoubleQuoteOrAfterDigit("hello \"yes\", "))
    }

    @Test fun `inside double quotes after opening another quote`() {
        assert(StringUtils.isInsideDoubleQuoteOrAfterDigit("hello \"yes\" \"h"))
    }

    @Test fun `inside double quotes after opening another quote with closing quote followed by comma`() {
        assert(StringUtils.isInsideDoubleQuoteOrAfterDigit("hello \"yes\", \"h"))
    }

    @Test fun `non-word codepoints and no space`() {
        val sp = SpacingAndPunctuations(ApplicationProvider.getApplicationContext<App>().resources, false)
        assert(!nonWordCodePointAndNoSpaceBeforeCursor("this is", sp))
        assert(!nonWordCodePointAndNoSpaceBeforeCursor("this ", sp))
        assert(!nonWordCodePointAndNoSpaceBeforeCursor("th.is ", sp))
        assert(nonWordCodePointAndNoSpaceBeforeCursor("th.is", sp))
    }

    @Test fun `is word-like at end`() {
        val sp = SpacingAndPunctuations(ApplicationProvider.getApplicationContext<App>().resources, false)
        assert(!endsWithWordCodepoint("", sp))
        assert(endsWithWordCodepoint("don'", sp))
        assert(!endsWithWordCodepoint("hello!", sp))
        assert(!endsWithWordCodepoint("when ", sp))
        assert(!endsWithWordCodepoint("3-", sp))
        assert(!endsWithWordCodepoint("5'", sp))
        assert(!endsWithWordCodepoint("1", sp))
        assert(endsWithWordCodepoint("a-", sp))
        assert(!endsWithWordCodepoint("--", sp))
        assert(!endsWithWordCodepoint("\uD83D\uDE42", sp))
    }

    @Test fun `get touched text range`() {
        val sp = SpacingAndPunctuations(ApplicationProvider.getApplicationContext<App>().resources, false)
        val spUrl = SpacingAndPunctuations(ApplicationProvider.getApplicationContext<App>().resources, true)
        val script = ScriptUtils.SCRIPT_LATIN
        checkTextRange("blabla this is v", "ery good", sp, script, 15, 19)
        checkTextRange(".hel", "lo...", sp, script, 1, 6)
        checkTextRange("(hi", ")", sp, script, 1, 3)
        checkTextRange("", "word", sp, script, 0, 4)

        checkTextRange("mail: blorb@", "florb.com or", sp, script, 12, 17)
        checkTextRange("mail: blorb@", "florb.com or", spUrl, script, 6, 21)
        checkTextRange("mail: blor", "b@florb.com or", sp, script, 6, 11)
        checkTextRange("mail: blor", "b@florb.com or", spUrl, script, 6, 21)
        checkTextRange("mail: blorb@f", "lorb.com or", sp, script, 12, 17)
        checkTextRange("mail: blorb@f", "lorb.com or", spUrl, script, 6, 21)

        checkTextRange("http://exam", "ple.com", sp, script, 7, 14)
        checkTextRange("http://exam", "ple.com", spUrl, script, 7, 18)
        checkTextRange("http://example.", "com", sp, script, 15, 18)
        checkTextRange("http://example.", "com", spUrl, script, 7, 18)
        checkTextRange("htt", "p://example.com", sp, script, 0, 4)
        checkTextRange("htt", "p://example.com", spUrl, script, 0, 18)
        checkTextRange("http:/", "/example.com", sp, script, 6, 6)
        checkTextRange("http:/", "/example.com", spUrl, script, 0, 18)

        checkTextRange("..", ".", spUrl, script, 2, 2)
        checkTextRange("...", "", spUrl, script, 3, 3)

        // todo: these are bad cases of url detection
        //  also: sometimesWordConnectors are for URL and should be named accordingly
        checkTextRange("@@@", "@@@", spUrl, script, 0, 6)
        checkTextRange("a...", "", spUrl, script, 0, 4)
        checkTextRange("@@@", "", spUrl, script, 0, 3)
    }

    @Test fun `touched text range includes a single digit between letters`() {
        val sp = SpacingAndPunctuations(ApplicationProvider.getApplicationContext<App>().resources, false)
        val script = ScriptUtils.SCRIPT_LATIN
        checkTextRange("a de", "fa8ot b", sp, script, 2, 9)
        checkTextRange("a defa", "8ot b", sp, script, 2, 9) // the letters are on both sides of the cursor
        checkTextRange("a defa8", "ot b", sp, script, 2, 9)
        checkTextRange("a defa8o", "t b", sp, script, 2, 9)
        checkTextRange("10a", "m", sp, script, 2, 4)
        checkTextRange("m", "p3", sp, script, 0, 2)
        checkTextRange("defa1", "2ot", sp, script, 5, 5)
        checkTextRange("de", "fa12ot", sp, script, 0, 4)
        checkTextRange("8", "", sp, script, 1, 1)
        checkTextRange("ab8", "\u0448 x", sp, script, 3, 3) // a letter of another script
    }

    @Test fun detectEmojisAtEnd() {
        assertEquals("🎄", getFullEmojiAtEnd("🎄"))
        assertEquals("🎄🏼", getFullEmojiAtEnd("🎄🏼"))
        assertEquals("", getFullEmojiAtEnd("🏼"))
        assertEquals("", getFullEmojiAtEnd("a🏼"))
        assertEquals("🖐️", getFullEmojiAtEnd("🖐️"))
        assertEquals("🖐🏾", getFullEmojiAtEnd("🖐🏾"))
        assertEquals("1\uFE0F⃣", getFullEmojiAtEnd("1\uFE0F⃣")) // 1️⃣
        assertEquals("©\uFE0F", getFullEmojiAtEnd("©\uFE0F")) // ©️
        assertEquals("\uD83C\uDFF4\u200D☠️", getFullEmojiAtEnd("ok \uD83C\uDFF4\u200D☠️"))
        assertEquals("\uD83C\uDFF3️\u200D\uD83C\uDF08", getFullEmojiAtEnd("\uD83C\uDFF3️\u200D\uD83C\uDF08"))
        assertEquals("\uD83C\uDFF3️\u200D\uD83C\uDF08", getFullEmojiAtEnd("\uD83C\uDFF4\u200D☠️\uD83C\uDFF3️\u200D\uD83C\uDF08"))
        assertEquals("\uD83D\uDD75\uD83C\uDFFC", getFullEmojiAtEnd(" 🕵🏼"))
        assertEquals("\uD83D\uDD75\uD83C\uDFFC", getFullEmojiAtEnd("🕵🏼"))
    }

    @Test fun emojiAtEndIsNotWholeTextForSymbolRuns() {
        // everything before the cursor "might be emoji", but these are letters and symbols: delete only the last one
        assertEquals("ⓩ", getFullEmojiAtEnd("ⒶⒷⒸⓩ"))
        assertEquals("ⓩ", getFullEmojiAtEnd("name: ⒶⒷⒸⓩ"))
        assertEquals("\uD83C\uDD29", getFullEmojiAtEnd("\uD83C\uDD10\uD83C\uDD11\uD83C\uDD29")) // parenthesized capital letters
        assertEquals("→", getFullEmojiAtEnd("→→→"))
        assertEquals("∑", getFullEmojiAtEnd("∑∑∑"))
    }

    @Test fun isEmojiDetectsAllAvailableEmojis() {
        val ctx = ApplicationProvider.getApplicationContext<App>()
        val allEmojis = ctx.assets.list("emoji")!!.flatMap {
            if (it == "minApi.txt" || it == "EMOTICONS.txt" || it == "UNICODE_SYMBOLS.txt") return@flatMap emptyList()
            ctx.assets.open("emoji/$it").reader().readLines()
        }.flatMap { it.splitOnWhitespace() }

        val brokenDetectionAtStart = listOf("〰️", "〽️", "©️", "®️", "#️⃣", "*️⃣", "0️⃣", "1️⃣", "2️⃣", "3️⃣", "4️⃣", "5️⃣", "6️⃣", "7️⃣", "8️⃣", "9️⃣", "㊗️", "㊙️")
        allEmojis.forEach {
            assert(StringUtils.mightBeEmoji(it.codePointBefore(it.length)))
            if (it !in brokenDetectionAtStart)
                assert(StringUtils.mightBeEmoji(it.codePointAt(0)))
        }
    }

    @Test fun `touched text range with unknown script selects words of any script`() {
        val sp = SpacingAndPunctuations(ApplicationProvider.getApplicationContext<App>().resources, false)
        val any = ScriptUtils.SCRIPT_UNKNOWN
        checkTextRange("Машина ca", "r", sp, any, 7, 10)
        checkTextRange("Маш", "ина car", sp, any, 0, 6)
        checkTextRange("car Маш", "ина", sp, any, 4, 10)
        checkTextRange("Машина, ca", "r.", sp, any, 8, 11) // separators still end the word
        checkTextRange("ab", "c123 x", sp, any, 0, 6) // digits belong to the word
        checkTextRange("wor", "d\uD83D\uDE00 x", sp, any, 0, 6) // an attached emoji (2 chars) is included too
        checkTextRange("", "", sp, any, 0, 0)
        checkTextRange("Машина ", " car", sp, any, 7, 7) // between spaces: nothing to select
        // a specific script still stops at other scripts
        checkTextRange("Машина ca", "r", sp, ScriptUtils.SCRIPT_LATIN, 7, 10)
        checkTextRange("Маш", "ина car", sp, ScriptUtils.SCRIPT_LATIN, 3, 3)
    }

    // todo: add tests for emoji detection?
    //  could help towards fully fixing https://github.com/Helium314/HeliBoard/issues/22
    //  though this might be tricky, as some emojis will show as one on new Android versions, and
    //  as two on older versions (also may differ by app)

    private fun checkTextRange(before: String, after: String, sp: SpacingAndPunctuations, script: String, wordStart: Int, wordEnd: Int) {
        val got = getTouchedWordRange(before, after, script, sp)
        val wanted = TextRange(before + after, wordStart, wordEnd, before.length, false)
        assertEquals(wanted, got)
    }
}
