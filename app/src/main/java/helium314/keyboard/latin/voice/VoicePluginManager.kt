// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import com.leanbitlab.leantype.gif.SigningCerts
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.DeadObjectException
import android.os.IBinder
import android.os.RemoteException
import com.leanbitlab.leantype.voice.IVoiceCallback
import com.leanbitlab.leantype.voice.IVoiceEngine
import com.leanbitlab.leantype.voice.ModelImportRequest
import com.leanbitlab.leantype.voice.ModelState
import com.leanbitlab.leantype.voice.VoiceConstants
import com.leanbitlab.leantype.voice.VoiceEngineInfo
import com.leanbitlab.leantype.voice.VoiceSessionConfig
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.PluginTrust
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class VoicePluginManager(private val context: Context) : IBinder.DeathRecipient {

    interface PluginConnectionListener {
        fun onPluginConnected(info: VoiceEngineInfo?)
        fun onPluginDisconnected()
    }

    @Volatile
    private var engine: IVoiceEngine? = null
    @Volatile
    private var isBound = false
    @Volatile
    private var isConnecting = false
    private var deathRecipientRegistered = false
    private var connectionListener: PluginConnectionListener? = null

    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private var pendingUnbindRunnable: Runnable? = null

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            Log.i(TAG, "VoiceEngineService connected: $name")
            engine = IVoiceEngine.Stub.asInterface(service)
            isConnecting = false
            isBound = true
            try {
                service?.linkToDeath(this@VoicePluginManager, 0)
                deathRecipientRegistered = true
            } catch (e: Exception) {
                Log.e(TAG, "Failed to link to binder death", e)
            }
            val info = getInfo()
            mainHandler.post {
                connectionListener?.onPluginConnected(info)
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            Log.w(TAG, "VoiceEngineService disconnected: $name")
            mainHandler.post {
                handleDisconnection()
            }
        }
    }

    fun setConnectionListener(listener: PluginConnectionListener?) {
        this.connectionListener = listener
    }

    fun isPluginInstalled(): Boolean {
        val intent = Intent().apply { component = resolveServiceComponent() }
        val list = context.packageManager.queryIntentServices(intent, 0)
        return list.isNotEmpty()
    }

    fun isPluginConnected(): Boolean = engine != null && isBound

    fun hasScheduledUnbind(): Boolean = pendingUnbindRunnable != null

    /** Cancels any pending deferred unbind of the voice plugin service. */
    fun cancelScheduledUnbind() {
        pendingUnbindRunnable?.let {
            mainHandler.removeCallbacks(it)
            pendingUnbindRunnable = null
        }
    }

    /**
     * Unbinds immediately when [delayMs] == 0, schedules an idle unbind when [delayMs] > 0,
     * or keeps the service bound when [delayMs] < 0 ("Always keep in memory").
     */
    fun unbindAfterDelay(delayMs: Long, preserveExistingSchedule: Boolean = false, canUnbind: () -> Boolean = { true }) {
        if (!isBound && !isConnecting) {
            cancelScheduledUnbind()
            return
        }
        if (delayMs < 0L) {
            cancelScheduledUnbind()
            return
        }
        if (delayMs == 0L) {
            cancelScheduledUnbind()
            if (canUnbind()) {
                unbind()
            }
            return
        }
        if (preserveExistingSchedule && pendingUnbindRunnable != null) {
            return
        }
        cancelScheduledUnbind()
        val runnable = object : Runnable {
            override fun run() {
                if (canUnbind()) {
                    pendingUnbindRunnable = null
                    unbind()
                } else {
                    // busy (e.g. dictating): look again soon, giving up here would leave the plugin bound
                    // until the next hide or screen off
                    mainHandler.postDelayed(this, UNBIND_RETRY_DELAY_MS)
                }
            }
        }
        pendingUnbindRunnable = runnable
        mainHandler.postDelayed(runnable, delayMs)
    }

    fun bindIfNeeded(): Boolean {
        cancelScheduledUnbind()
        if (isPluginConnected()) return true
        if (isConnecting) return false

        val component = resolveServiceComponent()
        // the plugin hears what is dictated: release builds only use the official one
        if (!BuildConfig.DEBUG) {
            // empty if the plugin is not installed
            val certificates = SigningCerts.sha256Digests(context.packageManager, component.packageName)
            if (VOICE_PLUGIN_CERTIFICATE !in certificates) {
                if (certificates.isNotEmpty())
                    PluginTrust.showRejected(context, component.packageName, "voice plugin not signed by LeanBitLab")
                return false
            }
        }
        val intent = Intent().apply { this.component = component }

        Log.i(TAG, "Binding to voice plugin service: $component")
        isConnecting = true
        val flags = Context.BIND_AUTO_CREATE or Context.BIND_NOT_FOREGROUND
        val success = try {
            context.bindService(intent, connection, flags)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to bind to voice plugin service", e)
            false
        }

        if (!success) {
            isConnecting = false
        }
        return success
    }

    // The plugin is bound without foreground priority, which saves battery while it waits, but then Android
    // gives it less CPU and recognition takes about twice as long. While dictating, a second binding with
    // normal priority raises it (Android uses the higher one); it is removed when the dictation ends.
    private var isBoosted = false
    private val boostConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {}
        override fun onServiceDisconnected(name: ComponentName?) {}
    }

    /** Normal priority for the plugin while [active] (recording and recognizing), see [boostConnection] */
    fun setDictationPriority(active: Boolean) {
        if (active == isBoosted) return
        if (active) {
            if (!isBound) return
            isBoosted = try {
                context.bindService(Intent().apply { component = resolveServiceComponent() }, boostConnection, Context.BIND_AUTO_CREATE)
            } catch (e: Exception) {
                Log.w(TAG, "Could not raise the priority of the voice plugin", e)
                false
            }
        } else {
            isBoosted = false
            try { context.unbindService(boostConnection) } catch (e: Exception) { }
        }
    }

    /** Imports waiting for the plugin's result: the binding must stay until they end */
    private val importsWaiting = java.util.concurrent.atomic.AtomicInteger(0)
    @Volatile private var unbindAfterImport = false

    fun unbind() {
        if (importsWaiting.get() > 0) {
            // unbound now, Android may end the plugin in the middle of the import: unbind when it is done
            unbindAfterImport = true
            return
        }
        cancelScheduledUnbind()
        setDictationPriority(false)
        if (isBound || isConnecting) {
            try {
                if (deathRecipientRegistered) {
                    engine?.asBinder()?.unlinkToDeath(this, 0)
                    deathRecipientRegistered = false
                }
                context.unbindService(connection)
            } catch (e: Exception) {
                Log.e(TAG, "Error unbinding voice plugin service", e)
            } finally {
                handleDisconnection(releaseBinding = false) // just released above
            }
        }
    }

    override fun binderDied() {
        Log.e(TAG, "Voice plugin binder died unexpectedly")
        handleDisconnection()
    }

    private var lastLoggedModelState: Pair<String, Int?>? = null

    private fun handleDisconnection(releaseBinding: Boolean = true) {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            val staleBinder = engine?.asBinder() ?: return
            mainHandler.post {
                if (engine?.asBinder() === staleBinder) {
                    handleDisconnection(releaseBinding)
                }
            }
            return
        }
        cancelScheduledUnbind()
        // A dead or failing plugin keeps its bindings, and BIND_AUTO_CREATE lets Android restart it in the
        // background with nothing to unbind it later. Release them; the next voice input binds again.
        if (releaseBinding && (isBound || isConnecting)) {
            try { context.unbindService(connection) } catch (e: Exception) { Log.w(TAG, "Voice plugin was not bound", e) }
        }
        if (isBoosted) {
            isBoosted = false
            try { context.unbindService(boostConnection) } catch (e: Exception) { }
        }
        engine = null
        isBound = false
        isConnecting = false
        deathRecipientRegistered = false
        lastLoggedModelState = null
        connectionListener?.onPluginDisconnected()
    }

    fun getPluginPackageName(): String = resolveServiceComponent().packageName

    private fun resolveServiceComponent(): ComponentName {
        val useDebugStub = BuildConfig.DEBUG &&
                context.prefs().getBoolean(VoiceConstants.PREF_USE_DEBUG_VOICE_STUB, false)

        if (useDebugStub) {
            return ComponentName(
                context.packageName,
                "helium314.keyboard.latin.voice.DebugVoiceEngineService"
            )
        }

        if (BuildConfig.DEBUG) {
            val debugComponent = ComponentName(
                "com.leanbitlab.leantype.voice.offline.debug",
                "com.leanbitlab.leantype.voice.offline.VoiceEngineService"
            )
            val debugIntent = Intent().apply { component = debugComponent }
            if (context.packageManager.queryIntentServices(debugIntent, 0).isNotEmpty()) {
                return debugComponent
            }
        }

        return ComponentName(
            "com.leanbitlab.leantype.voice.offline",
            "com.leanbitlab.leantype.voice.offline.VoiceEngineService"
        )
    }

    fun getInfo(): VoiceEngineInfo? {
        return try {
            engine?.info
        } catch (e: DeadObjectException) {
            Log.e(TAG, "Voice plugin service died in getInfo", e)
            handleDisconnection()
            null
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to get plugin info", e)
            null
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get plugin info", e)
            null
        }
    }

    fun getModelState(engineType: String): ModelState? {
        return try {
            val state = engine?.getModelState(engineType)
            if (lastLoggedModelState?.first != engineType || lastLoggedModelState?.second != state?.state) {
                lastLoggedModelState = Pair(engineType, state?.state)
                Log.i(TAG, "getModelState for $engineType: ${state?.state} (${state?.message})")
            }
            state
        } catch (e: DeadObjectException) {
            Log.e(TAG, "Voice plugin service died in getModelState", e)
            handleDisconnection()
            null
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to get model state for $engineType", e)
            null
        } catch (e: Exception) {
            Log.e(TAG, "Failed to get model state for $engineType", e)
            null
        }
    }

    fun importModelSafely(request: ModelImportRequest) {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            bindAndImport(request)
        }
    }

    suspend fun getOrAwaitEngine(timeoutMs: Long = 5000L): IVoiceEngine? {
        if (isPluginConnected()) return engine
        if (!isPluginInstalled()) return null

        bindIfNeeded()
        return withTimeoutOrNull(timeoutMs) {
            while (!isPluginConnected()) {
                delay(50L)
            }
            engine
        }
    }

    /** The bind state belongs to the main thread, the import runs on IO. */
    private fun scheduleIdleUnbindAfterImport() {
        mainHandler.post { unbindAfterDelay(IMPORT_UNBIND_DELAY_MS) }
    }

    suspend fun bindAndImport(request: ModelImportRequest): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        // a plugin that was already connected stays under the normal keep-loaded policy
        val wasConnected = isPluginConnected()
        val eng = getOrAwaitEngine()
        if (eng == null) {
            Log.e(TAG, "bindAndImport: unable to connect to voice plugin")
            try { request.file.close() } catch (_: Exception) {}
            // the bind may still be in progress, do not leave it open
            if (!wasConnected) scheduleIdleUnbindAfterImport()
            return@withContext false
        }

        return@withContext try {
            eng.importModel(request)
            Log.i(TAG, "bindAndImport: oneway importModel dispatched successfully")
            scheduleIdleUnbindAfterImport()
            true
        } catch (e: DeadObjectException) {
            Log.e(TAG, "Voice plugin service died in importModel", e)
            handleDisconnection()
            false
        } catch (e: RemoteException) {
            Log.e(TAG, "importModel oneway dispatch failed", e)
            if (!wasConnected) scheduleIdleUnbindAfterImport()
            false
        } catch (e: Exception) {
            Log.e(TAG, "importModel failed", e)
            if (!wasConnected) scheduleIdleUnbindAfterImport()
            false
        } finally {
            try { request.file.close() } catch (_: Exception) {}
        }
    }

    /** How an import ended, as far as the plugin tells */
    sealed class ImportResult {
        object Ready : ImportResult()
        data class Failed(val reason: String) : ImportResult()
        /** the plugin process ended during the import: a crash or not enough memory */
        object PluginStopped : ImportResult()
        object TimedOut : ImportResult()
        object NotConnected : ImportResult()
        /** an older plugin that does not report its imports: only the dispatch is known */
        object Unconfirmed : ImportResult()
    }

    private data class ImportNote(val done: Int, val importing: Boolean, val failure: String?)

    /** Plugins that report imports add "[imports=N; importing|last=ok|last=failed: reason]" to the state message */
    private fun importNote(state: ModelState?): ImportNote? {
        val match = IMPORT_NOTE.find(state?.message ?: return null) ?: return null
        val status = match.groupValues[2]
        return ImportNote(
            done = match.groupValues[1].toIntOrNull() ?: return null,
            importing = status == "importing",
            failure = if (status.startsWith("last=failed: ")) status.removePrefix("last=failed: ") else null
        )
    }

    /**
     * Imports a model and waits until the plugin has copied and test-loaded it. The binding is kept
     * meanwhile: unbound, Android may end the plugin in the middle of a large import.
     */
    suspend fun importAndConfirm(request: ModelImportRequest): ImportResult = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val wasConnected = isPluginConnected()
        val eng = getOrAwaitEngine()
        if (eng == null) {
            try { request.file.close() } catch (_: Exception) {}
            if (!wasConnected) scheduleIdleUnbindAfterImport()
            return@withContext ImportResult.NotConnected
        }
        val binder = eng.asBinder()
        val before = try {
            importNote(eng.getModelState(VoiceConstants.ENGINE_WHISPER))
        } catch (e: SecurityException) {
            // the plugin refuses this keyboard (e.g. signed with another key): the import would be refused too
            Log.e(TAG, "Voice plugin refused the call", e)
            try { request.file.close() } catch (_: Exception) {}
            if (!wasConnected) scheduleIdleUnbindAfterImport()
            return@withContext ImportResult.NotConnected
        } catch (_: Exception) {
            null
        }
        try {
            eng.importModel(request)
        } catch (e: DeadObjectException) {
            Log.e(TAG, "Voice plugin service died in importModel", e)
            handleDisconnection()
            return@withContext ImportResult.PluginStopped
        } catch (e: Exception) {
            Log.e(TAG, "importModel failed", e)
            if (!wasConnected) scheduleIdleUnbindAfterImport()
            return@withContext ImportResult.NotConnected
        } finally {
            try { request.file.close() } catch (_: Exception) {}
        }
        if (before == null) {
            scheduleIdleUnbindAfterImport()
            return@withContext ImportResult.Unconfirmed
        }
        // an import still running in the plugin finishes first: ours is the one after it
        val target = before.done + if (before.importing) 2 else 1
        importsWaiting.incrementAndGet()
        try {
            val deadline = System.currentTimeMillis() + IMPORT_CONFIRM_TIMEOUT_MS
            while (System.currentTimeMillis() < deadline) {
                delay(1000L)
                mainHandler.post { cancelScheduledUnbind() }
                // another binder means the plugin was started anew: its process ended meanwhile
                val current = engine
                if (current == null || current.asBinder() !== binder) return@withContext ImportResult.PluginStopped
                val note = try {
                    importNote(current.getModelState(VoiceConstants.ENGINE_WHISPER))
                } catch (e: DeadObjectException) {
                    handleDisconnection()
                    return@withContext ImportResult.PluginStopped
                } catch (e: Exception) {
                    null
                } ?: continue
                if (note.importing || note.done < target) continue
                Log.i(TAG, "model import finished: ${if (note.failure == null) "ready" else "failed"}")
                return@withContext if (note.failure == null) ImportResult.Ready else ImportResult.Failed(note.failure)
            }
            ImportResult.TimedOut
        } finally {
            if (importsWaiting.decrementAndGet() == 0 && unbindAfterImport) {
                unbindAfterImport = false
                mainHandler.post { unbind() }
            } else {
                scheduleIdleUnbindAfterImport()
            }
        }
    }

    fun unloadModel(engineType: String) {
        try {
            engine?.unloadModel(engineType)
        } catch (e: DeadObjectException) {
            Log.e(TAG, "Voice plugin service died in unloadModel", e)
            handleDisconnection()
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to unload model $engineType", e)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to unload model $engineType", e)
        }
    }

    fun deleteModel(engineType: String) {
        try {
            engine?.deleteModel(engineType)
        } catch (e: DeadObjectException) {
            Log.e(TAG, "Voice plugin service died in deleteModel", e)
            handleDisconnection()
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to delete model $engineType", e)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to delete model $engineType", e)
        }
    }

    fun startSession(
        config: VoiceSessionConfig,
        audioInput: android.os.ParcelFileDescriptor,
        callback: IVoiceCallback
    ): Boolean {
        cancelScheduledUnbind()
        return try {
            engine?.startSession(config, audioInput, callback)
            true
        } catch (e: DeadObjectException) {
            Log.e(TAG, "Voice plugin service died in startSession", e)
            handleDisconnection()
            false
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to start voice session", e)
            false
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start voice session", e)
            false
        }
    }

    fun stopSession() {
        try {
            engine?.stopSession()
        } catch (e: DeadObjectException) {
            Log.e(TAG, "Voice plugin service died in stopSession", e)
            handleDisconnection()
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to stop session", e)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to stop session", e)
        }
    }

    fun cancelSession() {
        try {
            engine?.cancelSession()
        } catch (e: DeadObjectException) {
            Log.e(TAG, "Voice plugin service died in cancelSession", e)
            handleDisconnection()
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to cancel session", e)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to cancel session", e)
        }
    }

    fun release() {
        try {
            engine?.release()
        } catch (e: DeadObjectException) {
            Log.e(TAG, "Voice plugin service died in release", e)
        } catch (e: RemoteException) {
            Log.e(TAG, "Failed to release voice engine", e)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to release voice engine", e)
        } finally {
            unbind()
        }
    }

    companion object {
        private const val VOICE_PLUGIN_CERTIFICATE = "c537f49420355ff10423355bb7345caf83ca844d6416e364c53ca3db4494f119"
        private const val TAG = "VoicePluginManager"
        private const val IMPORT_UNBIND_DELAY_MS = 30_000L
        private const val IMPORT_CONFIRM_TIMEOUT_MS = 10 * 60_000L
        private val IMPORT_NOTE = Regex("""\[imports=(\d+)(?:; ([^\]]*))?\]""")
        private const val UNBIND_RETRY_DELAY_MS = 15_000L
    }
}
