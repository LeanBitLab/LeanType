// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.gesture

import android.content.Context
import android.os.Build
import android.os.Process
import android.os.UserManager
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.latin.DictionaryFacilitator
import helium314.keyboard.latin.common.InputPointers
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.dictionary.DictionaryFactory
import helium314.keyboard.latin.dictionary.WordConsumer
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Swipe typing (arm64), used when the user has not supplied a gesture library. The engine and its model come
 * from the swipe plugin APK, which the user downloads or imports.
 */
object SwipeDecoder {
    private const val TAG = "SwipeDecoder"
    const val PLUGIN_URL = "https://github.com/LeanBitLab/LeanType-Swipe-Plugin/releases/latest/download/swipe_plugin-arm64-v8a.apk"

    /** The device can run the plugin: 64-bit arm. */
    val available: Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Process.is64Bit() && Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a")

    /** The plugin's engine and its model file, or null if no plugin is installed or it does not load. */
    private fun backend(context: Context): Pair<ISwipeEngine, String>? {
        val engine = SwipePluginLoader.getEngine(context) ?: return null
        return SwipePluginLoader.modelPath(context)?.let { engine to it }
    }

    @Volatile
    private var pluginInstalled = false

    fun isInstalled(context: Context): Boolean =
        (available && SwipePluginLoader.isInstalled(context)).also { pluginInstalled = it }

    /** A supplied gesture library decodes swipes only while no plugin is installed: the plugin takes over from it. */
    fun libraryDecides(): Boolean = JniUtils.sHaveNativeGestureLib && !pluginInstalled

    // the network is trained on these, any other language is matched by the shape of the swipe alone
    private val trained = setOf("en", "fr", "de", "es")

    fun supports(context: Context, locale: Locale): Boolean = isInstalled(context)

    /** Takes over [file] as the swipe plugin if it loads, and deletes it otherwise. */
    @Synchronized
    fun installPlugin(context: Context, file: File): Boolean {
        release()
        val ok = SwipePluginLoader.install(context, file)
        pluginInstalled = ok || pluginInstalled
        if (!ok) file.delete()
        failedId = null
        return ok
    }

    @Synchronized
    fun uninstall(context: Context) {
        release()
        SwipePluginLoader.remove(context)
        pluginInstalled = false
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

    // one load at a time: a load reads the whole dictionary and holds a second engine while it builds
    private val loader by lazy { Executors.newSingleThreadExecutor { Thread(it, "swipe-load") } }
    // reading a dictionary takes seconds and gets its own thread, so it never delays a build from a saved list
    private val reader by lazy { Executors.newSingleThreadExecutor { Thread(it, "swipe-words") } }
    private var handle = 0L
    private var handleEngine: ISwipeEngine? = null // the engine that made [handle]
    private var loadedId: String? = null
    private var wantedId: String? = null // what the last request asked for, older loads are dropped
    private var pendingId: String? = null
    private var failedId: String? = null // not retried, a retry on every swipe would only burn battery
    private val checkedLocales = ConcurrentHashMap.newKeySet<Locale>()

    /** Loads the engine for this keyboard in the background, unless it is loaded already. */
    @Synchronized
    fun prepare(context: Context, keyboard: Keyboard, facilitator: DictionaryFacilitator) {
        if (!supports(context, keyboard.mId.locale)) return
        val area = Area(keyboard)
        if (area.keys.isEmpty() || area.width <= 0 || area.height <= 0) return
        wantedId = area.id
        if (area.id == loadedId || area.id == pendingId || area.id == failedId) return
        pendingId = area.id
        val appContext = context.applicationContext
        loader.run(area) { load(appContext, area, facilitator) }
        loader.execute { synchronized(this) { if (pendingId == area.id) pendingId = null } }
    }

    private fun ExecutorService.run(area: Area, task: () -> Unit) = execute {
        try {
            if (isWanted(area)) task()
        } catch (e: Exception) {
            Log.e(TAG, "could not load the swipe engine", e)
            synchronized(this@SwipeDecoder) { failedId = area.id }
        }
    }

    /** Frees the engine, the next [prepare] loads it again. */
    @Synchronized
    fun release() {
        if (handle != 0L) handleEngine?.destroy(handle)
        handle = 0L
        handleEngine = null
        loadedId = null
        wantedId = null
        pendingId = null
    }

    @Synchronized
    private fun isWanted(area: Area) = area.id == wantedId

    // Reading the main dictionary word by word takes seconds, so its list is kept in a file. The dictionary is read
    // again only when the app or a dictionary file is newer than that list. Learned and personal words are few,
    // read each time and never copied to disk.
    // shortcut: words learned or removed after loading are missed until the engine is loaded again
    private fun load(context: Context, area: Area, facilitator: DictionaryFacilitator) {
        val cache = wordsFile(context, area.locale)
        val cached = if (cache.exists()) cache.readBytes() else null
        if (cached != null) publish(context, area, cached + personalWords(facilitator, area.locale))
        if (cached != null && (area.locale in checkedLocales || cache.lastModified() > newestSource(context, area.locale))) return
        reader.run(area) { refresh(context, area, facilitator, cache) }
    }

    /** Brings the saved word list up to date, then has the engine built again if it is missing or outdated. */
    private fun refresh(context: Context, area: Area, facilitator: DictionaryFacilitator, cache: File) {
        val old = if (cache.exists()) cache.readBytes() else null
        var main = old
        // an earlier request may have read the dictionary while this one was waiting
        if (old == null || area.locale !in checkedLocales) {
            val start = System.currentTimeMillis()
            // null or empty: not loaded yet, or the language changed while reading. The next call tries again
            main = readWords(facilitator, area.locale, Dictionary.TYPE_MAIN)
            if (main == null || main.isEmpty()) return
            Log.i(TAG, "read ${main.size / 1024} KB of dictionary words in ${System.currentTimeMillis() - start} ms")
            save(area.locale, cache, old, main)
        }
        val words = main ?: return
        val changed = !old.contentEquals(words)
        // engines are built on one thread only
        loader.run(area) {
            if (changed || synchronized(this) { loadedId } != area.id)
                publish(context, area, words + personalWords(facilitator, area.locale))
        }
    }

    /** Saves the word lists of [locales] ahead of time, so a language swipes the first time it is switched to. */
    fun preload(context: Context, locales: List<Locale>, useEmojiDict: Boolean) {
        if (!isInstalled(context) || context.getSystemService(UserManager::class.java)?.isUserUnlocked != true) return
        val appContext = context.applicationContext
        locales.forEach { locale ->
            reader.execute {
                try {
                    val cache = wordsFile(appContext, locale)
                    if (cache.exists() && (locale in checkedLocales || cache.lastModified() > newestSource(appContext, locale)))
                        return@execute
                    val start = System.currentTimeMillis()
                    // a dictionary of its own, the facilitator only has those of the current language
                    val dictionary = DictionaryFactory.createMainDictionaryCollection(appContext, locale, useEmojiDict)
                    val words = try { lines { dictionary.forEachWord(it) } } finally { dictionary.close() }
                    if (words.isEmpty()) return@execute
                    Log.i(TAG, "preloaded $locale, ${words.size / 1024} KB in ${System.currentTimeMillis() - start} ms")
                    save(locale, cache, if (cache.exists()) cache.readBytes() else null, words)
                } catch (e: Exception) {
                    Log.e(TAG, "could not preload the swipe words of $locale", e)
                }
            }
        }
    }

    private fun wordsFile(context: Context, locale: Locale) = File(context.noBackupFilesDir, "swipe-words-$locale.tsv")

    /** Writes [words] to [cache] unless they are the [old] ones, on the reader thread only. */
    private fun save(locale: Locale, cache: File, old: ByteArray?, words: ByteArray) {
        checkedLocales.add(locale)
        if (old.contentEquals(words)) {
            cache.setLastModified(System.currentTimeMillis())
            return
        }
        val partial = File(cache.parentFile, "${cache.name}.tmp")
        partial.writeBytes(words)
        check(partial.renameTo(cache)) { "could not save the swipe word list" }
    }

    private fun personalWords(facilitator: DictionaryFacilitator, locale: Locale) =
        readWords(facilitator, locale, Dictionary.TYPE_USER_HISTORY).orEmptyBytes() +
            readWords(facilitator, locale, Dictionary.TYPE_USER).orEmptyBytes()

    private fun ByteArray?.orEmptyBytes() = this ?: ByteArray(0)

    /** When the words may have changed: the app was updated, or a dictionary file was added or replaced. */
    private fun newestSource(context: Context, locale: Locale): Long {
        val appUpdated = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val dictionaries = DictionaryInfoUtils.getCachedDictsForLocale(locale, context)
        return maxOf(appUpdated, dictionaries.maxOfOrNull { maxOf(it.lastModified(), it.parentFile?.lastModified() ?: 0L) } ?: 0L)
    }

    /** "word, tab, frequency" lines, or null if the facilitator is not (or no longer) on [locale]. */
    private fun readWords(facilitator: DictionaryFacilitator, locale: Locale, dictType: String): ByteArray? {
        if (facilitator.mainLocale != locale) return null
        val words = lines { facilitator.forEachWord(dictType, it) }
        return if (facilitator.mainLocale == locale) words else null
    }

    private fun lines(forEachWord: (WordConsumer) -> Unit): ByteArray {
        val words = ByteArrayOutputStream()
        forEachWord { word, frequency ->
            // frequency 0 marks words a dictionary must not suggest, the offensive ones among them
            if (frequency > 0) words.write("$word\t$frequency\n".toByteArray())
        }
        return words.toByteArray()
    }

    private fun publish(context: Context, area: Area, words: ByteArray) {
        if (!isWanted(area)) return
        val start = System.currentTimeMillis()
        val (backend, model) = backend(context) ?: return
        val engine = backend.create(if (area.locale.language in trained) model else "", area.labels, area.boxes, words)
        Log.i(TAG, "engine for ${area.locale} (${"plugin"}) built in ${System.currentTimeMillis() - start} ms, ok=${engine != 0L}")
        synchronized(this) {
            if (engine == 0L) {
                failedId = area.id
            } else if (area.id != wantedId) {
                backend.destroy(engine) // released or another keyboard meanwhile
            } else {
                if (handle != 0L) handleEngine?.destroy(handle)
                handle = engine
                handleEngine = backend
                loadedId = area.id
            }
        }
    }

    /** Words for a finished swipe, best first. Empty while the engine is still loading. */
    @Synchronized
    fun decode(pointers: InputPointers, keyboard: Keyboard, count: Int): List<Pair<String, Float>> {
        val area = Area(keyboard)
        if (handle == 0L || area.id != loadedId) {
            return emptyList()
        }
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
        val result = String(handleEngine!!.decode(handle, points, area.height.toFloat() / area.width, count))
        Log.i(TAG, "decoded ${pointers.pointerSize} points with plugin in ${(System.nanoTime() - start) / 1_000_000} ms")
        return result.split('\n').filter { it.isNotEmpty() }
            .map { it.substringBefore('\t') to it.substringAfter('\t').toFloat() }
    }

}
