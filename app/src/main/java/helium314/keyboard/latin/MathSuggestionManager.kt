// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isGone
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.calculator.CalculatorHistoryManager
import helium314.keyboard.latin.calculator.MathEvaluator
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.databinding.InlineSuggestionBinding
import helium314.keyboard.latin.utils.ToolbarKey

class MathSuggestionManager(private val latinIME: LatinIME) {

    private var mathSuggestionView: View? = null
    private var cachedBinding: InlineSuggestionBinding? = null
    private var lastDismissedExpression: String? = null
    private val historyManager by lazy { CalculatorHistoryManager.getInstance(latinIME) }

    fun getMathSuggestionView(parent: ViewGroup?): View? {
        mathSuggestionView = null
        if (parent == null) return null
        if (!latinIME.mSettings.current.mInlineMathCalculation) return null

        val connection = latinIME.mInputLogic?.connection ?: return null
        val textBefore = connection.getTextBeforeCursor(60, 0)?.toString() ?: return null
        if (!textBefore.contains('=')) return null

        val match = MathEvaluator.evaluateInline(textBefore, historyManager.getLastAnswer()?.let { runCatching { java.math.BigDecimal(it) }.getOrNull() }) ?: return null
        if (match.expression == lastDismissedExpression) return null

        val binding = cachedBinding?.also { b ->
            (b.root.parent as? ViewGroup)?.removeView(b.root)
            b.root.isGone = false
        } ?: InlineSuggestionBinding.inflate(LayoutInflater.from(latinIME), parent, false).also {
            cachedBinding = it
        }
        val textView = binding.inlineSuggestionText
        latinIME.mSettings.getCustomTypeface()?.let { textView.typeface = it }
        
        textView.text = match.resultFormatted
        textView.setCompoundDrawablesRelativeWithIntrinsicBounds(null, null, null, null)

        fun insertResult(view: View, keepSum: Boolean) {
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(
                KeyCode.NOT_SPECIFIED, view, HapticEvent.KEY_PRESS
            )
            // the cursor may have moved since the result was shown: change the text only right after the sum
            val before = connection.getTextBeforeCursor(60, 0)?.toString().orEmpty()
            val spaces = before.takeLastWhile { it.isWhitespace() }
            if (!before.removeSuffix(spaces).endsWith(match.fullMatchedText)) {
                removeMathSuggestion()
                return
            }
            // Replace the typed expression including '=' with the evaluated result, or add the result after it
            if (keepSum) {
                latinIME.onTextInput(match.resultFormatted)
            } else {
                connection.deleteSurroundingText(match.fullMatchedText.length + spaces.length, 0)
                latinIME.onTextInput(match.resultFormatted + spaces)
            }
            historyManager.addEntry(match.expression, match.resultFormatted)
            binding.root.isGone = true
            lastDismissedExpression = match.expression
        }
        textView.setOnClickListener { insertResult(it, keepSum = false) }
        textView.setOnLongClickListener {
            insertResult(it, keepSum = true)
            true
        }

        val closeButton = binding.inlineSuggestionClose
        closeButton.setImageDrawable(latinIME.mKeyboardSwitcher.keyboard?.mIconsSet?.getIconDrawable(ToolbarKey.CLOSE_HISTORY.name.lowercase()))
        closeButton.setOnClickListener {
            AudioAndHapticFeedbackManager.getInstance().performHapticAndAudioFeedback(KeyCode.NOT_SPECIFIED, it, HapticEvent.KEY_PRESS)
            binding.root.isGone = true
            lastDismissedExpression = match.expression
            removeMathSuggestion()
        }

        val colors = latinIME.mSettings.current.mColors
        textView.setTextColor(colors.get(ColorType.KEY_TEXT))
        colors.setColor(closeButton, ColorType.REMOVE_SUGGESTION_ICON)

        mathSuggestionView = binding.root
        return mathSuggestionView
    }

    fun removeMathSuggestion() {
        mathSuggestionView?.isGone = true
        mathSuggestionView = null
        latinIME.removeExternalSuggestions()
    }
}
