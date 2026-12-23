// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.App
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Settings
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class ProofreadHelperTest {
    private val context = ApplicationProvider.getApplicationContext<App>()
    private val results = mutableListOf<String>()

    /** starts a request that can't be interrupted, like a translation plugin, and returns how to finish it */
    private fun start(result: String): () -> Unit {
        val started = CountDownLatch(1)
        val finish = CountDownLatch(1)
        ProofreadHelper.performAsyncOperation(
            context, "text", R.string.translate_no_text, R.string.translate_error,
            apiCall = {
                started.countDown()
                finish.await(10, TimeUnit.SECONDS)
                Result.success(result)
            },
            onSuccess = { results.add(it) }, onError = { results.add("error $it") }, skipApiKeyCheck = true
        )
        assertTrue(started.await(10, TimeUnit.SECONDS))
        return {
            finish.countDown()
            Thread.sleep(300) // the result is posted by another thread
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test fun `a cancelled request does not deliver its result or end the next one`() {
        val finishFirst = start("first")
        ProofreadHelper.cancelCurrentOperation()
        val finishSecond = start("second")
        finishFirst()
        assertEquals(emptyList(), results)
        assertTrue(ProofreadHelper.isOperationInProgress)
        finishSecond()
        assertEquals(listOf("second"), results)
    }

    @Test fun `Gemini uses the token limit of the user and keeps its own without one`() {
        val service = ProofreadService(context)
        context.prefs().edit().remove(Settings.PREF_CLOUD_AI_MAX_TOKENS).commit()
        assertEquals(8192, service.getGeminiMaxTokens())
        context.prefs().edit().putInt(Settings.PREF_CLOUD_AI_MAX_TOKENS, 1024).commit()
        assertEquals(1024, service.getGeminiMaxTokens())
    }
}
