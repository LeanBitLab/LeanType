// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.ServiceConnection
import android.os.Looper
import android.os.ParcelFileDescriptor
import com.leanbitlab.leantype.voice.IVoiceCallback
import com.leanbitlab.leantype.voice.IVoiceEngine
import com.leanbitlab.leantype.voice.ModelImportRequest
import com.leanbitlab.leantype.voice.ModelState
import com.leanbitlab.leantype.voice.VoiceConstants
import com.leanbitlab.leantype.voice.VoiceEngineInfo
import com.leanbitlab.leantype.voice.VoiceSessionConfig
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.LatinIME
import helium314.keyboard.latin.utils.prefs
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Transcribing while speaking: by the plugin if the model can do it, else in pieces */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class VoiceLiveTest {
    private class FakeBindContext(base: Context) : ContextWrapper(base) {
        lateinit var connection: ServiceConnection
        override fun getApplicationContext(): Context = this
        override fun createDeviceProtectedStorageContext(): Context = this
        override fun bindService(service: Intent, conn: ServiceConnection, flags: Int): Boolean {
            if (!::connection.isInitialized) connection = conn
            return true
        }
        override fun unbindService(conn: ServiceConnection) = Unit
    }

    private class FakeEngine(private val contract: Int) : IVoiceEngine.Stub() {
        val sessions = ArrayList<VoiceSessionConfig>()
        override fun getInfo() = VoiceEngineInfo(contract, "", "", false, true, false)
        override fun getModelState(engineType: String?): ModelState? = null
        override fun importModel(request: ModelImportRequest?) = Unit
        override fun unloadModel(engineType: String?) = Unit
        override fun deleteModel(engineType: String?) = Unit
        override fun startSession(config: VoiceSessionConfig, audioInput: ParcelFileDescriptor?, callback: IVoiceCallback) {
            sessions += config
            callback.onSessionStarted()
        }
        override fun stopSession() = Unit
        override fun cancelSession() = Unit
        override fun release() = Unit
    }

    private val app = RuntimeEnvironment.getApplication()

    /** The sessions the plugin got right after the start of a dictation in English */
    private fun start(contract: Int, model: String, whileSpeaking: Boolean): List<VoiceSessionConfig> {
        shadowOf(app).grantPermissions(
            Manifest.permission.RECORD_AUDIO, "${BuildConfig.APPLICATION_ID}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        )
        val latinIME = Robolectric.setupService(LatinIME::class.java)
        latinIME.prefs().edit()
            .putString(VoiceConstants.PREF_VOICE_PROVIDER, VoiceConstants.VOICE_PROVIDER_OFFLINE)
            .putString(VoiceConstants.PREF_VOICE_LANGUAGE, "en")
            .putString(VoiceModelRegistry.installedModelKey(VoiceConstants.ENGINE_WHISPER), model)
            .putBoolean(VoiceConstants.PREF_VOICE_TRANSCRIBE_WHILE_SPEAKING, whileSpeaking).commit()
        val context = FakeBindContext(app)
        val pluginManager = VoicePluginManager(context, checkSignature = false)
        pluginManager.bindIfNeeded()
        val engine = FakeEngine(contract)
        context.connection.onServiceConnected(ComponentName("com.leanbitlab.leantype.voice.offline", "VoiceEngineService"), engine)
        val voice = VoiceInputManager(latinIME, pluginManager)
        voice.startVoice()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(VoiceInputManager.VoiceState.RECORDING, voice.getState())
        voice.cancelVoice()
        return engine.sessions
    }

    @Test fun `TinyASR gets the whole dictation live`() {
        assertEquals(listOf(VoiceConstants.MODE_FAST), start(2, "tinyasr-en-es-it-pt", true).map { it.mode })
    }

    @Test fun `without the setting the text comes at the end`() {
        assertEquals(listOf(VoiceConstants.MODE_ACCURATE), start(2, "tinyasr-en-es-it-pt", false).map { it.mode })
    }

    @Test fun `Whisper and older plugins get pieces`() {
        assertTrue(start(2, "whisper-tiny-q5_1", true).isEmpty())
        assertTrue(start(1, "tinyasr-en-es-it-pt", true).isEmpty())
    }

    @Test fun `next to Whisper only the languages of a TinyASR model are live`() {
        val prefs = app.getSharedPreferences("live", Context.MODE_PRIVATE)
        prefs.edit().putString(VoiceModelRegistry.installedModelKey(VoiceConstants.ENGINE_WHISPER), "whisper-tiny-q5_1")
            .putString(VoiceModelRegistry.installedModelKey("tinyasr-fr-de"), "tinyasr-fr-de").commit()
        assertTrue(VoiceModelRegistry.canTranscribeLive(prefs, "de-AT", 2))
        assertFalse(VoiceModelRegistry.canTranscribeLive(prefs, "en-US", 2))
        assertFalse(VoiceModelRegistry.canTranscribeLive(prefs, "auto", 2))
    }
}
