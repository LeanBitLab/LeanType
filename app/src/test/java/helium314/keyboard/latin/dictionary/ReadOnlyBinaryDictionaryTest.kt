// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.dictionary

import com.android.inputmethod.latin.BinaryDictionary
import org.junit.Assert.assertEquals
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

    /** What the native code returns: null if it can only read word by word. */
    private var firstBatch: IntArray? = null
    private val laterBatches = ArrayDeque<IntArray>()
    private val singleWords = listOf("one" to 1, "hidden" to -1, "two" to 2)

    // the constructor needs the native library, so the real methods run on a mock with these fields set
    private val dictionary = mock(ReadOnlyBinaryDictionary::class.java, CALLS_REAL_METHODS).also {
        val binaryDictionary = mock(BinaryDictionary::class.java) { call ->
            when (call.method.name) {
                "close" -> closed.countDown()
                "isValidDictionary" -> true
                "getNextWords" -> {
                    val batch = if (call.getArgument(0)) firstBatch else laterBatches.removeFirstOrNull() ?: intArrayOf()
                    batch?.copyInto(call.getArgument(1))
                    batch?.size ?: -1
                }
                "getNextWordAndFrequency" -> {
                    val token = call.getArgument<Int>(0)
                    val (word, frequency) = singleWords[token]
                    BinaryDictionary.GetNextWordAndFrequencyResult(
                        BinaryDictionary.WordAndFrequency(word, frequency), (token + 1) % singleWords.size)
                }
                else -> null
            }
        }
        for ((name, value) in listOf("mLock" to lock, "mIterationLock" to Any(), "mBinaryDictionary" to binaryDictionary)) {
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

    private fun batch(vararg words: Pair<String, Int>) = words.flatMap { (word, frequency) ->
        val codePoints = word.codePoints().toArray().toList()
        listOf(frequency, codePoints.size) + codePoints
    }.toIntArray()

    private fun readWords() = mutableListOf<Pair<String, Int>>().also { read ->
        dictionary.forEachWord { word, frequency -> read.add(word to frequency) }
    }

    @Test
    fun readsAllBatchesInOrder() {
        firstBatch = batch("știință" to 120, "offensive" to 0)
        laterBatches += batch("a" to 5, "😀b" to 255)
        assertEquals(listOf("știință" to 120, "offensive" to 0, "a" to 5, "😀b" to 255), readWords())
    }

    @Test
    fun readsWordByWordWhenBatchesAreNotSupported() {
        assertEquals(listOf("one" to 1, "two" to 2), readWords())
        assertEquals(mapOf("one" to 1, "two" to 2), dictionary.getAllWordsWithFrequency())
    }

    @Test
    fun closingWhileReadingDoesNotWaitForTheReader() {
        firstBatch = batch("one" to 1)
        laterBatches += batch("two" to 2)
        val read = mutableListOf<String>()
        dictionary.forEachWord { word, _ ->
            thread { dictionary.close() }
            assertTrue(closed.await(5, TimeUnit.SECONDS))
            read.add(word)
        }
        assertEquals(listOf("one"), read)
    }
}
