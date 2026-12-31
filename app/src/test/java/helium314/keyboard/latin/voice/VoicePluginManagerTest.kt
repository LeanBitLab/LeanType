// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.voice

import kotlin.test.assertNull
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.IBinder
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.leanbitlab.leantype.voice.VoiceEngineInfo
import helium314.keyboard.latin.R
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBuild
import java.time.Duration
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class VoicePluginManagerTest {

    private class FakeBindContext(base: Context) : ContextWrapper(base) {
        var bindCalls = 0
        var unbindCalls = 0
        /** as on the phones of voice plugin issue 12: the service does not exist when asked for by name */
        var hideComponent = false
        /** as on Motorola phones with "Manage background apps": not found by action either */
        var hideService = false
        var lastConn: ServiceConnection? = null
        private var activeConn: ServiceConnection? = null

        override fun getApplicationContext(): Context = this

        override fun createDeviceProtectedStorageContext(): Context = this

        override fun bindService(service: Intent, conn: ServiceConnection, flags: Int): Boolean {
            bindCalls++
            if (hideService || hideComponent && service.component != null) return false
            lastConn = conn
            activeConn = conn
            return true
        }

        override fun unbindService(conn: ServiceConnection) {
            unbindCalls++
            if (activeConn === conn) {
                activeConn = null
            }
        }

        fun simulateConnected(binder: IBinder = Binder()) {
            lastConn?.onServiceConnected(
                ComponentName("com.leanbitlab.leantype.voice.offline", "VoiceEngineService"),
                binder
            )
        }
    }

    private lateinit var fakeContext: FakeBindContext
    private lateinit var manager: VoicePluginManager

    @Before
    fun setup() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        fakeContext = FakeBindContext(app)
        manager = VoicePluginManager(fakeContext, checkSignature = false)
    }

    @Test
    fun aPluginThatFailsTheSignatureCheckIsNotBound() {
        assertFalse(VoicePluginManager(fakeContext, checkSignature = true).bindIfNeeded())
        assertNull(fakeContext.lastConn)
    }

    @Test
    fun aServiceNotFoundByNameIsFoundAndBoundByAction() {
        fakeContext.hideComponent = true
        assertFalse(manager.isPluginInstalled())
        val service = ServiceInfo().apply {
            packageName = "com.leanbitlab.leantype.voice.offline"
            name = "com.leanbitlab.leantype.voice.offline.VoiceEngineService"
        }
        shadowOf(fakeContext.packageManager).addResolveInfoForIntent(
            Intent("com.leanbitlab.leantype.voice.offline.ENGINE").setPackage(service.packageName),
            ResolveInfo().apply { serviceInfo = service }
        )
        assertTrue(manager.bindIfNeeded())
        assertEquals(2, fakeContext.bindCalls)
        assertEquals(1, fakeContext.unbindCalls) // the refused one is released
        fakeContext.simulateConnected()
        assertTrue(manager.isPluginConnected())
    }

    @Test
    fun aMissingPluginIsReportedAsNotInstalled() {
        fakeContext.hideService = true
        assertFalse(manager.isPluginInstalled())
        assertFalse(manager.bindIfNeeded())
        assertEquals(fakeContext.getString(R.string.voice_plugin_not_installed), manager.bindError)
    }

    @Test
    fun anInstalledPluginWithHiddenServiceIsNotReportedAsNotInstalled() {
        fakeContext.hideService = true
        shadowOf(fakeContext.packageManager).installPackage(PackageInfo().apply {
            packageName = "com.leanbitlab.leantype.voice.offline"
        })
        assertTrue(manager.isPluginInstalled())
        assertFalse(manager.bindIfNeeded())
        assertTrue("reinstall the plugin" in manager.bindError, manager.bindError)

        ShadowBuild.setManufacturer("motorola")
        assertFalse(manager.bindIfNeeded())
        assertTrue("Manage background apps" in manager.bindError, manager.bindError)

        // an import fails at once instead of waiting for a connection
        assertNull(runBlocking { withTimeout(1000) { manager.getOrAwaitEngine() } })
    }

    @Test
    fun pluginProcessDeath_releasesBindingOnce() {
        assertTrue(manager.bindIfNeeded())
        fakeContext.simulateConnected()
        fakeContext.lastConn?.onServiceDisconnected(ComponentName("com.leanbitlab.leantype.voice.offline", "VoiceEngineService"))
        shadowOf(Looper.getMainLooper()).idle()
        // the binding is released, so Android does not restart the plugin in the background
        assertEquals(1, fakeContext.unbindCalls)
        assertFalse(manager.isPluginConnected())
        // nothing left to release later
        manager.unbind()
        assertEquals(1, fakeContext.unbindCalls)
    }

    @Test
    fun unbindAfterDelay_noopWhenNotBound() {
        manager.unbindAfterDelay(300_000L)
        assertFalse(manager.hasScheduledUnbind())
        assertEquals(0, fakeContext.unbindCalls)
    }

    @Test
    fun unbindAfterDelay_zeroUnbindsImmediately() {
        assertTrue(manager.bindIfNeeded())
        fakeContext.simulateConnected()
        assertTrue(manager.isPluginConnected())

        manager.unbindAfterDelay(0L)
        assertEquals(1, fakeContext.unbindCalls)
        assertFalse(manager.isPluginConnected())
        assertFalse(manager.hasScheduledUnbind())
    }

    @Test
    fun unbindAfterDelay_positiveWaitsUntilIdleDelayElapses() {
        assertTrue(manager.bindIfNeeded())
        fakeContext.simulateConnected()

        manager.unbindAfterDelay(60_000L)
        assertTrue(manager.hasScheduledUnbind())
        assertEquals(0, fakeContext.unbindCalls)
        assertTrue(manager.isPluginConnected())

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(59))
        assertEquals(0, fakeContext.unbindCalls)
        assertTrue(manager.isPluginConnected())

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(1, fakeContext.unbindCalls)
        assertFalse(manager.isPluginConnected())
        assertFalse(manager.hasScheduledUnbind())
    }

    @Test
    fun unbindAfterDelay_retriesWhileBusyInsteadOfGivingUp() {
        assertTrue(manager.bindIfNeeded())
        fakeContext.simulateConnected()
        var busy = true

        manager.unbindAfterDelay(60_000L) { !busy }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(61))
        // busy when it fired: still bound, and still scheduled to look again
        assertEquals(0, fakeContext.unbindCalls)
        assertTrue(manager.hasScheduledUnbind())

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(60))
        assertEquals(0, fakeContext.unbindCalls)

        busy = false
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(16))
        assertEquals(1, fakeContext.unbindCalls)
        assertFalse(manager.isPluginConnected())
        assertFalse(manager.hasScheduledUnbind())
    }

    @Test
    fun unbindAfterDelay_retryStopsWhenCancelled() {
        assertTrue(manager.bindIfNeeded())
        fakeContext.simulateConnected()

        manager.unbindAfterDelay(60_000L) { false }
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(61))
        manager.cancelScheduledUnbind()
        assertFalse(manager.hasScheduledUnbind())
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(5))
        assertEquals(0, fakeContext.unbindCalls)
    }

    @Test
    fun bindIfNeeded_cancelsPendingUnbind() {
        assertTrue(manager.bindIfNeeded())
        fakeContext.simulateConnected()

        manager.unbindAfterDelay(60_000L)
        assertTrue(manager.hasScheduledUnbind())

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(30))
        assertTrue(manager.bindIfNeeded())
        assertFalse(manager.hasScheduledUnbind())

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(60))
        assertEquals(0, fakeContext.unbindCalls)
        assertTrue(manager.isPluginConnected())
    }

    @Test
    fun unbindAfterDelay_negativeKeepsBoundAlways() {
        assertTrue(manager.bindIfNeeded())
        fakeContext.simulateConnected()

        manager.unbindAfterDelay(60_000L)
        assertTrue(manager.hasScheduledUnbind())

        manager.unbindAfterDelay(-1000L)
        assertFalse(manager.hasScheduledUnbind())

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(30))
        assertEquals(0, fakeContext.unbindCalls)
        assertTrue(manager.isPluginConnected())
    }

    @Test
    fun unbindAfterDelay_preserveExistingScheduleKeepsEarlierDeadline() {
        assertTrue(manager.bindIfNeeded())
        fakeContext.simulateConnected()

        manager.unbindAfterDelay(60_000L)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(45))
        manager.unbindAfterDelay(60_000L, preserveExistingSchedule = true)
        assertEquals(0, fakeContext.unbindCalls)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(15))
        assertEquals(1, fakeContext.unbindCalls)
    }

    @Test
    fun unbindAfterDelay_respectsCanUnbindGuard() {
        assertTrue(manager.bindIfNeeded())
        fakeContext.simulateConnected()

        var canUnbind = false
        manager.unbindAfterDelay(10_000L, canUnbind = { canUnbind })
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(10))
        assertEquals(0, fakeContext.unbindCalls)
        assertTrue(manager.isPluginConnected())

        canUnbind = true
        manager.unbindAfterDelay(0L, canUnbind = { canUnbind })
        assertEquals(1, fakeContext.unbindCalls)
    }

    @Test
    fun resolveMaxDurationSec_limitsUnlimitedUnlessPiecewiseAndDefaultsInvalid() {
        assertEquals(30, VoiceInputManager.resolveMaxDurationSec(null))
        assertEquals(30, VoiceInputManager.resolveMaxDurationSec("invalid"))
        assertEquals(30, VoiceInputManager.resolveMaxDurationSec("-5"))
        assertEquals(15, VoiceInputManager.resolveMaxDurationSec("15"))
        assertEquals(30, VoiceInputManager.resolveMaxDurationSec("30"))
        assertEquals(60, VoiceInputManager.resolveMaxDurationSec("60"))
        assertEquals(600, VoiceInputManager.resolveMaxDurationSec("600"))
        assertEquals(3600, VoiceInputManager.resolveMaxDurationSec("3600"))
        assertEquals(1800, VoiceInputManager.resolveMaxDurationSec("0"))
        assertEquals(0, VoiceInputManager.resolveMaxDurationSec("0", piecewise = true))
        assertEquals(600, VoiceInputManager.resolveMaxDurationSec("600", piecewise = true))
    }

    @Test
    fun shouldKeepScreenOnForVoice_requiresVisibleWindowAndActiveSpeechLease() {
        assertFalse(
            VoiceInputManager.shouldKeepScreenOnForVoice(
                state = VoiceInputManager.VoiceState.RECORDING,
                prefEnabled = false,
                isImeWindowVisible = true,
                isRecordingKeepAliveActive = true
            )
        )
        assertFalse(
            VoiceInputManager.shouldKeepScreenOnForVoice(
                state = VoiceInputManager.VoiceState.RECORDING,
                prefEnabled = true,
                isImeWindowVisible = false,
                isRecordingKeepAliveActive = true
            )
        )
        assertTrue(
            VoiceInputManager.shouldKeepScreenOnForVoice(
                state = VoiceInputManager.VoiceState.RECORDING,
                prefEnabled = true,
                isImeWindowVisible = true,
                isRecordingKeepAliveActive = true
            )
        )
        assertFalse(
            VoiceInputManager.shouldKeepScreenOnForVoice(
                state = VoiceInputManager.VoiceState.RECORDING,
                prefEnabled = true,
                isImeWindowVisible = true,
                isRecordingKeepAliveActive = false
            )
        )
        assertTrue(
            VoiceInputManager.shouldKeepScreenOnForVoice(
                state = VoiceInputManager.VoiceState.PROCESSING_FINAL,
                prefEnabled = true,
                isImeWindowVisible = true,
                isRecordingKeepAliveActive = false
            )
        )
        assertFalse(
            VoiceInputManager.shouldKeepScreenOnForVoice(
                state = VoiceInputManager.VoiceState.IDLE,
                prefEnabled = true,
                isImeWindowVisible = true,
                isRecordingKeepAliveActive = true
            )
        )
        assertTrue(VoiceInputManager.shouldKeepRecordingScreenOn(59_999L))
        assertFalse(VoiceInputManager.shouldKeepRecordingScreenOn(60_000L))
    }

    @Test
    fun binderDied_fromWorkerThreadMarshalsDisconnectToMainLooper() {
        assertTrue(manager.bindIfNeeded())
        fakeContext.simulateConnected()
        shadowOf(Looper.getMainLooper()).idle()

        var disconnectCallbacks = 0
        var callbackOnMainThread = false
        manager.setConnectionListener(object : VoicePluginManager.PluginConnectionListener {
            override fun onPluginConnected(info: VoiceEngineInfo?) {}
            override fun onPluginDisconnected() {
                disconnectCallbacks++
                callbackOnMainThread = Looper.myLooper() == Looper.getMainLooper()
            }
        })

        val worker = Thread { manager.binderDied() }
        worker.start()
        worker.join()

        assertEquals(0, disconnectCallbacks)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(1, disconnectCallbacks)
        assertTrue(callbackOnMainThread)
        assertFalse(manager.isPluginConnected())
    }
}
