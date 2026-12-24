// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.dictionary

import com.android.inputmethod.latin.BinaryDictionary
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.CALLS_REAL_METHODS
import org.mockito.Mockito.mock
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.thread

@RunWith(RobolectricTestRunner::class)
class ReadOnlyBinaryDictionaryTest {
    private val lock = ReentrantReadWriteLock()
    private val closed = CountDownLatch(1)

    // the constructor needs the native library, so the real methods run on a mock with these two fields set
    private val dictionary = mock(ReadOnlyBinaryDictionary::class.java, CALLS_REAL_METHODS).also {
        val binaryDictionary = mock(BinaryDictionary::class.java) { call ->
            if (call.method.name == "close") closed.countDown()
            null
        }
        for ((name, value) in listOf("mLock" to lock, "mBinaryDictionary" to binaryDictionary)) {
            ReadOnlyBinaryDictionary::class.java.getDeclaredField(name).apply { isAccessible = true }.set(it, value)
        }
    }

    private fun checkCloseWaits(interrupt: Boolean) {
        lock.readLock().lock() // a search is running
        val closer = thread { dictionary.close() }
        if (interrupt) closer.interrupt()
        assertFalse(closed.await(600, TimeUnit.MILLISECONDS))
        lock.readLock().unlock()
        assertTrue(closed.await(5, TimeUnit.SECONDS))
        closer.join()
    }

    @Test
    fun closeWaitsForARunningSearch() = checkCloseWaits(interrupt = false)

    @Test
    fun closeWaitsAlsoWhenInterrupted() = checkCloseWaits(interrupt = true)
}
