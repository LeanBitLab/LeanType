// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.sound

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.SystemClock
import android.util.Log
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import java.util.Collections
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

class CustomSoundManager private constructor(private val appContext: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var soundPool: SoundPool? = null
    @Volatile
    private var activePackId: String = SoundPackUrls.SYSTEM_DEFAULT_ID
    // SoundPool.load is asynchronous: play() on a sample that is not decoded yet is silently dropped
    private val readySamples = Collections.newSetFromMap(ConcurrentHashMap<Int, Boolean>())
    // Bumped on every (re)load and release so a load job that is still running cannot publish stale samples
    private var loadGeneration = 0

    private data class LoadedSoundEvent(
        val sampleIds: List<Int>,
        val mode: SoundMode,
        val volume: Float
    )

    private val loadedEvents = ConcurrentHashMap<String, LoadedSoundEvent>()
    private val cycleIndexes = ConcurrentHashMap<String, Int>()
    private val lastPlayedTime = ConcurrentHashMap<String, Long>()
    private var packMasterVolume: Float = 1.0f
    private val random = Random.Default

    private var previewSoundPool: SoundPool? = null
    private val previewCache = ConcurrentHashMap<String, Int>()
    private val previewReady = Collections.newSetFromMap(ConcurrentHashMap<Int, Boolean>())
    private val pendingPreview = ConcurrentHashMap<Int, Pair<Float, Float>>()
    private var loadJob: Job? = null

    private data class AudioPrefs(
        val volDelete: Float,
        val volSpace: Float,
        val volEnter: Float,
        val volModifiers: Float,
        val playOverBluetooth: Boolean,
        val dynamicVelocity: Boolean,
        val stereoPan: Boolean,
        val basePitch: Float,
        val randomPitch: Boolean
    )

    @Volatile
    private var cachedAudioPrefs: AudioPrefs? = null

    private fun refreshAudioPrefs(): AudioPrefs {
        val prefs = appContext.prefs()
        val snap = AudioPrefs(
            volDelete = prefs.getFloat(Settings.PREF_SOUND_VOL_DELETE, Defaults.PREF_SOUND_VOL_DELETE),
            volSpace = prefs.getFloat(Settings.PREF_SOUND_VOL_SPACE, Defaults.PREF_SOUND_VOL_SPACE),
            volEnter = prefs.getFloat(Settings.PREF_SOUND_VOL_ENTER, Defaults.PREF_SOUND_VOL_ENTER),
            volModifiers = prefs.getFloat(Settings.PREF_SOUND_VOL_MODIFIERS, Defaults.PREF_SOUND_VOL_MODIFIERS),
            playOverBluetooth = prefs.getBoolean(Settings.PREF_SOUND_PLAY_OVER_BLUETOOTH, Defaults.PREF_SOUND_PLAY_OVER_BLUETOOTH),
            dynamicVelocity = prefs.getBoolean(Settings.PREF_SOUND_DYNAMIC_VELOCITY, Defaults.PREF_SOUND_DYNAMIC_VELOCITY),
            stereoPan = prefs.getBoolean(Settings.PREF_SOUND_STEREO_PAN, Defaults.PREF_SOUND_STEREO_PAN),
            basePitch = prefs.getFloat(Settings.PREF_SOUND_PITCH_SCALE, Defaults.PREF_SOUND_PITCH_SCALE).coerceIn(0.5f, 2.0f),
            randomPitch = prefs.getBoolean(Settings.PREF_SOUND_RANDOM_PITCH, Defaults.PREF_SOUND_RANDOM_PITCH)
        )
        cachedAudioPrefs = snap
        return snap
    }

    private var isInputViewActive: Boolean = false
    private var lastBtCheckTime: Long = 0L
    private var isBtConnectedCached: Boolean = false

    private fun isBluetoothAudioConnected(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - lastBtCheckTime < 1500L) {
            return isBtConnectedCached
        }
        lastBtCheckTime = now
        isBtConnectedCached = checkBluetoothAudioConnected()
        return isBtConnectedCached
    }

    private fun checkBluetoothAudioConnected(): Boolean {
        val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return false
        return try {
            audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any { device ->
                when (device.type) {
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                    AudioDeviceInfo.TYPE_HEARING_AID,
                    AudioDeviceInfo.TYPE_WIRED_HEADSET,
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                    AudioDeviceInfo.TYPE_USB_HEADSET -> true
                    else -> {
                        (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                            (device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                                device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER)) ||
                            (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                device.type == AudioDeviceInfo.TYPE_BLE_BROADCAST)
                    }
                }
            }
        } catch (e: Throwable) {
            @Suppress("DEPRECATION")
            try {
                audioManager.isBluetoothA2dpOn || audioManager.isWiredHeadsetOn
            } catch (_: Throwable) {
                false
            }
        }
    }

    init {
        // SoundPool is loaded lazily or when keyboard opens
    }

    private fun createSoundPool(): SoundPool {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        return SoundPool.Builder()
            .setMaxStreams(6)
            .setAudioAttributes(audioAttributes)
            .build()
    }

    @Synchronized
    private fun ensureSoundPool(): SoundPool {
        soundPool?.let { return it }
        readySamples.clear()
        val pool = createSoundPool()
        pool.setOnLoadCompleteListener { loadedPool, sampleId, status ->
            if (status == 0 && loadedPool === soundPool) readySamples.add(sampleId)
            else if (status != 0) Log.w(TAG, "Failed to decode sound sample $sampleId (status $status)")
        }
        soundPool = pool
        return pool
    }

    @Synchronized
    private fun ensurePreviewSoundPool(): SoundPool {
        previewSoundPool?.let { return it }
        previewReady.clear()
        pendingPreview.clear()
        val pool = createSoundPool()
        pool.setOnLoadCompleteListener { loadedPool, sampleId, status ->
            if (loadedPool !== previewSoundPool) return@setOnLoadCompleteListener
            if (status != 0) {
                Log.w(TAG, "Failed to decode preview sample $sampleId (status $status)")
                pendingPreview.remove(sampleId)
                return@setOnLoadCompleteListener
            }
            previewReady.add(sampleId)
            pendingPreview.remove(sampleId)?.let { (vol, rate) -> loadedPool.play(sampleId, vol, vol, 1, 0, rate) }
        }
        previewSoundPool = pool
        return pool
    }

    @Synchronized
    private fun releasePreviewPool() {
        previewSoundPool?.release()
        previewSoundPool = null
        previewCache.clear()
        previewReady.clear()
        pendingPreview.clear()
    }

    private var lastLoadedPackId: String? = null

    @Synchronized
    fun setSoundPack(packId: String) {
        // called on every settings change: pick up changed sound toggles on the next key press
        cachedAudioPrefs = null
        if (activePackId == packId && (packId == SoundPackUrls.SYSTEM_DEFAULT_ID || loadedEvents.isNotEmpty())) {
            return
        }
        activePackId = packId
        loadActivePack()
        lastLoadedPackId = packId
    }

    /** the files of a pack were replaced or deleted, so its loaded previews are outdated */
    @Synchronized
    private fun removePreviews(packId: String) {
        val prefix = SoundPackImporter.getPackDir(appContext, packId).absolutePath + File.separator
        previewCache.keys.filter { it.startsWith(prefix) }.forEach(::removePreview)
    }

    private fun removePreview(path: String) {
        val sampleId = previewCache.remove(path) ?: return
        if (sampleId == 0) return
        previewReady.remove(sampleId)
        pendingPreview.remove(sampleId)
        try { previewSoundPool?.unload(sampleId) } catch (_: Throwable) {}
    }

    fun reloadIfActive(packId: String) {
        removePreviews(packId)
        if (activePackId == packId) {
            loadActivePack()
            lastLoadedPackId = packId
        }
    }

    fun onStartInputView() {
        isInputViewActive = true
        lastBtCheckTime = 0L
        refreshAudioPrefs()
        if (activePackId != SoundPackUrls.SYSTEM_DEFAULT_ID && (soundPool == null || loadedEvents.isEmpty() || activePackId != lastLoadedPackId)) {
            loadActivePack()
            lastLoadedPackId = activePackId
        }
    }

    fun onFinishInputView() {
        isInputViewActive = false
        lastBtCheckTime = 0L
    }

    fun onDestroy() {
        isInputViewActive = false
        release()
        lastLoadedPackId = null
        releasePreviewPool()
    }

    @Synchronized
    private fun loadActivePack() {
        val currentPool = soundPool
        if (currentPool != null) {
            loadedEvents.values.flatMap { it.sampleIds }.distinct().forEach { sampleId ->
                readySamples.remove(sampleId)
                try {
                    currentPool.unload(sampleId)
                } catch (_: Exception) {}
            }
        }
        loadedEvents.clear()
        cycleIndexes.clear()
        lastPlayedTime.clear()

        loadJob?.cancel()
        if (activePackId == SoundPackUrls.SYSTEM_DEFAULT_ID) {
            release()
            return
        }

        val pool = ensureSoundPool()
        val packId = activePackId
        val generation = ++loadGeneration

        loadJob = scope.launch {
            val events = HashMap<String, LoadedSoundEvent>()
            var masterVolume = 1.0f
            val manifest = SoundPackImporter.getManifest(appContext, packId)
            val packDir = SoundPackImporter.getPackDir(appContext, packId)

            if (manifest != null && manifest.sounds.isNotEmpty()) {
                masterVolume = manifest.defaultMasterVolume.coerceIn(0f, 1f)
                manifest.sounds.forEach { (eventName, soundEvent) ->
                    val sampleIds = mutableListOf<Int>()
                    val filesToLoad = soundEvent.files.take(SoundPackRules.MAX_VARIANTS_PER_EVENT)
                    filesToLoad.forEach { relativePath ->
                        val audioFile = File(packDir, relativePath)
                        val sampleId = loadFileSample(pool, audioFile)
                        if (sampleId != 0) {
                            sampleIds.add(sampleId)
                        }
                    }
                    if (sampleIds.isNotEmpty()) {
                        events[eventName] = LoadedSoundEvent(
                            sampleIds = sampleIds,
                            mode = soundEvent.mode,
                            volume = soundEvent.volume.coerceIn(0f, 1f)
                        )
                    }
                }
            } else {
                // Fallback to heuristic audio files
                val audioFiles = SoundPackImporter.getPackAudioFiles(appContext, packId)
                if (!audioFiles.isValid) {
                    Log.w(TAG, "Sound pack $packId has no usable audio files")
                    return@launch
                }

                val stdId = audioFiles.standardFile?.let { loadFileSample(pool, it) } ?: 0
                val spcId = audioFiles.spaceFile?.let { if (it == audioFiles.standardFile) stdId else loadFileSample(pool, it) } ?: stdId
                val delId = audioFiles.deleteFile?.let { if (it == audioFiles.standardFile) stdId else loadFileSample(pool, it) } ?: stdId
                val entId = audioFiles.enterFile?.let { if (it == audioFiles.standardFile) stdId else loadFileSample(pool, it) } ?: stdId

                if (stdId != 0) events["keypress.default"] = LoadedSoundEvent(listOf(stdId), SoundMode.SINGLE, 1f)
                if (spcId != 0) events["keypress.space"] = LoadedSoundEvent(listOf(spcId), SoundMode.SINGLE, 1f)
                if (delId != 0) events["keypress.delete"] = LoadedSoundEvent(listOf(delId), SoundMode.SINGLE, 1f)
                if (entId != 0) events["keypress.return"] = LoadedSoundEvent(listOf(entId), SoundMode.SINGLE, 1f)
            }
            if (events.isEmpty()) Log.w(TAG, "Sound pack $packId loaded no samples")
            publishLoadedEvents(generation, pool, events, masterVolume)
        }
    }

    @Synchronized
    private fun publishLoadedEvents(generation: Int, pool: SoundPool, events: Map<String, LoadedSoundEvent>, masterVolume: Float) {
        if (generation != loadGeneration || soundPool !== pool) {
            // a newer pack was selected (or the pool released) while this one was loading
            if (soundPool === pool) {
                events.values.flatMap { it.sampleIds }.distinct().forEach { sampleId ->
                    readySamples.remove(sampleId)
                    try { pool.unload(sampleId) } catch (_: Exception) {}
                }
            }
            return
        }
        packMasterVolume = masterVolume
        loadedEvents.putAll(events)
    }

    private fun loadFileSample(pool: SoundPool, file: File): Int {
        return try {
            if (file.exists() && file.isFile) {
                pool.load(file.absolutePath, 1)
            } else 0
        } catch (e: Throwable) {
            Log.e(TAG, "Error loading file sample from ${file.path}", e)
            0
        }
    }

    fun playSound(code: Int, volume: Float, keyXRatio: Float = 0.5f): Boolean {
        if (activePackId == SoundPackUrls.SYSTEM_DEFAULT_ID) {
            return false
        }

        val now = SystemClock.elapsedRealtime()
        val last = lastPlayedTime["playback"] ?: 0L
        val delta = now - last
        if (delta < 8L) {
            return true
        }
        lastPlayedTime["playback"] = now

        val audioPrefs = cachedAudioPrefs ?: refreshAudioPrefs()

        val eventName: String
        val keyVolMultiplier: Float
        when (code) {
            KeyCode.DELETE, KeyCode.DELETE_WORD, KeyCode.FORWARD_DELETE, KeyCode.FORWARD_DELETE_WORD -> {
                eventName = "keypress.delete"
                keyVolMultiplier = audioPrefs.volDelete
            }
            Constants.CODE_SPACE -> {
                eventName = "keypress.space"
                keyVolMultiplier = audioPrefs.volSpace
            }
            Constants.CODE_ENTER -> {
                eventName = "keypress.return"
                keyVolMultiplier = audioPrefs.volEnter
            }
            KeyCode.SHIFT, KeyCode.CAPS_LOCK -> {
                eventName = "keypress.shift"
                keyVolMultiplier = audioPrefs.volModifiers
            }
            KeyCode.SYMBOL, KeyCode.SYMBOL_ALPHA -> {
                eventName = "keypress.symbol"
                keyVolMultiplier = audioPrefs.volModifiers
            }
            else -> {
                eventName = "keypress.default"
                keyVolMultiplier = 1.0f
            }
        }

        if (keyVolMultiplier <= 0f) {
            return true
        }

        // Silence keyboard audio feedback over Bluetooth and earphones when disabled to avoid interrupting media playback.
        if (!audioPrefs.playOverBluetooth && isBluetoothAudioConnected()) {
            return true
        }

        val pool = soundPool ?: run {
            if (isInputViewActive) {
                ensureSoundPool().also { loadActivePack() }
            } else {
                return false
            }
        }

        val event = loadedEvents[eventName]
            ?: loadedEvents["keypress.default"]
            ?: return false

        val sampleIds = event.sampleIds
        if (sampleIds.isEmpty()) {
            return false
        }

        val sampleId = when (event.mode) {
            SoundMode.CYCLE -> {
                val index = cycleIndexes[eventName] ?: 0
                cycleIndexes[eventName] = (index + 1) % sampleIds.size
                sampleIds[index % sampleIds.size]
            }
            SoundMode.RANDOM -> {
                sampleIds[random.nextInt(sampleIds.size)]
            }
            SoundMode.SINGLE -> {
                sampleIds.first()
            }
        }
        // still decoding (pack just selected or reloaded): let the caller play the system click instead of nothing
        if (sampleId !in readySamples) {
            return false
        }

        // Dynamic typing velocity: subtle volume boost on typing bursts (<140ms between strokes)
        val velocityFactor = if (audioPrefs.dynamicVelocity && delta < 140L) {
            1.0f + ((140L - delta).toFloat() / 140f) * 0.18f
        } else {
            1.0f
        }

        val userVol = if (volume < 0f) 0.5f else volume.coerceIn(0f, 1f)
        val baseVol = (userVol * packMasterVolume * event.volume * keyVolMultiplier * velocityFactor).coerceIn(0f, 1f)

        if (baseVol <= 0f) {
            return true
        }

        // Spatial stereo panning based on keyboard X ratio
        val (leftVol, rightVol) = if (audioPrefs.stereoPan) {
            val pan = ((keyXRatio.coerceIn(0f, 1f) - 0.5f) * 2f) // -1.0 (left) to +1.0 (right)
            val leftScale = (1.0f - pan.coerceAtLeast(0f) * 0.35f).coerceIn(0.1f, 1.0f)
            val rightScale = (1.0f + pan.coerceAtMost(0f) * 0.35f).coerceIn(0.1f, 1.0f)
            Pair((baseVol * leftScale).coerceIn(0f, 1f), (baseVol * rightScale).coerceIn(0f, 1f))
        } else {
            Pair(baseVol, baseVol)
        }

        // Base pitch shift + random micro-pitch jitter
        val finalRate = if (audioPrefs.randomPitch) {
            val jitter = (random.nextFloat() - 0.5f) * 0.08f // ±4% jitter
            (audioPrefs.basePitch + jitter).coerceIn(0.5f, 2.0f)
        } else {
            audioPrefs.basePitch
        }

        try {
            pool.play(sampleId, leftVol, rightVol, 1, 0, finalRate)
        } catch (_: Throwable) {}
        return true
    }

    fun previewSound(packId: String, volume: Float = 0.8f, pitch: Float = 1.0f) {
        if (packId == SoundPackUrls.SYSTEM_DEFAULT_ID) {
            val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            audioManager?.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, volume)
            return
        }

        val pPool = ensurePreviewSoundPool()

        scope.launch {
            val manifest = SoundPackImporter.getManifest(appContext, packId)
            val packDir = SoundPackImporter.getPackDir(appContext, packId)

            var fileToPlay: File? = null
            if (manifest?.preview != null) {
                fileToPlay = File(packDir, manifest.preview)
            }
            if (fileToPlay == null || !fileToPlay.exists()) {
                val defaultFiles = manifest?.sounds?.get("keypress.default")?.files
                if (!defaultFiles.isNullOrEmpty()) {
                    fileToPlay = File(packDir, defaultFiles.first())
                }
            }
            if (fileToPlay == null || !fileToPlay.exists()) {
                val files = SoundPackImporter.getPackAudioFiles(appContext, packId)
                fileToPlay = files.standardFile ?: files.spaceFile ?: files.deleteFile ?: files.enterFile
            }

            if (fileToPlay != null && fileToPlay.exists()) {
                val path = fileToPlay.absolutePath
                val sampleId = synchronized(this@CustomSoundManager) {
                    if (pPool !== previewSoundPool) return@launch // released in the meantime
                    if (previewCache.size >= 16 && !previewCache.containsKey(path))
                        removePreview(previewCache.keys().nextElement())
                    previewCache.getOrPut(path) { loadFileSample(pPool, fileToPlay) }
                }
                if (sampleId != 0) {
                    val actualVol = if (volume < 0f) 0.8f else volume.coerceIn(0.1f, 1f)
                    val rate = pitch.coerceIn(0.5f, 2.0f)
                    // queue first, then play if already decoded; the load listener plays it otherwise
                    pendingPreview[sampleId] = actualVol to rate
                    if (sampleId in previewReady) {
                        pendingPreview.remove(sampleId)?.let { pPool.play(sampleId, actualVol, actualVol, 1, 0, rate) }
                    }
                }
            }
        }
    }

    @Synchronized
    fun release() {
        loadJob?.cancel()
        loadJob = null
        loadGeneration++
        soundPool?.release()
        soundPool = null
        readySamples.clear()
        loadedEvents.clear()
        cycleIndexes.clear()
        lastPlayedTime.clear()
        lastBtCheckTime = 0L
    }

    @Synchronized
    fun onTrimMemory() {
        if (!isInputViewActive) {
            release()
            releasePreviewPool()
        }
    }

    companion object {
        private const val TAG = "CustomSoundManager"

        @Volatile
        private var instance: CustomSoundManager? = null

        fun getInstance(context: Context): CustomSoundManager {
            return instance ?: synchronized(this) {
                instance ?: CustomSoundManager(context.applicationContext).also { instance = it }
            }
        }
    }
}
