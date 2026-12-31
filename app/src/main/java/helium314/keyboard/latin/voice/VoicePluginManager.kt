// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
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
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class VoicePluginManager(
    private val context: Context,
    // the plugin hears what is dictated: release builds only use the official one. A parameter for tests
    private val checkSignature: Boolean = !BuildConfig.DEBUG,
) : IBinder.DeathRecipient {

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

    /** Also true while the phone hides the plugin's service, see [serviceIntents]: then [bindIfNeeded] fails */
    fun isPluginInstalled(): Boolean = try {
        context.packageManager.getPackageInfo(getPluginPackageName(), 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    private fun isServiceFound(intent: Intent) = context.packageManager.queryIntentServices(intent, 0).isNotEmpty()

    /**
     * The ways to reach the plugin service, preferred one first. Some phones report that the service does not exist
     * when asked for its name, although it is installed (voice plugin issue 12), so also ask by action.
     */
    private fun serviceIntents(): List<Intent> {
        val component = resolveServiceComponent()
        return listOf(Intent().setComponent(component), Intent(SERVICE_ACTION).setPackage(component.packageName))
    }

    private fun serviceIntent(): Intent = serviceIntents().let { all -> all.firstOrNull(::isServiceFound) ?: all.first() }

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

    /** Why the last [bindIfNeeded] or [bindAndImport] failed, shown to the user */
    var bindError = ""
        private set

    fun bindIfNeeded(): Boolean {
        cancelScheduledUnbind()
        if (isPluginConnected()) return true
        // the connection listener is told when the pending bind finishes
        if (isConnecting) return true

        val component = resolveServiceComponent()
        if (checkSignature) {
            // empty if the plugin is not installed
            val certificates = SigningCerts.sha256Digests(context.packageManager, component.packageName)
            if (VOICE_PLUGIN_CERTIFICATE !in certificates) {
                bindError = if (certificates.isEmpty()) context.getString(R.string.voice_plugin_not_installed)
                    else "Voice plugin rejected: not signed by LeanBitLab"
                Log.w(TAG, "$bindError (${pluginState(component.packageName)})")
                return false
            }
        }
        isConnecting = true
        bindError = ""
        val flags = Context.BIND_AUTO_CREATE or Context.BIND_NOT_FOREGROUND
        val success = serviceIntents().any { intent ->
            Log.i(TAG, "Binding to voice plugin service: ${intent.component ?: intent.action}")
            val bound = try {
                context.bindService(intent, connection, flags)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to bind to voice plugin service", e)
                false
            }
            // a refused bind still has to be released
            if (!bound) try { context.unbindService(connection) } catch (e: Exception) { }
            bound
        }

        if (!success) {
            isConnecting = false
            bindError = when {
                !isPluginInstalled() -> context.getString(R.string.voice_plugin_not_installed)
                // voice plugin issue 12: Motorola's battery manager hides the service until it is turned off
                serviceIntents().none(::isServiceFound) && Build.MANUFACTURER.equals("motorola", ignoreCase = true) ->
                    "Your phone hides the voice plugin from LeanType. Turn off \"Manage background apps\" in Settings > Battery."
                else -> "Android refused to start the voice plugin. Restart the phone or reinstall the plugin."
            }
            Log.e(TAG, "bindService failed: $bindError (${pluginState(component.packageName)})")
        }
        return success
    }

    /** For the log of a failed connection: what Android says about the plugin */
    private fun pluginState(packageName: String): String {
        val app = try {
            context.packageManager.getApplicationInfo(packageName, 0)
        } catch (e: Exception) {
            return "package not found"
        }
        val pm = context.packageManager
        val (byName, byAction) = serviceIntents()
        val anyState = PackageManager.MATCH_DISABLED_COMPONENTS or
            PackageManager.MATCH_DIRECT_BOOT_AWARE or PackageManager.MATCH_DIRECT_BOOT_UNAWARE
        val services = try {
            pm.getPackageInfo(packageName, PackageManager.GET_SERVICES or anyState).services?.map { "${it.name} enabled=${it.enabled}" }
        } catch (e: Exception) {
            e.toString()
        }
        val state = try {
            pm.getComponentEnabledSetting(byName.component!!).toString()
        } catch (e: Exception) {
            e.toString()
        }
        return "service found by name=${isServiceFound(byName)}, by action=${isServiceFound(byAction)}, " +
            "in any state=${pm.queryIntentServices(byName, anyState).isNotEmpty()}, component state=$state, services=$services, " +
            "enabled=${app.enabled}, stopped=${app.flags and ApplicationInfo.FLAG_STOPPED != 0}"
    }

    // The plugin is bound without foreground priority, which saves battery while it waits, but then Android
    // gives it less CPU and recognition takes about twice as long. While dictating, a second binding with
    // normal priority raises it (Android uses the higher one); it is removed when the dictation ends.
    private var isBoosted = false
    private val boostConnection = HoldConnection()

    /** Only keeps the plugin running, calls go through [connection] */
    private class HoldConnection : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {}
        override fun onServiceDisconnected(name: ComponentName?) {}
    }

    /** Normal priority for the plugin while [active] (recording and recognizing), see [boostConnection] */
    fun setDictationPriority(active: Boolean) {
        if (active == isBoosted) return
        if (active) {
            if (!isBound) return
            isBoosted = try {
                context.bindService(serviceIntent(), boostConnection, Context.BIND_AUTO_CREATE)
            } catch (e: Exception) {
                Log.w(TAG, "Could not raise the priority of the voice plugin", e)
                false
            }
        } else {
            isBoosted = false
            try { context.unbindService(boostConnection) } catch (e: Exception) { }
        }
    }

    fun unbind() {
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

    private val loggedModelStates = java.util.concurrent.ConcurrentHashMap<String, Int>()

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
        loggedModelStates.clear()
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
            if (loggedModelStates.put(engineType, state?.state ?: -1) != (state?.state ?: -1)) {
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

    /** Of the main model, or of one for a language if the main one isn't ready */
    fun getAnyModelState(): ModelState? {
        val main = getModelState(VoiceConstants.ENGINE_WHISPER)
        if (main == null || main.state == ModelState.STATE_READY) return main
        val packs = VoiceModelRegistry.installedPacks(context.prefs()).mapNotNull { getModelState(it.id) }
        return packs.firstOrNull { it.state == ModelState.STATE_READY } ?: main
    }

    fun importModelSafely(request: ModelImportRequest) {
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            bindAndImport(request)
        }
    }

    suspend fun getOrAwaitEngine(timeoutMs: Long = 5000L): IVoiceEngine? {
        if (isPluginConnected()) return engine
        if (!isPluginInstalled() || !bindIfNeeded()) return null

        return withTimeoutOrNull(timeoutMs) {
            while (!isPluginConnected()) {
                delay(50L)
            }
            engine
        }
    }

    /** The bind state belongs to the main thread, the import runs on IO. */
    private fun scheduleIdleUnbindAfterImport() {
        // waits while dictating, a dictation may have started during the import
        mainHandler.post { unbindAfterDelay(IMPORT_UNBIND_DELAY_MS, canUnbind = { !isBoosted }) }
    }

    /**
     * Imports a model and waits for the result. The result is only known here: callers should not be cancellable,
     * or the plugin loses its hold and may be frozen while it copies.
     */
    suspend fun bindAndImport(request: ModelImportRequest): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        // a plugin that was already connected stays under the normal keep-loaded policy
        val wasConnected = isPluginConnected()
        bindError = ""
        val eng = getOrAwaitEngine()
        if (eng == null) {
            Log.e(TAG, "bindAndImport: unable to connect to voice plugin")
            try { request.file.close() } catch (_: Exception) {}
            // the bind may still be in progress, do not leave it open
            if (!wasConnected) scheduleIdleUnbindAfterImport()
            return@withContext false
        }

        // the normal binding may end during the import, and Android can freeze a plugin without one
        val importConnection = HoldConnection()
        val app = context.applicationContext
        try {
            app.bindService(serviceIntent(), importConnection, Context.BIND_AUTO_CREATE)
        } catch (e: Exception) {
            Log.w(TAG, "Could not hold the voice plugin for the import", e)
        }
        var holdAfterResult = false
        return@withContext try {
            // importModel is one-way, so a plugin refusing this keyboard goes unnoticed: ask something that answers first
            val before = eng.getModelState(request.engineType)
            eng.importModel(request)
            Log.i(TAG, "bindAndImport: oneway importModel dispatched successfully")
            // plugins up to 1.0.7 don't report the import: a result may be about the old model while they still copy
            val reportsImports = importCount(before) != null
            holdAfterResult = !reportsImports
            val imported = withTimeoutOrNull(if (reportsImports) IMPORT_TIMEOUT_MS else IMPORT_TIMEOUT_OLD_PLUGIN_MS) {
                var result: Boolean? = null
                while (result == null) {
                    delay(IMPORT_POLL_DELAY_MS)
                    result = importResult(before, eng.getModelState(request.engineType))
                }
                result
            }
            Log.i(TAG, "bindAndImport: imported=$imported")
            scheduleIdleUnbindAfterImport()
            imported ?: false
        } catch (e: CancellationException) {
            scheduleIdleUnbindAfterImport()
            throw e
        } catch (e: DeadObjectException) {
            Log.e(TAG, "Voice plugin service died in importModel", e)
            handleDisconnection()
            false
        } catch (e: SecurityException) {
            bindError = "Voice plugin refused this keyboard: the two are not signed to work together"
            Log.e(TAG, bindError, e)
            if (!wasConnected) scheduleIdleUnbindAfterImport()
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
            mainHandler.postDelayed({
                try { app.unbindService(importConnection) } catch (e: Exception) { Log.w(TAG, "Import hold was not bound", e) }
            }, if (holdAfterResult) IMPORT_HOLD_OLD_PLUGIN_MS else 0L)
            try { request.file.close() } catch (_: Exception) {}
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
        val engine = engine ?: return false // disconnected meanwhile
        return try {
            engine.startSession(config, audioInput, callback)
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
        private const val SERVICE_ACTION = "com.leanbitlab.leantype.voice.offline.ENGINE"
        private const val IMPORT_UNBIND_DELAY_MS = 30_000L
        private const val UNBIND_RETRY_DELAY_MS = 15_000L
        private const val IMPORT_POLL_DELAY_MS = 300L
        private const val IMPORT_TIMEOUT_MS = 10 * 60_000L
        // these never report a failed first import, and the user waits behind a dialog
        private const val IMPORT_TIMEOUT_OLD_PLUGIN_MS = 2 * 60_000L
        private const val IMPORT_HOLD_OLD_PLUGIN_MS = 5 * 60_000L

        /** How many imports the plugin has been sent since it started, null if it does not tell */
        private fun importCount(state: ModelState?): Int? =
            state?.message?.substringAfterLast("imports=", "")?.toIntOrNull()

        /** Whether an import worked, from the plugin's state [before] it and [now]; null while there is no result */
        internal fun importResult(before: ModelState?, now: ModelState?): Boolean? {
            val count = importCount(now)
            if (count != null && count == importCount(before)) return null // the import has not arrived yet
            return when (now?.state) {
                ModelState.STATE_READY -> true
                // without a count it may still be the error from before
                ModelState.STATE_ERROR -> if (count == null && before?.state == ModelState.STATE_ERROR) null else false
                // with a count: imported and deleted meanwhile
                ModelState.STATE_MISSING -> if (count == null) null else false
                else -> null
            }
        }
    }
}
