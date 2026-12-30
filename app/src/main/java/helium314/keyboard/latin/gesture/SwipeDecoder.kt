// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.gesture

import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import androidx.core.os.UserManagerCompat
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.keyboard.Keyboard
import helium314.keyboard.latin.DictionaryFacilitator
import helium314.keyboard.latin.common.InputPointers
import helium314.keyboard.latin.dictionary.Dictionary
import helium314.keyboard.latin.dictionary.DictionaryFactory
import helium314.keyboard.latin.dictionary.WordConsumer
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.DictionaryInfoUtils
import helium314.keyboard.latin.utils.JniUtils
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.getSecondaryLocales
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileNotFoundException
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
        !BuildConfig.FLICK && Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && Process.is64Bit() && Build.SUPPORTED_64_BIT_ABIS.contains("arm64-v8a")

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

    /** Vowel signs and the virama have keys of their own in many scripts, and words are spelled with them. */
    internal fun isSwipeKey(code: Int): Boolean = code > 0 && (Character.isLetter(code)
        || Character.getType(code) == Character.NON_SPACING_MARK.toInt()
        || Character.getType(code) == Character.COMBINING_SPACING_MARK.toInt())

    // the language decides: a shifted Turkish keyboard has I for \u0131 and \u0130 for i
    internal fun label(code: Int, locale: Locale): Int = String(Character.toChars(code)).lowercase(locale).codePointAt(0)

    /** The letter keys and the rectangle around them, the engine's coordinates are 0..1 of that rectangle. */
    private class Area(keyboard: Keyboard) {
        val keys = keyboard.sortedKeys.filter { isSwipeKey(it.code) }
        val left = keys.minOfOrNull { it.x } ?: 0
        val top = keys.minOfOrNull { it.y } ?: 0
        val width = (keys.maxOfOrNull { it.x + it.width } ?: 0) - left
        val height = (keys.maxOfOrNull { it.y + it.height } ?: 0) - top
        val labels = IntArray(keys.size) { label(keys[it].code, keyboard.mId.locale) }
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
        val locales = listOf(locale) + getSecondaryLocales(keyboard.mId.mSubtype.rawSubtype.extraValue)
        val id = "$locales ${labels.contentToString()} ${boxes.contentToString()}"
    }

    /** One wish for an engine. [id] also changes with the words that are asked for, the engine is kept by the area. */
    private class Request(val area: Area, val useEmojiDict: Boolean, generation: Int) {
        val id = "$generation $useEmojiDict ${area.id}"
    }

    // one load at a time: a load reads the whole dictionary and holds a second engine while it builds
    private val loader by lazy { Executors.newSingleThreadExecutor { Thread(it, "swipe-load") } }
    // reading a dictionary takes seconds and gets its own thread, so it never delays a build from a saved list
    private val reader by lazy { Executors.newSingleThreadExecutor { Thread(it, "swipe-words") } }
    private class Engine(val handle: Long, val backend: ISwipeEngine) // [backend] made [handle]
    // two, so switching back and forth between two keyboards never has to wait for a build
    private val engines = RecentEngines<Engine>(2) { it.backend.destroy(it.handle) }
    private var loadedId: String? = null // built since it became the wanted one, no need to build it again
    private var wantedId: String? = null // what the last request asked for, older loads are dropped
    private var pendingId: String? = null
    private var failedId: String? = null // not retried, a retry on every swipe would only burn battery
    private val checkedLists = ConcurrentHashMap<File, Long>() // the newest source each list was read from
    private var generation = 0
    @Volatile
    private var dictionariesChangedAt = 0L

    /** A dictionary was added, removed or chosen: the lists are read again, the engines serve until then. */
    @Synchronized
    fun dictionariesChanged() {
        dictionariesChangedAt = System.currentTimeMillis()
        generation++
    }

    /** A personal or learned word was removed, or a personal one added: the next [prepare] builds the engine again. */
    @Synchronized
    fun personalWordsChanged() {
        generation++
    }

    // long enough that opening the keyboard now and then does not wait for a load (about 2.5 s for German) every time
    internal const val IDLE_RELEASE_MILLIS = 15 * 60 * 1000L
    private val idleHandler by lazy { Handler(Looper.getMainLooper()) }
    private val idleRelease = Runnable {
        Log.i(TAG, "keyboard hidden for a while, freeing the engines")
        release()
    }

    /**
     * The keyboard is hidden: frees the engines, up to 110 MB each, unless it shows again soon. The timer is here and
     * not in the service, which may be gone while the process keeps the engines.
     */
    fun releaseWhenIdle() {
        cancelIdleRelease()
        idleHandler.postDelayed(idleRelease, IDLE_RELEASE_MILLIS)
    }

    fun cancelIdleRelease() = idleHandler.removeCallbacks(idleRelease)

    /** Loads the engine for this keyboard in the background, unless it is loaded already. */
    @Synchronized
    fun prepare(context: Context, keyboard: Keyboard, facilitator: DictionaryFacilitator) {
        if (!supports(context, keyboard.mId.locale)) return
        val area = Area(keyboard)
        if (area.keys.isEmpty() || area.width <= 0 || area.height <= 0) return
        val request = Request(area, Settings.getValues().mSuggestEmojis, generation)
        wantedId = request.id
        // a kept engine works right away, it is still built again for the words learned meanwhile
        engines.use(area.id)
        if (request.id == loadedId || request.id == pendingId || request.id == failedId) return
        pendingId = request.id
        val appContext = context.applicationContext
        loader.run(request) { load(appContext, request, facilitator) }
        loader.execute { synchronized(this) { if (pendingId == request.id) pendingId = null } }
    }

    private fun ExecutorService.run(request: Request, task: () -> Unit) = execute {
        try {
            if (isWanted(request)) task()
        } catch (e: Exception) {
            Log.e(TAG, "could not load the swipe engine", e)
            synchronized(this@SwipeDecoder) { failedId = request.id }
        }
    }

    /**
     * For a service that ends while the process stays, as when switching to another keyboard: the engines are kept and
     * serve right away in a next service that starts soon, where [prepare] builds them again with the words learned meanwhile.
     */
    @Synchronized
    fun markStale() {
        loadedId = null
        wantedId = null
        pendingId = null
        releaseWhenIdle()
    }

    /** Frees the engine, the next [prepare] loads it again. */
    @Synchronized
    fun release() {
        engines.clear()
        loadedId = null
        wantedId = null
        pendingId = null
    }

    @Synchronized
    private fun isWanted(request: Request) = request.id == wantedId

    // Reading a main dictionary word by word takes seconds, so its list is kept in a file. It is read again only when
    // the app or a dictionary file is newer than that list. Learned and personal words are few, read each time and
    // never copied to disk. Multilingual typing gets the words of all its languages, ranked alike: the engine takes
    // each spelling once, with its highest frequency.
    // shortcut: words learned after loading are missed until the engine is loaded again
    private fun load(context: Context, request: Request, facilitator: DictionaryFacilitator) {
        val locales = request.area.locales
        // preload may save a list while the engine is built: compared to notice the ones the engine does not have
        fun listSizes() = locales.map { wordsFile(context, it, request.useEmojiDict).length() }
        val sizesBefore = listSizes()
        // with a list missing, an engine that already serves this keyboard has more words than a new one would have
        if (locales.all { wordsFile(context, it, request.useEmojiDict).exists() } || synchronized(this) { engines[request.area.id] } == null)
            publishSaved(context, request, facilitator)
        if (listSizes() == sizesBefore && locales.all { isFresh(context, it, request.useEmojiDict) }) return
        reader.run(request) {
            // map first, so every list is updated
            val changed = locales.map { update(context, it, request.useEmojiDict) }.any { it }
            // engines are built on one thread only
            loader.run(request) {
                if (changed || listSizes() != sizesBefore || synchronized(this) { loadedId } != request.id) publishSaved(context, request, facilitator)
            }
        }
    }

    /** Builds the engine from the saved lists, if the one of the main language exists. */
    private fun publishSaved(context: Context, request: Request, facilitator: DictionaryFacilitator) {
        val area = request.area
        val mainList = openList(context, area.locale, request.useEmojiDict) ?: return
        // opened before the sizes are read: the reader thread may replace a file at any time, an open one stays the same
        val files = listOf(mainList) + area.locales.drop(1).mapNotNull { openList(context, it, request.useEmojiDict) }
        val personal = listOf(Dictionary.TYPE_USER_HISTORY, Dictionary.TYPE_USER).map { personalWords(facilitator, area.locale, it) }
        // read directly into one array: a list can be over 20 MB, so it must not be in memory twice
        val words = ByteArray(files.sumOf { it.channel.size() }.toInt() + personal.sumOf { it.size })
        var position = 0
        files.forEach { file ->
            val size = file.channel.size().toInt()
            DataInputStream(file).use { it.readFully(words, position, size) }
            position += size
        }
        personal.forEach {
            it.copyInto(words, position)
            position += it.size
        }
        publish(context, request, words)
    }

    /** Saves the word lists of [locales] ahead of time, so a language swipes the first time it is switched to. */
    fun preload(context: Context, locales: List<Locale>, useEmojiDict: Boolean) {
        if (!isInstalled(context) || !UserManagerCompat.isUserUnlocked(context)) return
        val appContext = context.applicationContext
        locales.forEach { locale ->
            reader.execute {
                try {
                    update(appContext, locale, useEmojiDict)
                } catch (e: Exception) {
                    Log.e(TAG, "could not preload the swipe words of $locale", e)
                }
            }
        }
    }

    /** The saved list, or the one for the other emoji setting until the right one is read: better than no swiping. */
    private fun openList(context: Context, locale: Locale, useEmojiDict: Boolean): FileInputStream? =
        listOf(useEmojiDict, !useEmojiDict).firstNotNullOfOrNull {
            try {
                wordsFile(context, locale, it).inputStream()
            } catch (_: FileNotFoundException) { // not read yet, or just replaced by the other one
                null
            }
        }

    private fun isFresh(context: Context, locale: Locale, useEmojiDict: Boolean): Boolean {
        val cache = wordsFile(context, locale, useEmojiDict)
        if (!cache.exists()) return false
        val source = newestSource(context, locale)
        return cache.lastModified() > source || checkedLists[cache] == source
    }

    /** Brings the saved word list of [locale] up to date, on the reader thread only. True if its words changed. */
    private fun update(context: Context, locale: Locale, useEmojiDict: Boolean): Boolean {
        if (isFresh(context, locale, useEmojiDict)) return false
        val source = newestSource(context, locale)
        val start = System.currentTimeMillis()
        // a dictionary of its own, so switching the language does not close it half way
        val dictionary = DictionaryFactory.createMainDictionaryCollection(context, locale, useEmojiDict)
        val words = try { lines { dictionary.forEachWord(it) } } finally { dictionary.close() }
        if (words.isEmpty()) return false
        Log.i(TAG, "read $locale, ${words.size / 1024} KB in ${System.currentTimeMillis() - start} ms")
        val cache = wordsFile(context, locale, useEmojiDict)
        val old = if (cache.exists()) cache.readBytes() else null
        save(cache, old, words, start)
        checkedLists[cache] = source
        wordsFile(context, locale, !useEmojiDict).delete() // a list can be over 20 MB, one is enough
        return !old.contentEquals(words)
    }

    private fun wordsFile(context: Context, locale: Locale, useEmojiDict: Boolean) =
        File(context.noBackupFilesDir, "swipe-words-$locale${if (useEmojiDict) "" else ".noemoji"}.tsv")

    /**
     * Writes [words] to [cache] unless they are the [old] ones, on the reader thread only. The file gets the time
     * [readAt] when reading started: a dictionary replaced during the read is newer.
     */
    private fun save(cache: File, old: ByteArray?, words: ByteArray, readAt: Long) {
        if (old.contentEquals(words)) {
            cache.setLastModified(readAt)
            return
        }
        val partial = File(cache.parentFile, "${cache.name}.tmp")
        partial.writeBytes(words)
        partial.setLastModified(readAt)
        check(partial.renameTo(cache)) { "could not save the swipe word list" }
    }

    /** When the words may have changed: the app was updated, or a dictionary file was added or replaced. */
    private fun newestSource(context: Context, locale: Locale): Long {
        val appUpdated = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
        val dictionaries = DictionaryInfoUtils.getCachedDictsForLocale(locale, context)
        return maxOf(appUpdated, dictionariesChangedAt, dictionaries.maxOfOrNull { maxOf(it.lastModified(), it.parentFile?.lastModified() ?: 0L) } ?: 0L)
    }

    /** The learned or personal words of all active languages, none if the facilitator is not (or no longer) on [locale]. */
    private fun personalWords(facilitator: DictionaryFacilitator, locale: Locale, dictType: String): ByteArray {
        if (facilitator.mainLocale != locale) return ByteArray(0)
        val words = lines { facilitator.forEachWord(dictType, it) }
        return if (facilitator.mainLocale == locale) words else ByteArray(0)
    }

    private fun lines(forEachWord: (WordConsumer) -> Unit): ByteArray {
        val words = ByteArrayOutputStream()
        forEachWord { word, frequency ->
            // frequency 0 marks words a dictionary must not suggest, the offensive ones among them
            if (frequency > 0) words.write("$word\t$frequency\n".toByteArray())
        }
        return words.toByteArray()
    }

    private fun publish(context: Context, request: Request, words: ByteArray) {
        if (!isWanted(request)) return
        val area = request.area
        val start = System.currentTimeMillis()
        val (backend, model) = backend(context) ?: return
        val engine = backend.create(if (area.locale.language in trained) model else "", area.labels, area.boxes, words)
        Log.i(TAG, "engine for ${area.locale} (${"plugin"}) built in ${System.currentTimeMillis() - start} ms, ok=${engine != 0L}")
        synchronized(this) {
            if (engine == 0L) {
                failedId = request.id
            } else if (request.id != wantedId) {
                backend.destroy(engine) // released or another keyboard meanwhile
            } else {
                engines.put(area.id, Engine(engine, backend))
                loadedId = request.id
            }
        }
    }

    /** Words for a finished swipe, best first. Empty while the first engine of this keyboard is still loading. */
    @Synchronized
    fun decode(pointers: InputPointers, keyboard: Keyboard, count: Int): List<Pair<String, Float>> {
        val area = Area(keyboard)
        val engine = engines[area.id] ?: return emptyList()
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
        val result = String(engine.backend.decode(engine.handle, points, area.height.toFloat() / area.width, count))
        Log.i(TAG, "decoded ${pointers.pointerSize} points with plugin in ${(System.nanoTime() - start) / 1_000_000} ms")
        return result.split('\n').filter { it.isNotEmpty() }
            .map { it.substringBefore('\t') to it.substringAfter('\t').toFloat() }
    }

}
