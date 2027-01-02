// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import helium314.keyboard.settings.keyCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.toColorInt
import com.github.skydoves.colorpicker.compose.AlphaSlider
import com.github.skydoves.colorpicker.compose.BrightnessSlider
import com.github.skydoves.colorpicker.compose.HsvColorPicker
import com.github.skydoves.colorpicker.compose.rememberColorPickerController
import helium314.keyboard.latin.R
import helium314.keyboard.settings.Theme
import helium314.keyboard.settings.previewDark
import helium314.keyboard.settings.isWideScreen

@Composable
fun ColorPickerDialog(
    onDismissRequest: () -> Unit,
    initialColor: Int,
    title: String,
    showDefault: Boolean,
    onDefault: () -> Unit,
    onConfirmed: (Int) -> Unit,
) {
    val controller = rememberColorPickerController()
    val barHeight = 28.dp
    val initialString = initialColor.toUInt().toString(16).padStart(8, '0') // keep the leading zeros of nearly transparent colors
    var textValue by remember { mutableStateOf(TextFieldValue(initialString, TextRange(initialString.length))) }
    var currentColor by remember { mutableStateOf(Color(initialColor)) }
    val useWideLayout = isWideScreen()
    val barModifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 5.dp)
        .height(barHeight)
    val cornerShape = keyCornerShape()
    // upright handle instead of the library's circle, which is cut in half at the ends of a bar
    fun sliderModifier(value: () -> Float) = barModifier
        .drawWithContent {
            drawContent()
            val width = 8.dp.toPx()
            val outline = 1.5.dp.toPx()
            val x = value() * (size.width - width)
            drawRoundRect(Color.DarkGray, Offset(x, 0f), Size(width, size.height), CornerRadius(width / 2))
            drawRoundRect(Color.White, Offset(x + outline, outline),
                Size(width - 2 * outline, size.height - 2 * outline), CornerRadius(width / 2))
        }
        .clip(cornerShape)
    // the color before and after
    @Composable fun colorBar() {
        Row(barModifier.clip(cornerShape)) {
            Surface(color = Color(initialColor), modifier = Modifier.weight(1f).fillMaxHeight()) { }
            Surface(color = currentColor, modifier = Modifier.weight(1f).fillMaxHeight()) { }
        }
    }
    @Composable fun picker() {
        HsvColorPicker(
            modifier = Modifier
                .size(220.dp)
                .padding(bottom = 5.dp),
            controller = controller,
            onColorChanged = {
                if (it.fromUser)
                    textValue = TextFieldValue(it.hexCode, selection = TextRange(it.hexCode.length))
                currentColor = it.color
            },
            initialColor = Color(initialColor),
            drawOnPosSelected = { // the marker shows the color it stands on
                val center = controller.selectedPoint.value
                drawCircle(currentColor.copy(alpha = 1f), 11.dp.toPx(), center)
                drawCircle(Color.White, 11.dp.toPx(), center, style = Stroke(3.dp.toPx()))
                drawCircle(Color.DarkGray, 13.dp.toPx(), center, style = Stroke(1.dp.toPx()))
            },
        )
    }
    @Composable fun slidersAndTextField() {
        colorBar()
        AlphaSlider(
            modifier = sliderModifier { controller.selectedColor.value.alpha },
            controller = controller,
            initialColor = Color(initialColor),
            wheelAlpha = 0f
        )
        BrightnessSlider(
            modifier = sliderModifier { controller.selectedColor.value.run { maxOf(red, green, blue) } },
            controller = controller,
            initialColor = Color(initialColor),
            wheelAlpha = 0f
        )
        OutlinedTextField(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp),
            shape = keyCornerShape(),
            value = textValue,
            keyboardOptions = KeyboardOptions(
                autoCorrectEnabled = false,
                keyboardType = KeyboardType.Password, // todo: KeyboardType.Password is a crappy way of avoiding suggestions... is there really no way in compose?
                imeAction = ImeAction.Done,
            ),
            keyboardActions = KeyboardActions(onDone = { onDismissRequest(); onConfirmed(controller.selectedColor.value.toArgb()) }),
            onValueChange = {
                textValue = it
                val androidColor = runCatching { "#${it.text}".toColorInt() }.getOrNull()
                if (androidColor != null)
                    controller.selectByColor(Color(androidColor), false)
            }
        )
    }
    ThreeButtonAlertDialog(
        onDismissRequest = onDismissRequest,
        onConfirmed = { onConfirmed(controller.selectedColor.value.toArgb()) },
        title = { Text(title) },
        content = {
            if (useWideLayout)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    picker()
                    Column {
                        slidersAndTextField()
                    }
                }
            else
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    picker()
                    slidersAndTextField()
                }
        },
        scrollContent = true, // the keyboard of the hex field leaves no room for all of it
        neutralButtonText = if (showDefault) stringResource(R.string.button_default) else null,
        onNeutral = onDefault,
        properties = DialogProperties(usePlatformDefaultWidth = !useWideLayout)
    )
}

@Preview
@Composable
private fun Preview() {
    Theme(previewDark) {
        ColorPickerDialog({}, -0x0f4488aa, "color name", true, {}, {})
    }
}

// for some reason this is cut of while both previews are shown
@Preview(device = "spec:orientation=landscape,width=400dp,height=780dp")
@Composable
private fun WidePreview() {
    Theme(previewDark) {
        ColorPickerDialog({}, -0x0f4488aa, "color name", true, {}, {})
    }
}
