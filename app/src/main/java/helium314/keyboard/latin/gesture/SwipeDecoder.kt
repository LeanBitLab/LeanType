// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.gesture

import android.content.Context
import android.os.Build
import android.os.Process
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.latin.DictionaryFacilitator
import helium314.keyboard.latin.common.InputPointers
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.utils.Log
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.concurrent.thread

/** Built-in swipe typing (English, arm64), used when the user has not supplied a gesture library. */
object SwipeDecoder {
    private const val TAG = "SwipeDecoder"
    private const val MODEL = "swipe-model.bin"
    // name of the copy, change it together with the model asset
    private const val MODEL_FILE = "swipe-model-941272a7.bin"

    val available: Boolean by lazy {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Process.is64Bit()
            && Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a")
            && try {
                System.loadLibrary("jni_swipe")
                true
            } catch (e: UnsatisfiedLinkError) {
                Log.w(TAG, "no built-in swipe library", e)
                false
            }
    }

    /** The letter keys and the rectangle around them, the engine's coordinates are 0..1 of that rectangle. */
    private class Area(keyboard: Keyboard) {
        val keys = keyboard.sortedKeys.filter { it.code > 0 && Character.isLetter(it.code) }
        val left = keys.minOfOrNull { it.x } ?: 0
        val top = keys.minOfOrNull { it.y } ?: 0
        val width = (keys.maxOfOrNull { it.x + it.width } ?: 0) - left
        val height = (keys.maxOfOrNull { it.y + it.height } ?: 0) - top
        val labels = IntArray(keys.size) { Character.toLowerCase(keys[it].code) }
        val boxes = FloatArray(keys.size * 4) {
            val key = keys[it / 4]
            when (it % 4) {
                0 -> (key.x + key.width / 2f - left) / width
                1 -> (key.y + key.height / 2f - top) / height
                2 -> key.width / 2f / width
                else -> key.height / 2f / height
            }
        }
        val locale = keyboard.mId.locale
        val id = "$locale ${labels.contentToString()} ${boxes.contentToString()}"
    }

    private var handle = 0L
    private var loadedId: String? = null
    private var loadingId: String? = null
    private val checkedLocales = java.util.concurrent.ConcurrentHashMap.newKeySet<java.util.Locale>()

    /** Loads the engine for this keyboard in the background, unless it is loaded already. */
    @Synchronized
    fun prepare(context: Context, keyboard: Keyboard, facilitator: DictionaryFacilitator) {
        if (!available) return
        val area = Area(keyboard)
        // the model is trained on English
        if (area.locale.language != "en" || area.keys.isEmpty() || area.id == loadedId || area.id == loadingId) return
        loadingId = area.id
        val appContext = context.applicationContext
        thread(name = "swipe-load") {
            try {
                load(appContext, area, facilitator)
            } catch (e: Exception) {
                Log.e(TAG, "could not load the swipe engine", e)
            }
            synchronized(this) { if (loadingId == area.id) loadingId = null }
        }
    }

    // Reading the main dictionary word by word takes seconds, so its list is kept in a file: load from that,
    // then read the dictionary again once per process and rebuild if it changed. Learned and personal words are
    // few, read each time and never copied to disk.
    // shortcut: words learned after loading are missed until the layout or language changes, or the process restarts
    private fun load(context: Context, area: Area, facilitator: DictionaryFacilitator) {
        val personal = readWords(facilitator, Dictionary.TYPE_USER_HISTORY) + readWords(facilitator, Dictionary.TYPE_USER)
        val cache = File(context.noBackupFilesDir, "swipe-words-${area.locale}.tsv")
        val cached = if (cache.exists()) cache.readBytes() else null
        if (cached != null) publish(context, area, cached + personal)
        if (cached != null && area.locale in checkedLocales) return
        val start = System.currentTimeMillis()
        val main = readWords(facilitator, Dictionary.TYPE_MAIN)
        if (main.isEmpty()) return // dictionary not loaded yet, the next call tries again
        Log.i(TAG, "read ${main.size / 1024} KB of dictionary words in ${System.currentTimeMillis() - start} ms")
        checkedLocales.add(area.locale)
        if (cached.contentEquals(main)) return
        val partial = File(context.noBackupFilesDir, "${cache.name}.tmp")
        partial.writeBytes(main)
        check(partial.renameTo(cache)) { "could not save the swipe word list" }
        publish(context, area, main + personal)
    }

    private fun readWords(facilitator: DictionaryFacilitator, dictType: String): ByteArray {
        val words = ByteArrayOutputStream()
        facilitator.forEachWord(dictType) { word, frequency -> words.write("$word\t$frequency\n".toByteArray()) }
        return words.toByteArray()
    }

    private fun publish(context: Context, area: Area, words: ByteArray) {
        val start = System.currentTimeMillis()
        val model = File(context.noBackupFilesDir, MODEL_FILE)
        if (!model.exists()) {
            // the asset is compressed, so the native code reads a copy; renamed when complete
            val partial = File(context.noBackupFilesDir, "$MODEL_FILE.tmp")
            context.assets.open("swipe/$MODEL").use { input -> partial.outputStream().use { input.copyTo(it) } }
            check(partial.renameTo(model)) { "could not save the swipe model" }
        }
        val engine = nativeCreate(model.absolutePath.toByteArray(), area.labels, area.boxes, words)
        Log.i(TAG, "engine for ${area.locale} built in ${System.currentTimeMillis() - start} ms, ok=${engine != 0L}")
        if (engine == 0L) return
        synchronized(this) {
            if (handle != 0L) nativeDestroy(handle)
            handle = engine
            loadedId = area.id
        }
    }

    /** Words for a finished swipe, best first. Empty while the engine is still loading. */
    @Synchronized
    fun decode(pointers: InputPointers, keyboard: Keyboard, count: Int): List<String> {
        if (handle == 0L) return emptyList()
        val area = Area(keyboard)
        if (area.id != loadedId) return emptyList()
        val x = pointers.xCoordinates
        val y = pointers.yCoordinates
        val times = pointers.times
        val points = FloatArray(pointers.pointerSize * 3) {
            val i = it / 3
            when (it % 3) {
                0 -> (x[i] - area.left).toFloat() / area.width
                1 -> (y[i] - area.top).toFloat() / area.height
                else -> (times[i] - times[0]).toFloat()
            }
        }
        val start = System.nanoTime()
        val result = String(nativeDecode(handle, points, area.height.toFloat() / area.width, count))
        Log.i(TAG, "decoded ${pointers.pointerSize} points in ${(System.nanoTime() - start) / 1_000_000} ms")
        return result.split('\n').filter { it.isNotEmpty() }
    }

    private external fun nativeCreate(modelPath: ByteArray, labels: IntArray, boxes: FloatArray, words: ByteArray): Long
    private external fun nativeDecode(handle: Long, points: FloatArray, aspect: Float, count: Int): ByteArray
    private external fun nativeDestroy(handle: Long)
}
