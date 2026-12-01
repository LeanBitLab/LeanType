// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.utils

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.os.PersistableBundle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class CustomAIKeyTextTest {

    @Test
    fun instructionsGoBeforeThePrompt() {
        val prompt = "Message: {text}\nAnswer:"
        assertEquals("Output ONLY the result.\n\n$prompt", CustomAIKeyText.withInstructions(prompt, " Output ONLY the result."))
    }

    @Test
    fun noInstructionsKeepThePrompt() {
        assertEquals("Summarize.", CustomAIKeyText.withInstructions("Summarize.", ""))
    }

    @Test
    fun clipboardIsInserted() {
        val prompt = "Message: {clipboard}\nAnswer:"
        assertTrue(CustomAIKeyText.usesClipboard(prompt))
        assertFalse(CustomAIKeyText.usesText(prompt))
        assertFalse(CustomAIKeyText.usesClipboard("Message: {text}"))
        assertTrue(CustomAIKeyText.usesText("Message: {text}"))
        assertEquals(
            "Message: Do you have time?\nAnswer:",
            CustomAIKeyText.insertPlaceholders(prompt, clipboard = "  Do you have time?\n")
        )
    }

    @Test
    fun placeholdersIgnoreCaseAndSpaces() {
        assertEquals(
            "Message: {text}\nCopy: {clipboard}",
            CustomAIKeyText.normalizePlaceholders("Message: {Text}\nCopy: { CLIPBOARD }")
        )
        assertEquals("{texte}", CustomAIKeyText.normalizePlaceholders("{texte}"))
    }

    @Test
    fun singlePassPreventsCrossPlaceholderExpansionAndKeepsSpecialChars() {
        val prompt = "Draft: {text}\nRef: {clipboard}"
        val result = CustomAIKeyText.insertPlaceholders(
            prompt,
            text = "Keep {clipboard} and \$100 \\literal",
            clipboard = "Use {text} and \$200 \\raw"
        )
        assertEquals(
            "Draft: Keep {clipboard} and \$100 \\literal\nRef: Use {text} and \$200 \\raw",
            result
        )
    }

    @Test
    fun formatPromptEmbedsTextAtPlaceholderOrAppends() {
        assertEquals(
            "Message: Hello\nAnswer:",
            CustomAIKeyText.formatPrompt("Message: {text}\nAnswer:", "Hello")
        )
        assertEquals(
            "Translate to French\n\nHello",
            CustomAIKeyText.formatPrompt("Translate to French", "Hello")
        )
        // When text is blank (e.g. clipboard already inserted), literal {text} from clipboard stays intact
        assertEquals(
            "Reply to: keep {text} literal",
            CustomAIKeyText.formatPrompt("Reply to: keep {text} literal", "")
        )
    }

    @Test
    fun readClipboardReturnsPlainTextAndSkipsEmptySensitiveAndImages() {
        val context = RuntimeEnvironment.getApplication()
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

        cm.clearPrimaryClip()
        assertNull(CustomAIKeyText.readClipboard(context))

        cm.setPrimaryClip(ClipData.newPlainText("msg", "Hello from clipboard"))
        assertEquals("Hello from clipboard", CustomAIKeyText.readClipboard(context))

        val sensitive = ClipData.newPlainText("pw", "s3cr3t").apply {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        cm.setPrimaryClip(sensitive)
        assertNull(CustomAIKeyText.readClipboard(context))

        cm.setPrimaryClip(ClipData.newPlainText("blank", "   \n\t  "))
        assertNull(CustomAIKeyText.readClipboard(context))

        val imageClip = ClipData(
            ClipDescription("photo", arrayOf("image/png")),
            ClipData.Item(Uri.parse("content://example/photo.png"))
        )
        cm.setPrimaryClip(imageClip)
        assertNull(CustomAIKeyText.readClipboard(context))

        val uriOnlyImage = Uri.parse("content://example.provider/photo")
        org.robolectric.Shadows.shadowOf(context.contentResolver)
            .registerInputStream(uriOnlyImage, java.io.ByteArrayInputStream(ByteArray(0)))
        val provider = object : android.content.ContentProvider() {
            override fun onCreate() = true
            override fun getType(uri: Uri) = "image/jpeg"
            override fun query(u: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?) = null
            override fun insert(u: Uri, v: android.content.ContentValues?) = null
            override fun delete(u: Uri, s: String?, a: Array<out String>?) = 0
            override fun update(u: Uri, v: android.content.ContentValues?, s: String?, a: Array<out String>?) = 0
        }
        org.robolectric.shadows.ShadowContentResolver.registerProviderInternal("example.provider", provider)
        val uriClip = ClipData(
            ClipDescription("uri", arrayOf("text/uri-list")),
            ClipData.Item(uriOnlyImage)
        )
        cm.setPrimaryClip(uriClip)
        assertNull(CustomAIKeyText.readClipboard(context))
    }

    @Test
    fun appendedResultStartsANewParagraph() {
        assertEquals("\n\nAnswer", CustomAIKeyText.resultToInsert("Answer", "Best regards, Sam", ""))
        assertEquals("\nAnswer", CustomAIKeyText.resultToInsert("Answer", "Best regards, Sam\n", ""))
        assertEquals("Answer", CustomAIKeyText.resultToInsert("Answer", "Best regards, Sam\n\n", ""))
    }

    @Test
    fun prependedResultIsFollowedByANewParagraph() {
        assertEquals("Answer\n\n", CustomAIKeyText.resultToInsert("Answer", "", "Hello Alex"))
        assertEquals("Answer\n", CustomAIKeyText.resultToInsert("Answer", "", "\nHello Alex"))
        assertEquals("Answer", CustomAIKeyText.resultToInsert("Answer", "", "\n\nHello Alex"))
    }

    @Test
    fun separatorsHandleCrlfLineBreaks() {
        assertEquals("\n", CustomAIKeyText.separatorBefore("Hello\r\n"))
        assertEquals("", CustomAIKeyText.separatorBefore("Hello\r\n\r\n"))
        assertEquals("", CustomAIKeyText.separatorBefore("Hello\n\r\n"))
        assertEquals("\n", CustomAIKeyText.separatorAfter("\r\nWorld"))
        assertEquals("", CustomAIKeyText.separatorAfter("\r\n\r\nWorld"))
        assertEquals("", CustomAIKeyText.separatorAfter("\r\n\nWorld"))
    }

    @Test
    fun resultInEmptyFieldHasNoBreaks() {
        assertEquals("Answer", CustomAIKeyText.resultToInsert("  Answer\n", "", ""))
    }

    @Test
    fun resultBetweenTextIsSeparatedOnBothSides() {
        assertEquals("\n\nAnswer\n\n", CustomAIKeyText.resultToInsert("Answer", "first paragraph", "second paragraph"))
    }
}
