// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider

/**
 * The window of the settings dialogs: as wide as the screen allows, and above the keyboard, so a dialog with a text
 * field keeps its buttons visible. The dialog content must be able to shrink, by scrolling.
 * Of [properties], the dismiss and security settings are used.
 */
@Composable
fun DialogWindow(onDismissRequest: () -> Unit, properties: DialogProperties, content: @Composable () -> Unit) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(
            dismissOnBackPress = properties.dismissOnBackPress,
            dismissOnClickOutside = properties.dismissOnClickOutside,
            securePolicy = properties.securePolicy,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        )
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
            // before Android 11 the keyboard insets are only reported to windows that resize for it
            val view = LocalView.current
            SideEffect {
                @Suppress("DEPRECATION")
                (view.parent as? DialogWindowProvider)?.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            }
        }
        val dismiss by rememberUpdatedState(onDismissRequest)
        val dismissOnClickOutside by rememberUpdatedState(properties.dismissOnClickOutside)
        // the window covers the screen, so taps around the dialog don't count as outside of it by themselves
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) { detectTapGestures { if (dismissOnClickOutside) dismiss() } }
                .safeDrawingPadding()
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .pointerInput(Unit) { detectTapGestures { } }, // taps on the dialog itself stay in it
                propagateMinConstraints = true
            ) {
                content()
            }
        }
    }
}
