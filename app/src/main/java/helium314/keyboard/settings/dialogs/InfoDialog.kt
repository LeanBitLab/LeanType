// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.dialogs

import helium314.keyboard.latin.R
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.tooling.preview.Preview
import helium314.keyboard.settings.Theme
import helium314.keyboard.settings.previewDark

@Composable
fun InfoDialog(
    message: String,
    title: String = stringResource(R.string.voice_badge_error),
    onDismissRequest: () -> Unit
) {
    InfoDialog(AnnotatedString(message), title, onDismissRequest)
}

@Composable
fun InfoDialog(
    message: AnnotatedString,
    title: String = stringResource(R.string.voice_badge_error),
    onDismissRequest: () -> Unit
) {
    ThreeButtonAlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(title) },
        content = { Text(message) },
        scrollContent = true,
        cancelButtonText = stringResource(android.R.string.ok),
        onConfirmed = { },
        confirmButtonText = null
    )
}

@Preview
@Composable
private fun Preview() {
    Theme(previewDark) {
        InfoDialog("message") { }
    }
}
