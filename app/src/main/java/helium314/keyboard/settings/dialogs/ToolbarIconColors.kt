// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.keyboard.KeyboardTheme
import helium314.keyboard.keyboard.internal.KeyboardIconsSet
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.flavorExcludedKeys
import helium314.keyboard.latin.utils.getEnabledToolbarKeys
import helium314.keyboard.latin.utils.getPinnedToolbarKeys
import helium314.keyboard.latin.utils.prefs
import helium314.keyboard.latin.utils.readToolbarIconColors
import helium314.keyboard.latin.utils.writeToolbarIconColors
import helium314.keyboard.settings.screens.GetIcon

@Composable
internal fun ToolbarIconColors(filter: (String) -> Boolean, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = ctx.prefs()
    val actions = remember(ctx) {
        KeyboardIconsSet.instance.loadIcons(ctx)
        // Show visible actions first, including any replacement icons.
        (getPinnedToolbarKeys(prefs) + getEnabledToolbarKeys(prefs) + ToolbarKey.entries)
            .distinct().filter { it !in flavorExcludedKeys && filter(it.name) }
    }
    var colors by remember(prefs) { mutableStateOf(readToolbarIconColors(prefs)) }
    var selected by rememberSaveable { mutableStateOf<ToolbarKey?>(null) }

    ThreeButtonAlertDialog(
        onDismissRequest = onDismiss,
        onConfirmed = onDismiss,
        title = { Text(stringResource(R.string.toolbar_icon_colors)) },
        content = {
            LazyColumn {
                items(actions, key = { it.name }) { action ->
                    Row(
                        Modifier.fillMaxWidth().clickable { selected = action }.padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val tint = colors[action.name]?.let { Color(it) } ?: LocalContentColor.current
                        CompositionLocalProvider(LocalContentColor provides tint) {
                            KeyboardIconsSet.instance.GetIcon(action.name)
                        }
                        Text(toolbarKeyLabel(action, ctx), Modifier.padding(start = 8.dp))
                    }
                }
            }
        }
    )
    val item = selected ?: return
    fun update(tint: Int?) {
        selected = null
        if (colors[item.name] == tint) return
        colors = if (tint == null) colors - item.name else colors + (item.name to tint)
        writeToolbarIconColors(prefs, colors)
        KeyboardSwitcher.getInstance().setThemeNeedsReload()
    }
    val initialColor = remember(item) {
        colors[item.name] ?: KeyboardTheme.getColorsForCurrentTheme(ctx).get(ColorType.TOOL_BAR_KEY)
    }
    ColorPickerDialog(
        onDismissRequest = { selected = null },
        initialColor = initialColor,
        title = toolbarKeyLabel(item, ctx),
        showDefault = item.name in colors,
        onDefault = { update(null) },
        onConfirmed = { update(it) }
    )
}
