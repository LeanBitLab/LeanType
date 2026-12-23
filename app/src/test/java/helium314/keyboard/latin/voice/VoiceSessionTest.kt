// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.Looper
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.LatinIME
import com.leanbitlab.leantype.voice.VoiceConstants
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.voice.VoiceInputManager.VoiceState
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import kotlin.test.assertEquals

/** Offline dictation with transcribing while speaking, and a plugin that was connected before */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class VoiceSessionTest {
    private class FakeBindContext(base: Context) : ContextWrapper(base) {
        lateinit var connection: ServiceConnection
        override fun getApplicationContext(): Context = this
        override fun createDeviceProtectedStorageContext(): Context = this
        override fun bindService(service: Intent, conn: ServiceConnection, flags: Int): Boolean {
            if (!::connection.isInitialized) connection = conn // a later one only raises the priority
            return true
        }
        override fun unbindService(conn: ServiceConnection) = Unit
    }

    private val plugin = ComponentName("com.leanbitlab.leantype.voice.offline", "VoiceEngineService")
    private lateinit var pluginContext: FakeBindContext
    private lateinit var voice: VoiceInputManager
    private var idleCalls = 0

    @Before fun setUp() {
        val app = RuntimeEnvironment.getApplication()
        shadowOf(app).grantPermissions(
            Manifest.permission.RECORD_AUDIO, "${BuildConfig.APPLICATION_ID}.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION"
        )
        val latinIME = Robolectric.setupService(LatinIME::class.java)
        latinIME.prefs().edit()
            .putString(VoiceConstants.PREF_VOICE_PROVIDER, VoiceConstants.VOICE_PROVIDER_OFFLINE)
            .putBoolean(VoiceConstants.PREF_VOICE_TRANSCRIBE_WHILE_SPEAKING, true).commit()
        pluginContext = FakeBindContext(app)
        val pluginManager = VoicePluginManager(pluginContext, checkSignature = false)
        pluginManager.bindIfNeeded()
        pluginContext.connection.onServiceConnected(plugin, Binder())
        voice = VoiceInputManager(latinIME, pluginManager).apply { onOfflineSessionIdle = { idleCalls++ } }
        voice.startVoice()
        idle()
        assertEquals(VoiceState.RECORDING, voice.getState())
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test fun `a crash of the connected plugin ends the dictation`() {
        pluginContext.connection.onServiceDisconnected(plugin)
        idle()
        assertEquals(VoiceState.ERROR, voice.getState())
    }

    @Test fun `the timer to unload the model starts after the last piece`() {
        assertEquals(0, idleCalls)
        voice.stopVoice()
        idle()
        assertEquals(VoiceState.IDLE, voice.getState())
        assertEquals(1, idleCalls)
    }

    @Test fun `without smart punctuation numbers, times and addresses stay`() {
        for ((text, expected) in listOf(
            "Hi, meet me at 10:30. Pay 1,000.50!" to "Hi meet me at 10:30 Pay 1,000.50",
            "See example.com, or: 192.168.1.1?" to "See example.com or 192.168.1.1",
            "hello,world" to "helloworld", "Well... no; yes." to "Well no yes", ".5" to "5",
        )) assertEquals(expected, VoiceInputManager.stripSentencePunctuation(text))
    }
}
