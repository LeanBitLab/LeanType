// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.handwriting

import android.os.Looper
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class HandwritingCanvasTest {
    private lateinit var canvas: HandwritingCanvas
    private val recognized = mutableListOf<List<FloatArray>>()

    @Before
    fun setUp() {
        canvas = HandwritingCanvas(ApplicationProvider.getApplicationContext())
        canvas.onRecognitionTriggered = { recognized.add(it) }
    }

    /** Sends an event with [fingers] as id to x (y is the same); [actionId] is the finger that went down or up. */
    private fun touch(action: Int, actionId: Int, vararg fingers: Pair<Int, Float>) {
        val properties = Array(fingers.size) { i -> MotionEvent.PointerProperties().apply { id = fingers[i].first } }
        val coords = Array(fingers.size) { i ->
            MotionEvent.PointerCoords().apply { x = fingers[i].second; y = fingers[i].second }
        }
        val index = fingers.indexOfFirst { it.first == actionId }
        val event = MotionEvent.obtain(0L, 0L, action or (index shl MotionEvent.ACTION_POINTER_INDEX_SHIFT),
            fingers.size, properties, coords, 0, 0, 1f, 1f, 0, 0, 0, 0)
        canvas.onTouchEvent(event)
        event.recycle()
    }

    private fun waitForRecognition() = shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)

    /** x of every point, per stroke */
    private fun strokes() = recognized.single().map { stroke -> stroke.toList().chunked(3).map { it[0] } }

    @Test
    fun strokeEndsWhenTheWritingFingerIsLifted() {
        touch(MotionEvent.ACTION_DOWN, 0, 0 to 10f)
        touch(MotionEvent.ACTION_POINTER_DOWN, 1, 0 to 10f, 1 to 500f)
        touch(MotionEvent.ACTION_MOVE, 0, 0 to 20f, 1 to 500f)
        touch(MotionEvent.ACTION_POINTER_UP, 0, 0 to 30f, 1 to 500f)
        touch(MotionEvent.ACTION_MOVE, 1, 1 to 510f)
        touch(MotionEvent.ACTION_UP, 1, 1 to 520f)
        waitForRecognition()
        assertEquals(listOf(listOf(10f, 20f, 30f)), strokes())
    }

    @Test
    fun liftingAnotherFingerDoesNotEndTheStroke() {
        touch(MotionEvent.ACTION_DOWN, 0, 0 to 10f)
        touch(MotionEvent.ACTION_POINTER_DOWN, 1, 0 to 10f, 1 to 500f)
        touch(MotionEvent.ACTION_POINTER_UP, 1, 0 to 10f, 1 to 500f)
        touch(MotionEvent.ACTION_MOVE, 0, 0 to 20f)
        touch(MotionEvent.ACTION_UP, 0, 0 to 30f)
        waitForRecognition()
        assertEquals(listOf(listOf(10f, 20f, 30f)), strokes())
    }

    @Test
    fun nextStrokeWorksWhileAnotherFingerRests() {
        touch(MotionEvent.ACTION_DOWN, 0, 0 to 10f)
        touch(MotionEvent.ACTION_POINTER_DOWN, 1, 0 to 10f, 1 to 500f)
        touch(MotionEvent.ACTION_POINTER_UP, 0, 0 to 20f, 1 to 500f)
        touch(MotionEvent.ACTION_POINTER_DOWN, 0, 0 to 30f, 1 to 500f)
        touch(MotionEvent.ACTION_POINTER_UP, 0, 0 to 40f, 1 to 500f)
        waitForRecognition()
        assertEquals(listOf(listOf(10f, 20f), listOf(30f, 40f)), strokes())
    }

    @Test
    fun cancelledStrokeIsDroppedAndTheFinishedOnesAreKept() {
        touch(MotionEvent.ACTION_DOWN, 0, 0 to 10f)
        touch(MotionEvent.ACTION_CANCEL, 0, 0 to 20f)
        waitForRecognition()
        assertEquals(0, recognized.size)

        touch(MotionEvent.ACTION_DOWN, 0, 0 to 10f)
        touch(MotionEvent.ACTION_UP, 0, 0 to 20f)
        touch(MotionEvent.ACTION_DOWN, 0, 0 to 30f)
        touch(MotionEvent.ACTION_CANCEL, 0, 0 to 40f)
        waitForRecognition()
        assertEquals(listOf(listOf(10f, 20f)), strokes())
    }
}
