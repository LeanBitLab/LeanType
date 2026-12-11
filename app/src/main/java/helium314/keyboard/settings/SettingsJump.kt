// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavController

/*
 * Jump from a long press in the settings search to the screen of a setting, which then scrolls to the
 * setting and highlights it. What the screen is asked to show,
 * belong to the back stack entry of that screen: nothing is written to the preferences, nothing is kept
 * in a global object, and it ends when the screen is left.
 */

private const val JUMP_TO = "settings_jump_to"

/** The nav controller of the settings, used by the search results to open the screen of a setting */
val LocalSettingsNavController = staticCompositionLocalOf<NavController?> { null }

/** Opens [destination] and asks it to show the setting [key] */
fun jumpToSetting(navController: NavController, destination: String, key: String) {
    navController.navigate(destination)
    navController.currentBackStackEntry?.savedStateHandle?.set(JUMP_TO, key)
}

/** State of the screen this is called in: null outside of the navigation (e.g. in a preview) */
@Composable
private fun screenState(): SavedStateHandle? = (LocalViewModelStoreOwner.current as? NavBackStackEntry)?.savedStateHandle

/** The setting this screen is asked to show, if any */
@Composable
internal fun jumpTarget(): String? {
    val state = screenState() ?: return null
    val target by state.getStateFlow<String?>(JUMP_TO, null).collectAsState()
    return target
}

/** Changes of this screen's jump state, for use outside of composition */
class JumpState internal constructor(private val state: SavedStateHandle?) {
    fun done() { state?.remove<String>(JUMP_TO) }
}

@Composable
fun jumpState() = JumpState(screenState())
