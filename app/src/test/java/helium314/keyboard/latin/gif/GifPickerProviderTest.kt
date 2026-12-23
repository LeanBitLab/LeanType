// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.gif

import android.content.Context
import android.os.Looper
import android.view.ContextThemeWrapper
import android.view.LayoutInflater
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import com.leanbitlab.leantype.gif.Contract
import com.leanbitlab.leantype.gif.IGifEngine
import com.leanbitlab.leantype.gif.ProviderInfo
import helium314.keyboard.latin.R
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.prefs
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import java.util.concurrent.CountDownLatch
import kotlin.test.Test
import kotlin.test.assertEquals

/** The plugin answers on another thread, maybe after the panel was closed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class GifPickerProviderTest {
    private val context = ContextThemeWrapper(ApplicationProvider.getApplicationContext<Context>(), R.style.platformActivityTheme)
    private val asked = CountDownLatch(1)
    private val answer = CountDownLatch(1)

    private fun field(target: Any, name: String) = target.javaClass.getDeclaredField(name).apply { isAccessible = true }

    private fun loadingPicker(): GifPickerView {
        context.prefs().edit(commit = true) { putString(Settings.PREF_GIF_PROVIDER, "klipy") }
        Settings.init(context)
        val picker = LayoutInflater.from(context).inflate(R.layout.gif_picker_view, null) as GifPickerView
        val manager = GifPluginManager.get(context)
        val provider = ProviderInfo("klipy", "Klipy", Contract.KINDS_GIF, 0, emptyList(), true, true, "")
        val engine = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(IGifEngine::class.java)) { _, method, _ ->
            if (method.name != "listProviders") return@newProxyInstance null
            asked.countDown()
            answer.await()
            listOf(provider)
        }
        field(manager, "engineRef").set(manager, engine)
        @Suppress("UNCHECKED_CAST")
        (field(manager, "_state").get(manager) as MutableStateFlow<GifPluginManager.State>).value = GifPluginManager.State.CONNECTED
        field(picker, "opened").set(picker, true)
        GifPickerView::class.java.getDeclaredMethod("reload", Boolean::class.java).apply { isAccessible = true }.invoke(picker, false)
        shadowOf(Looper.getMainLooper()).idle()
        asked.await()
        return picker
    }

    private fun provider(picker: GifPickerView): Any? {
        answer.countDown()
        repeat(10) {
            Thread.sleep(50)
            shadowOf(Looper.getMainLooper()).idle()
        }
        return field(picker, "activeProviderId").get(picker)
    }

    @Test fun `the answer is used`() = assertEquals("klipy", provider(loadingPicker()))

    @Test fun `an answer after closing is not used`() {
        val picker = loadingPicker()
        picker.close()
        assertEquals("", provider(picker))
    }
}
