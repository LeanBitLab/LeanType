// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import helium314.keyboard.latin.utils.downloadFile
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CancellationException
import kotlin.concurrent.thread
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DownloadFileTest {
    private val target = File.createTempFile("download", ".zip").apply { deleteOnExit() }

    /** Downloads 100 KB on a thread of its own, as the app does. Returns the result and that thread. */
    private fun download(onProgress: (Float) -> Unit): Pair<Boolean, Thread> =
        ServerSocket(0, 1, InetAddress.getLoopbackAddress()).use { server ->
            thread {
                runCatching {
                    server.accept().use {
                        val request = it.getInputStream().bufferedReader()
                        while (!request.readLine().isNullOrEmpty()) Unit
                        it.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 100000\r\nConnection: close\r\n\r\n".toByteArray())
                        it.getOutputStream().write(ByteArray(100000))
                    }
                }
            }
            var result = false
            val downloader = thread { result = downloadFile("http://127.0.0.1:${server.localPort}/a.zip", target, onProgress) }
            downloader.join(20000)
            result to downloader
        }

    @Test fun `progress is reported on the downloading thread`() {
        val threads = mutableSetOf<Thread>()
        val (success, downloader) = download { threads.add(Thread.currentThread()) }
        assertTrue(success)
        assertEquals(setOf(downloader), threads)
        assertEquals(100000, target.length())
    }

    @Test fun `throwing from the progress stops the download and deletes the file`() {
        val (success, _) = download { throw CancellationException() }
        assertFalse(success)
        assertFalse(target.exists())
    }
}
