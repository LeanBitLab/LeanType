package helium314.keyboard.latin

import helium314.keyboard.event.Event
import helium314.keyboard.keyboard.SwipeTypingProximity
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.CoordinateUtils
import helium314.keyboard.latin.common.InputPointers
import helium314.keyboard.latin.common.NativeSuggestOptions
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.define.DecoderSpecificConstants.DICTIONARY_MAX_WORD_LENGTH
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WordComposerTest {

    @Test
    @Throws(Exception::class)
    fun testSetCursorPositionWithinWord() {
        val wordComposer = WordComposer()

        // Initial state
        val cursorPositionField = WordComposer::class.java.getDeclaredField("mCursorPositionWithinWord")
        cursorPositionField.isAccessible = true
        assertEquals(0, cursorPositionField.getInt(wordComposer))

        // Set to a new value
        wordComposer.setCursorPositionWithinWord(5)

        // Verify state is updated via reflection
        assertEquals(5, cursorPositionField.getInt(wordComposer))

        // Test behavioral effects
        wordComposer.reset()

        // Create a composing word of size 3
        val codePoints = intArrayOf('a'.code, 'b'.code, 'c'.code)
        val coordinates = CoordinateUtils.newCoordinateArray(3, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE)
        wordComposer.setComposingWord(codePoints, coordinates)

        assertTrue(wordComposer.isComposingWord())
        assertEquals(3, wordComposer.size())

        // Set cursor to front (0)
        wordComposer.setCursorPositionWithinWord(0)
        assertTrue(wordComposer.isCursorInFrontOfComposingWord())
        assertTrue(wordComposer.isCursorFrontOrMiddleOfComposingWord())

        // Set cursor to middle (1)
        wordComposer.setCursorPositionWithinWord(1)
        assertFalse(wordComposer.isCursorInFrontOfComposingWord())
        assertTrue(wordComposer.isCursorFrontOrMiddleOfComposingWord())

        // Set cursor to end (3)
        wordComposer.setCursorPositionWithinWord(3)
        assertFalse(wordComposer.isCursorInFrontOfComposingWord())
        assertFalse(wordComposer.isCursorFrontOrMiddleOfComposingWord())

        // Test error condition for invalid cursor position
        val originalDebugState = DebugFlags.DEBUG_ENABLED
        try {
            DebugFlags.DEBUG_ENABLED = true
            // Set an out-of-bounds cursor position (4 > size 3)
            wordComposer.setCursorPositionWithinWord(4)
            try {
                wordComposer.isCursorFrontOrMiddleOfComposingWord()
                fail("Should throw RuntimeException for invalid cursor position when DEBUG_ENABLED is true")
            } catch (e: RuntimeException) {
                // Expected exception
                assertTrue(e.message!!.contains("Wrong cursor position"))
            }
        } finally {
            DebugFlags.DEBUG_ENABLED = originalDebugState
        }
    }

    @Test
    fun deletedDigitsAndCapitalsDoNotCount() {
        val wordComposer = WordComposer()
        fun type(text: String) = text.forEach {
            wordComposer.applyProcessedEvent(wordComposer.processEvent(Event.createEventForCodePointFromUnknownSource(it.code)))
        }
        fun delete(count: Int) = repeat(count) {
            val event = Event.createSoftwareKeypressEvent(Event.NOT_A_CODE_POINT, KeyCode.DELETE, 0,
                Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
            wordComposer.applyProcessedEvent(wordComposer.processEvent(event))
        }
        type("typ8")
        assertTrue(wordComposer.hasDigits())
        delete(1)
        assertFalse(wordComposer.hasDigits())
        type("AB")
        assertTrue(wordComposer.isMostlyCaps())
        delete(2)
        type("ing")
        assertFalse(wordComposer.isMostlyCaps())
        assertFalse(wordComposer.isAllUpperCase())
        delete(6)
        type("AB")
        assertTrue(wordComposer.isAllUpperCase())
        wordComposer.replaceLastCodePoint('c'.code)
        assertEquals("Ac", wordComposer.typedWord)
        assertFalse(wordComposer.isMostlyCaps())
    }

    @Test fun directionalEvidenceFollowsEditsAndSnapshots() {
        val composer = WordComposer()
        fun send(event: Event) = composer.applyProcessedEvent(composer.processEvent(event))
        val row = intArrayOf('p'.code, 'y'.code).copyOf(SwipeTypingProximity.STRIDE)
        send(Event.createSoftwareKeypressEvent('p'.code, 0, 10, 20, false, row))
        val snapshot = composer.getComposedDataSnapshot()
        send(Event.createSoftwareKeypressEvent(Event.NOT_A_CODE_POINT, KeyCode.DELETE, 0, -1, -1, false))
        send(Event.createEventForCodePointFromUnknownSource('a'.code))
        assertTrue(snapshot.directions!!.contentEquals(row))
        assertEquals(null, composer.getComposedDataSnapshot().directions)
        send(Event.createSoftwareKeypressEvent('p'.code, 0, 10, 20, false, row))
        composer.replaceLastCodePoint('x'.code)
        assertEquals(null, composer.getComposedDataSnapshot().directions)
        composer.reset()
        assertEquals(null, composer.getComposedDataSnapshot().directions)
    }

    @Test fun changesOfGeometryOrMappingDropIncompatibleRows() {
        val composer = WordComposer()
        fun flick(code: Int, stamp: Int, emitted: Int = code) {
            val row = IntArray(SwipeTypingProximity.STRIDE)
            row[0] = Character.toLowerCase(code)
            row[1] = 'z'.code
            row[row.lastIndex] = stamp
            val event = Event.createSoftwareKeypressEvent(emitted, 0, 10, 20, false, row)
            composer.applyProcessedEvent(composer.processEvent(event))
        }
        flick(0x10400, 20)
        val version = composer.directionVersion
        assertEquals(null, composer.getComposedDataSnapshot(21).directions)
        assertEquals(20, composer.getComposedDataSnapshot(20).directions!!.last())
        flick('ш'.code, 21)
        val rows = composer.getComposedDataSnapshot().directions!!
        assertEquals(2 * SwipeTypingProximity.STRIDE, rows.size)
        assertTrue(rows.take(SwipeTypingProximity.STRIDE).all { it == 0 })
        assertEquals(21, rows.last())
        assertTrue(version < composer.directionVersion)
        composer.setCursorPositionWithinWord(1)
        assertFalse(composer.hasDirectionalInput())
        composer.reset()
        flick('a'.code, 22, 'b'.code)
        assertFalse(composer.hasDirectionalInput())
        flick('è'.code, 23)
        composer.restartCombining(null)
        assertFalse(composer.hasDirectionalInput())
    }

    @Test fun directionRowsFollowCodePointsThroughDeletionAndOverflow() {
        val composer = WordComposer()
        val row = intArrayOf('p'.code, 'y'.code).copyOf(SwipeTypingProximity.STRIDE)
        fun send(event: Event) = composer.applyProcessedEvent(composer.processEvent(event))
        fun flick() = send(Event.createSoftwareKeypressEvent('p'.code, 0, 10, 20, false, row))
        val delete = Event.createSoftwareKeypressEvent(Event.NOT_A_CODE_POINT, KeyCode.DELETE, 0, -1, -1, false)
        send(Event.createEventForCodePointFromUnknownSource(0x10400)) // one supplementary letter
        flick()
        val snapshot = composer.getComposedDataSnapshot()
        assertTrue(snapshot.directions!!.contentEquals(IntArray(row.size) + row))
        repeat(DICTIONARY_MAX_WORD_LENGTH - 2) { flick() }
        assertEquals(DICTIONARY_MAX_WORD_LENGTH * row.size, composer.getComposedDataSnapshot().directions!!.size)
        send(delete)
        send(Event.createEventForCodePointFromUnknownSource('x'.code))
        assertTrue(composer.getComposedDataSnapshot().directions!!.takeLast(row.size).all { it == 0 })
        flick()
        assertEquals(null, composer.getComposedDataSnapshot().directions)
        send(delete)
        assertEquals(null, composer.getComposedDataSnapshot().directions)
        assertTrue(snapshot.directions.contentEquals(IntArray(row.size) + row))
    }

    @Test fun resumedTextAndBatchInputDoNotReuseFlicks() {
        val composer = WordComposer()
        val flick = Event.createSoftwareKeypressEvent('p'.code, 0, 10, 20, false,
            intArrayOf('p'.code, 'y'.code).copyOf(SwipeTypingProximity.STRIDE))
        composer.applyProcessedEvent(flick)
        composer.setBatchInputPointers(InputPointers(8))
        composer.unsetBatchMode()
        assertEquals(null, composer.getComposedDataSnapshot().directions)
        composer.setComposingWord(intArrayOf('a'.code), CoordinateUtils.newCoordinateArray(1))
        composer.applyProcessedEvent(flick)
        assertEquals(null, composer.getComposedDataSnapshot().directions)
    }

    @Test fun ordinaryLookupsNeverReceiveAStaleDirectionalPrefix() {
        val options = NativeSuggestOptions()
        options.setWeightForLocale(0.75f)
        val ordinary = options.forTyping(null, 1).clone()
        val row = intArrayOf('p'.code, 'y'.code).copyOf(SwipeTypingProximity.STRIDE)
        val directional = options.forTyping(row, 1)
        assertTrue(directional.copyOf(ordinary.size).contentEquals(ordinary))
        assertTrue(directional.copyOfRange(ordinary.size, ordinary.size + row.size).contentEquals(row))
        assertTrue(options.forTyping(null, 1).contentEquals(ordinary))
        assertTrue(options.forTyping(row, 2).contentEquals(ordinary))
        assertTrue(options.forTyping(row, DICTIONARY_MAX_WORD_LENGTH + 1).contentEquals(ordinary))
    }
}
