// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.inputlogic

import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.SuggestedWords
import helium314.keyboard.latin.WordComposer
import helium314.keyboard.latin.common.InputPointers
import org.junit.runner.RunWith
import org.mockito.Mockito
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class InputLogicHandlerTest {
    /** The input styles decoded for a preview, and for the final result if the finger [lifts], while the thread was busy. */
    private fun decodedStyles(lifts: Boolean): List<Any?> {
        val inputLogic = Mockito.mock(InputLogic::class.java)
        Mockito.`when`(inputLogic.wordComposer).thenReturn(Mockito.mock(WordComposer::class.java))
        val handler = InputLogicHandler(Mockito.mock(LatinIME.UIHandler::class.java), inputLogic)
        val busy = CountDownLatch(1)
        val started = CountDownLatch(1)
        handler.getSuggestedWords { started.countDown(); busy.await() }
        assertTrue(started.await(5, TimeUnit.SECONDS))
        handler.onStartBatchInput()
        handler.onUpdateBatchInput(InputPointers(1), 1)
        if (lifts) handler.updateTailBatchInput(InputPointers(1), 1)
        busy.countDown()
        // the first message may still be running, the last one runs after all others
        val done = CountDownLatch(1)
        if (!lifts) Thread.sleep(200) // nothing may wait behind the preview while it starts
        handler.getSuggestedWords { done.countDown() }
        assertTrue(done.await(5, TimeUnit.SECONDS))
        return Mockito.mockingDetails(inputLogic).invocations.filter { it.method.name == "getSuggestedWords" }.map { it.arguments[0] }
    }

    @Test fun `a waiting preview is dropped once the finger is lifted`() =
        assertEquals(listOf<Any?>(SuggestedWords.INPUT_STYLE_TAIL_BATCH), decodedStyles(lifts = true))

    @Test fun `a waiting preview is decoded while the finger is down`() =
        assertEquals(listOf<Any?>(SuggestedWords.INPUT_STYLE_UPDATE_BATCH), decodedStyles(lifts = false))
}
