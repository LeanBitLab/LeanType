package helium314.keyboard.latin

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color
import android.graphics.RectF
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.text.style.CharacterStyle
import android.view.KeyEvent
import android.view.inputmethod.CursorAnchorInfo
import android.view.inputmethod.CompletionInfo
import android.view.inputmethod.CorrectionInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.ExtractedTextRequest
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.view.inputmethod.TextBoundsInfo
import android.view.inputmethod.TextBoundsInfoResult
import androidx.annotation.RequiresApi
import helium314.keyboard.compat.AppQuirksManager
import helium314.keyboard.keyboard.KeyboardSwitcher
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.StringUtils
import helium314.keyboard.latin.common.endsWithWordCodepoint
import helium314.keyboard.latin.common.getFullEmojiAtEnd
import helium314.keyboard.latin.common.getTouchedWordRange
import helium314.keyboard.latin.common.hasLetterBeforeLastSpaceBeforeCursor
import helium314.keyboard.latin.common.nonWordCodePointAndNoSpaceBeforeCursor
import helium314.keyboard.latin.common.UnicodeSurrogate
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.inputlogic.PrivateCommandPerformer
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SpacingAndPunctuations
import helium314.keyboard.latin.utils.CapsModeUtils
import helium314.keyboard.latin.utils.DebugLogUtils
import helium314.keyboard.latin.utils.InputTypeUtils
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.NgramContextUtils
import helium314.keyboard.latin.utils.StatsUtils
import helium314.keyboard.latin.utils.TextRange
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import java.util.function.Consumer
import kotlin.math.max

/**
 * Enrichment class for InputConnection to simplify interaction and add functionality.
 *
 * This class serves as a wrapper to be able to simply add hooks to any calls to the underlying
 * InputConnection. It also keeps track of a number of things to avoid having to call upon IPC
 * all the time to find out what text is in the buffer, when we need it to determine caps mode
 * for example.
 */
class RichInputConnection(private val mParent: InputMethodService) : PrivateCommandPerformer {

    private var mIC: InputConnection? = null
    private var mNestLevel = 0
    var isSelectionUpdateInProgress: Boolean = false
    private var mLastCursorUpdateRequestTime: Long = 0L

    private var mExpectedSelStart = INVALID_CURSOR_POSITION // in chars, not code points
    private var mExpectedSelEnd = INVALID_CURSOR_POSITION   // in chars, not code points

    private val mCommittedTextBeforeComposingText = StringBuilder()
    private val mComposingText = StringBuilder()
    private var mPendingInFlightDeletions = 0
    // cursor start the editor last reported, to see how far it lags behind what we sent
    private var mReportedSelStart = INVALID_CURSOR_POSITION

    private val mTempObjectForCommitText = SpannableStringBuilder()

    private var mLastSlowInputConnectionTime = -SLOW_INPUTCONNECTION_PERSIST_MS
    private var mLastLargeCommitTime = -LARGE_COMMIT_GUARD_DURATION_MS
    @Volatile private var mIsActive = false

    private fun refreshInputConnection(): InputConnection? {
        return try {
            mParent.currentInputConnection
        } catch (e: Exception) {
            // Some host apps violate the InputConnection contract and throw
            // RuntimeExceptions from their EditorInfo/InputConnection implementation.
            // Never let that crash the long-running IME process.
            Log.w(TAG, "currentInputConnection threw in host app", e)
            null
        }
    }

    fun isConnected(): Boolean {
        if (!mIsActive) return false
        if (mIC == null) {
            mIC = refreshInputConnection()
        }
        return mIC != null
    }

    fun hasSlowInputConnection(): Boolean {
        return (SystemClock.uptimeMillis() - mLastSlowInputConnectionTime) <= SLOW_INPUTCONNECTION_PERSIST_MS
    }

    fun hasRecentLargeCommit(): Boolean {
        return (SystemClock.uptimeMillis() - mLastLargeCommitTime) <= LARGE_COMMIT_GUARD_DURATION_MS
    }

    private var pendingSelectionAction: SelectAllAction? = null

    private inner class SelectAllAction(
        val editor: InputConnection,
        val actionId: Int,
        val deadline: Long,
    ) : Runnable {
        var selectionEnd = INVALID_CURSOR_POSITION

        override fun run() {
            if (pendingSelectionAction !== this) return
            cancelPendingSelectionAction()
            if (selectionEnd <= 0 || SystemClock.uptimeMillis() > deadline) return
            if (refreshInputConnection() !== editor) return
            if (minOf(expectedSelectionStart, expectedSelectionEnd) != 0 ||
                maxOf(expectedSelectionStart, expectedSelectionEnd) != selectionEnd
            ) return
            // A range starting at zero could still be a partial selection.
            if (getTextBeforeCursorFromEditor(1)?.isEmpty() == true && getTextAfterCursor(1, 0)?.isEmpty() == true) {
                performContextMenuAction(actionId)
            }
        }
    }

    fun cancelPendingSelectionAction() {
        val action = pendingSelectionAction ?: return
        pendingSelectionAction = null
        (mParent as? LatinIME)?.mHandler?.removeCallbacks(action)
    }

    fun selectAllThen(actionId: Int) {
        cancelPendingSelectionAction()
        val handler = (mParent as? LatinIME)?.mHandler ?: return
        val editor = refreshInputConnection() ?: return
        val action = SelectAllAction(editor, actionId, SystemClock.uptimeMillis() + SELECT_ALL_TIMEOUT_MS)
        pendingSelectionAction = action
        if (performContextMenuAction(android.R.id.selectAll)) {
            handler.postAtTime(action, action.deadline)
        } else {
            cancelPendingSelectionAction()
        }
    }

    fun onStartInput() {
        cancelPendingSelectionAction()
        mLastSlowInputConnectionTime = -SLOW_INPUTCONNECTION_PERSIST_MS
        mLastLargeCommitTime = -LARGE_COMMIT_GUARD_DURATION_MS
        mNestLevel = 0
        mIsActive = true
        mPendingInFlightDeletions = 0
        mReportedSelStart = INVALID_CURSOR_POSITION
        mIC = refreshInputConnection()
    }

    /** Called for every selection update from the editor, before it is compared with the expected one. */
    fun onEditorReportedSelection(selStart: Int, selEnd: Int = selStart) {
        mReportedSelStart = selStart
        val action = pendingSelectionAction ?: return
        val end = maxOf(selStart, selEnd)
        val startsAtZero = minOf(selStart, selEnd) == 0
        if (action.selectionEnd != INVALID_CURSOR_POSITION) {
            if (!startsAtZero || end != action.selectionEnd) cancelPendingSelectionAction()
        } else if (startsAtZero && end > 0) {
            action.selectionEnd = end
            // Dispatch after the editor callback has updated the expected range.
            (mParent as? LatinIME)?.mHandler?.let {
                it.removeCallbacks(action)
                it.postAtTime(action, SystemClock.uptimeMillis())
            }
        }
    }

    /**
     * How many chars we deleted that the editor has not applied yet: it handles our edits later, so
     * held delete can run ahead of it. 0 if unknown, e.g. before the editor reported a cursor.
     */
    fun unappliedDeletionCount(): Int {
        if (mReportedSelStart < 0 || mExpectedSelStart < 0 || mExpectedSelStart != mExpectedSelEnd) return 0
        return (mReportedSelStart - mExpectedSelStart).coerceAtLeast(0)
    }

    fun onFinishInput() {
        cancelPendingSelectionAction()
        // Close any active batch edit on the underlying InputConnection before releasing
        // the reference - prevents leaving the IC in a dangling open-batch state if a
        // lifecycle interruption occurred mid-keystroke. A host app that violates the
        // InputConnection contract may throw here; swallow it so the IME service survives,
        // and always reset mNestLevel so the next session starts balanced.
        if (mNestLevel > 0 && isConnected()) {
            try {
                mIC?.endBatchEdit()
            } catch (e: Exception) {
                Log.w(TAG, "endBatchEdit threw during onFinishInput", e)
            }
        }
        mIsActive = false
        mIC = null
        lastCursorAnchorInfo = null
        mNestLevel = 0
        mPendingInFlightDeletions = 0
        mReportedSelStart = INVALID_CURSOR_POSITION
    }

    private fun checkConsistencyForDebug() {
        val r = ExtractedTextRequest()
        r.hintMaxChars = 0
        r.hintMaxLines = 0
        r.token = 1
        r.flags = 0

        val et: ExtractedText? = try {
            mIC?.getExtractedText(r, 0)
        } catch (e: Exception) {
            null
        }
        val beforeCursor = getTextBeforeCursor(Constants.EDITOR_CONTENTS_CACHE_SIZE, 0)
        val internal = StringBuilder(mCommittedTextBeforeComposingText).append(mComposingText)

        if (et == null || beforeCursor == null) return

        val actualLength = minOf(beforeCursor.length, internal.length)
        if (internal.length > actualLength) {
            internal.delete(0, internal.length - actualLength)
        }

        val reference = if (beforeCursor.length <= actualLength) {
            beforeCursor.toString()
        } else {
            beforeCursor.subSequence(beforeCursor.length - actualLength, beforeCursor.length).toString()
        }

        if (et.selectionStart != mExpectedSelStart || reference != internal.toString()) {
            val context = "Expected selection start = $mExpectedSelStart\n" +
                    "Actual selection start = ${et.selectionStart}\n" +
                    "Expected text = ${internal.length} $internal\n" +
                    "Actual text = ${reference.length} $reference"
            (mParent as LatinIME).debugDumpStateAndCrashWithException(context)
        } else {
            Log.e(TAG, DebugLogUtils.getStackTrace(2))
            Log.e(TAG, "Exp <> Actual : $mExpectedSelStart <> ${et.selectionStart}")
        }
    }

    fun beginBatchEdit() {
        if (++mNestLevel == 1) {
            mIC = refreshInputConnection()
            if (isConnected()) {
                try {
                    mIC?.beginBatchEdit()
                } catch (e: Exception) {
                    // Contract-violating host app threw on beginBatchEdit. The underlying
                    // IC did not open a batch, so reset the nest level; otherwise every
                    // later endBatchEdit() would send an unmatched endBatchEdit over IPC,
                    // which freezes the host editor's UI.
                    Log.w(TAG, "beginBatchEdit threw, resetting nest level", e)
                    mNestLevel = 0
                }
            } else {
                // Not connected: no batch was opened on the IC. Roll the counter back so
                // the matching endBatchEdit() does not send an unmatched endBatchEdit
                // once the connection becomes available again.
                mNestLevel = 0
            }
        } else if (mNestLevel > 10) {
            Log.w(TAG, "Nest level unusually high : $mNestLevel")
        }

        if (DEBUG_BATCH_NESTING) checkBatchEdit()
        if (DEBUG_PREVIOUS_TEXT) checkConsistencyForDebug()
    }

    fun endBatchEdit() {
        if (mNestLevel <= 0) {
            mNestLevel = 0
            return
        }

        if (--mNestLevel == 0) {
            if (isConnected()) {
                try {
                    mIC?.endBatchEdit()
                } catch (e: Exception) {
                    Log.w(TAG, "endBatchEdit threw", e)
                }
            }
            if (!isSelectionUpdateInProgress && InputTypeUtils.isWebEditor(mParent.currentInputEditorInfo)) {
                val now = SystemClock.uptimeMillis()
                if (now - mLastCursorUpdateRequestTime >= 100L) {
                    mLastCursorUpdateRequestTime = now
                    try {
                        mIC?.requestCursorUpdates(InputConnection.CURSOR_UPDATE_IMMEDIATE)
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed to request cursor updates in web editor", e)
                    }
                }
            }
        }

        if (DEBUG_PREVIOUS_TEXT) checkConsistencyForDebug()
    }

    fun ensureBatchEditClosed() {
        if (mNestLevel > 0 && isConnected()) {
            try {
                mIC?.endBatchEdit()
            } catch (e: Exception) {
                Log.w(TAG, "ensureBatchEditClosed: endBatchEdit threw", e)
            }
        }
        mNestLevel = 0
    }

    /**
     * Reset the cached text and retrieve it again from the editor.
     *
     * This should be called when the cursor moved. It's possible that we can't connect to
     * the application when doing this; notably, this happens sometimes during rotation, probably
     * because of a race condition in the framework. In this case, we just can't retrieve the
     * data, so we empty the cache and note that we don't know the new cursor position, and we
     * return false so that the caller knows about this and can retry later.
     */
    fun resetCachesUponCursorMoveAndReturnSuccess(
        newSelStart: Int,
        newSelEnd: Int,
        shouldFinishComposition: Boolean
    ): Boolean {
        if (isConnected() && shouldFinishComposition) {
            try {
                mIC?.finishComposingText()
            } catch (e: Exception) {
                Log.w(TAG, "finishComposingText threw in host app", e)
            }
        }

        mComposingText.setLength(0)

        // If a large commit recently happened and the cursor matches our expected position,
        // we already hold the tail in our committed cache. Avoid a synchronous Binder IPC query
        // that would block the IME thread while the host app finishes layout.
        if (hasRecentLargeCommit() && mExpectedSelStart == newSelStart && mExpectedSelEnd == newSelEnd) {
            mPendingInFlightDeletions = 0
            return true
        }

        mExpectedSelStart = newSelStart
        mExpectedSelEnd = newSelEnd
        mPendingInFlightDeletions = 0

        val didReloadTextSuccessfully = reloadTextCache()

        if (!didReloadTextSuccessfully) {
            Log.d(TAG, "Will try to retrieve text later.")
            return false
        }

        if (mExpectedSelStart != newSelStart || mExpectedSelEnd != newSelEnd) {
            Log.i(
                TAG,
                "resetCachesUponCursorMove: tried to set $newSelStart/$newSelEnd, " +
                        "but input field has $mExpectedSelStart/$mExpectedSelEnd"
            )
        }

        return true
    }

    private fun reloadTextCache(): Boolean {
        mIC = refreshInputConnection()

        if (!isConnected()) {
            return false
        }

        val textBeforeCursor = getTextBeforeCursorAndDetectLaggyConnection(
            OPERATION_RELOAD_TEXT_CACHE,
            SLOW_INPUT_CONNECTION_ON_FULL_RELOAD_MS,
            Constants.EDITOR_CONTENTS_CACHE_SIZE,
            0
        )

        if (textBeforeCursor == null) {
            if (mExpectedSelStart == INVALID_CURSOR_POSITION) {
                mExpectedSelStart = INVALID_CURSOR_POSITION
                mExpectedSelEnd = INVALID_CURSOR_POSITION
            }
            Log.d(TAG, "Unable to retrieve text before cursor (connection inactive or pending retry).")
            return false
        }

        mCommittedTextBeforeComposingText.setLength(0)
        mComposingText.setLength(0)
        mCommittedTextBeforeComposingText.append(textBeforeCursor)
        return true
    }

    private fun reloadCursorPosition() {
        if (!isConnected()) return

        val et = try {
            mIC?.getExtractedText(ExtractedTextRequest(), 0)
        } catch (e: Exception) {
            Log.w(TAG, "getExtractedText threw in host app", e)
            null
        } ?: return

        if (et.selectionStart >= 0 && et.selectionEnd >= 0) {
            mExpectedSelStart = et.selectionStart + et.startOffset
            mExpectedSelEnd = et.selectionEnd + et.startOffset
        } else {
            mExpectedSelStart = INVALID_CURSOR_POSITION
            mExpectedSelEnd = INVALID_CURSOR_POSITION
        }
    }

    private fun checkBatchEdit() {
        if (mNestLevel != 1) {
            Log.e(TAG, "Batch edit level incorrect : $mNestLevel")
            Log.e(TAG, DebugLogUtils.getStackTrace(4))
        }
    }

    fun finishComposingText() {
        if (DEBUG_BATCH_NESTING) checkBatchEdit()
        if (DEBUG_PREVIOUS_TEXT) checkConsistencyForDebug()

        mCommittedTextBeforeComposingText.append(mComposingText)
        mComposingText.setLength(0)

        if (isConnected()) {
            try {
                mIC?.finishComposingText()
            } catch (e: Exception) {
                Log.w(TAG, "finishComposingText threw in host app", e)
            }
        }
    }

    fun commitCodePoint(codePoint: Int) {
        commitText(StringUtils.newSingleCodePointString(codePoint), 1)
    }

    fun commitText(text: CharSequence?, newCursorPosition: Int) {
        if (text == null) return
        if (DEBUG_BATCH_NESTING) checkBatchEdit()
        if (DEBUG_PREVIOUS_TEXT) checkConsistencyForDebug()

        if (DebugFlags.DEBUG_ENABLED) {
            Log.d(TAG, "committing ${text.length} characters")
        }

        mPendingInFlightDeletions = 0

        // Chromium turns a one-character commitText into a synthetic key press that is inserted
        // next to an active composition instead of replacing it ("a" + space -> "aa ").
        val replaceWebComposition = mComposingText.isNotEmpty() && !hasSelection()
                && Character.codePointCount(text, 0, text.length) == 1
                && InputTypeUtils.isWebEditor(mParent.currentInputEditorInfo)

        if (hasSelection()) {
            val selStart = minOf(mExpectedSelStart, mExpectedSelEnd)
            val selEnd = maxOf(mExpectedSelStart, mExpectedSelEnd)
            val selectionLength = selEnd - selStart

            if (mComposingText.isNotEmpty()) {
                mComposingText.setLength(0)
            } else if (selectionLength > 0 && mCommittedTextBeforeComposingText.isNotEmpty()) {
                val deleteFrom = maxOf(0, mCommittedTextBeforeComposingText.length - selectionLength)
                mCommittedTextBeforeComposingText.delete(deleteFrom, mCommittedTextBeforeComposingText.length)
            }

            mExpectedSelStart = selStart + text.length
            mExpectedSelEnd = mExpectedSelStart
        } else {
            mExpectedSelStart += text.length - mComposingText.length
            mExpectedSelEnd = mExpectedSelStart
            mComposingText.setLength(0)
        }

        if (text.length > Constants.EDITOR_CONTENTS_CACHE_SIZE) {
            mLastLargeCommitTime = SystemClock.uptimeMillis()
            mLastSlowInputConnectionTime = SystemClock.uptimeMillis()
            mCommittedTextBeforeComposingText.setLength(0)
            mCommittedTextBeforeComposingText.append(
                text.subSequence(text.length - Constants.EDITOR_CONTENTS_CACHE_SIZE, text.length)
            )
        } else {
            mCommittedTextBeforeComposingText.append(text)
            if (mCommittedTextBeforeComposingText.length > Constants.EDITOR_CONTENTS_CACHE_SIZE * 2) {
                mCommittedTextBeforeComposingText.delete(
                    0,
                    mCommittedTextBeforeComposingText.length - Constants.EDITOR_CONTENTS_CACHE_SIZE
                )
            }
        }

        if (isConnected()) {
            try {
                val isDirectCommit = AppQuirksManager.isDirectCommitApp(mParent.currentInputEditorInfo?.packageName)
                if (replaceWebComposition) {
                    mIC?.setComposingText(text, newCursorPosition)
                    mIC?.finishComposingText()
                } else if (isDirectCommit || text.length > Constants.EDITOR_CONTENTS_CACHE_SIZE || text !is Spanned) {
                    mIC?.commitText(text.toString(), newCursorPosition)
                } else {
                    mTempObjectForCommitText.clear()
                    mTempObjectForCommitText.append(text)

                    val spans: Array<CharacterStyle> = mTempObjectForCommitText.getSpans(
                        0,
                        text.length,
                        CharacterStyle::class.java
                    )

                    for (span in spans) {
                        val spanStart = mTempObjectForCommitText.getSpanStart(span)
                        val spanEnd = mTempObjectForCommitText.getSpanEnd(span)
                        val spanFlags = mTempObjectForCommitText.getSpanFlags(span)

                        if (0 < spanEnd && spanEnd < mTempObjectForCommitText.length) {
                            val spanEndChar = mTempObjectForCommitText[spanEnd - 1]
                            val nextChar = mTempObjectForCommitText[spanEnd]

                            if (UnicodeSurrogate.isLowSurrogate(spanEndChar) &&
                                UnicodeSurrogate.isHighSurrogate(nextChar)
                            ) {
                                mTempObjectForCommitText.setSpan(span, spanStart, spanEnd + 1, spanFlags)
                            }
                        }
                    }

                    mIC?.commitText(mTempObjectForCommitText, newCursorPosition)
                }
            } catch (e: Exception) {
                Log.w(TAG, "commitText threw in host app", e)
            }
            if (InputTypeUtils.isWebEditor(mParent.currentInputEditorInfo)) {
                // Invalidate local committed text cache in web editors to prevent stale reads and insertion loops
                mCommittedTextBeforeComposingText.setLength(0)
            }
        }
    }

    fun replaceEntireText(newText: CharSequence) {
        if (!isConnected()) return

        beginBatchEdit()
        try {
            try {
                mIC?.performContextMenuAction(android.R.id.selectAll)
                mIC?.commitText(newText, 1)
            } catch (e: Exception) {
                Log.w(TAG, "replaceEntireText threw in host app", e)
            }

            mCommittedTextBeforeComposingText.setLength(0)
            mComposingText.setLength(0)
            if (newText.length > Constants.EDITOR_CONTENTS_CACHE_SIZE) {
                mCommittedTextBeforeComposingText.append(
                    newText.subSequence(newText.length - Constants.EDITOR_CONTENTS_CACHE_SIZE, newText.length)
                )
                mLastLargeCommitTime = SystemClock.uptimeMillis()
                mLastSlowInputConnectionTime = SystemClock.uptimeMillis()
            } else {
                mCommittedTextBeforeComposingText.append(newText)
            }

            mExpectedSelStart = newText.length
            mExpectedSelEnd = newText.length
            mPendingInFlightDeletions = 0
        } finally {
            endBatchEdit()
        }
    }

    fun getSelectedText(flags: Int): CharSequence? {
        return if (isConnected()) {
            try {
                mIC?.getSelectedText(flags)
            } catch (e: Exception) {
                Log.w(TAG, "getSelectedText threw in host app", e)
                null
            }
        } else null
    }

    fun canDeleteCharacters(): Boolean = mExpectedSelStart > 0

    fun hasTextAfterCursor(): Boolean {
        val after = getTextAfterCursor(1, 0)
        return !TextUtils.isEmpty(after)
    }

    /** Text before the cursor asked from the editor, not from the cache: arrow key events don't update the cache */
    fun getTextBeforeCursorFromEditor(n: Int): CharSequence? {
        if (n <= 0 || !isConnected()) return null
        return try {
            mIC?.getTextBeforeCursor(n, 0)
        } catch (e: Exception) {
            Log.w(TAG, "getTextBeforeCursor threw in host app", e)
            null
        }
    }

    fun hasComposingText(): Boolean = mComposingText.isNotEmpty()

    fun getCursorCapsMode(
        inputType: Int,
        spacingAndPunctuations: SpacingAndPunctuations,
        hasSpaceBefore: Boolean
    ): Int {
        mIC = refreshInputConnection()

        if (!isConnected()) {
            return Constants.TextUtils.CAP_MODE_OFF
        }
        if ((inputType and InputType.TYPE_MASK_CLASS) == InputType.TYPE_NULL) {
            return Constants.TextUtils.CAP_MODE_OFF
        }

        if (mComposingText.isNotEmpty() || (mParent as? LatinIME)?.inputLogic?.isComposingWord == true) {
            if (hasSpaceBefore) {
                return (TextUtils.CAP_MODE_CHARACTERS or TextUtils.CAP_MODE_WORDS) and inputType
            }
            return TextUtils.CAP_MODE_CHARACTERS and inputType
        }

        val ei = mParent.currentInputEditorInfo
        val text = if (InputTypeUtils.isWebEditor(ei)) {
            val t = getTextBeforeCursor(Constants.EDITOR_CONTENTS_CACHE_SIZE, 0)
            if (t == null) {
                Log.d(TAG, "Setting caps mode with default fallback (text cache unavailable).")
                val fallbackCaps = if (mExpectedSelStart <= 0) (ei?.initialCapsMode ?: Constants.TextUtils.CAP_MODE_OFF) else Constants.TextUtils.CAP_MODE_OFF
                return fallbackCaps or (TextUtils.CAP_MODE_CHARACTERS and inputType)
            }
            t.toString()
        } else {
            if (mCommittedTextBeforeComposingText.isEmpty() && mExpectedSelStart > 0) {
                if (!reloadTextCache()) {
                    Log.d(TAG, "Setting caps mode with default fallback (text cache unavailable).")
                    return TextUtils.CAP_MODE_CHARACTERS and inputType
                }
            } else if (mCommittedTextBeforeComposingText.isEmpty() && mExpectedSelStart < 0) {
                if (!reloadTextCache()) {
                    Log.d(TAG, "Setting caps mode with default fallback (text cache unavailable).")
                    return ei?.initialCapsMode ?: Constants.TextUtils.CAP_MODE_OFF
                }
            }
            mCommittedTextBeforeComposingText.toString()
        }

        if (mExpectedSelStart > 0 && text.isEmpty()) {
            return TextUtils.CAP_MODE_CHARACTERS and inputType
        }

        return CapsModeUtils.getCapsMode(
            text,
            inputType,
            spacingAndPunctuations,
            hasSpaceBefore
        )
    }

    val codePointBeforeCursor: Int
        get() {
            val text: CharSequence = if (mComposingText.isNotEmpty()) {
                mComposingText
            } else if (InputTypeUtils.isWebEditor(mParent.currentInputEditorInfo)) {
                getTextBeforeCursor(2, 0) ?: return Constants.NOT_A_CODE
            } else {
                mCommittedTextBeforeComposingText
            }

            val length = text.length
            if (length < 1) return Constants.NOT_A_CODE

            return Character.codePointBefore(text, length)
        }

    val charBeforeBeforeCursor: Int
        get() {
            if (mComposingText.length >= 2) {
                return mComposingText[mComposingText.length - 2].code
            }

            if (InputTypeUtils.isWebEditor(mParent.currentInputEditorInfo)) {
                val text = getTextBeforeCursor(2, 0)
                if (text == null || text.length < 2) return Constants.NOT_A_CODE
                return text[text.length - 2].code
            }

            val length = mCommittedTextBeforeComposingText.length

            if (mComposingText.length == 1) {
                if (length < 1) return Constants.NOT_A_CODE
                return mCommittedTextBeforeComposingText[length - 1].code
            }

            if (length < 2) return Constants.NOT_A_CODE

            return mCommittedTextBeforeComposingText[length - 2].code
        }

    fun getTextBeforeCursor(n: Int, flags: Int): CharSequence? {
        if (n <= 0) return "" // defensive: never forward a negative/zero request over IPC
        if (InputTypeUtils.isWebEditor(mParent.currentInputEditorInfo)) {
            // For web editors, bypass internal text cache because JS DOM updates asynchronously
            return getTextBeforeCursorAndDetectLaggyConnection(
                OPERATION_GET_TEXT_BEFORE_CURSOR,
                SLOW_INPUT_CONNECTION_ON_PARTIAL_RELOAD_MS,
                n,
                flags
            )
        }
        val cachedLength = mCommittedTextBeforeComposingText.length + mComposingText.length

        if (INVALID_CURSOR_POSITION != mExpectedSelStart &&
            (cachedLength >= n || cachedLength >= mExpectedSelStart)
        ) {
            val composingSnapshot = mComposingText.toString()
            val committedSnapshot = mCommittedTextBeforeComposingText.toString()
            val totalLen = committedSnapshot.length + composingSnapshot.length

            if (totalLen <= n) {
                if (composingSnapshot.isEmpty()) return committedSnapshot
                if (committedSnapshot.isEmpty()) return composingSnapshot
                return committedSnapshot + composingSnapshot
            }

            val combined = committedSnapshot + composingSnapshot
            return combined.substring(combined.length - n)
        }

        return getTextBeforeCursorAndDetectLaggyConnection(
            OPERATION_GET_TEXT_BEFORE_CURSOR,
            SLOW_INPUT_CONNECTION_ON_PARTIAL_RELOAD_MS,
            n,
            flags
        )
    }

    private fun getTextBeforeCursorAndDetectLaggyConnection(
        operation: Int,
        timeout: Long,
        n: Int,
        flags: Int
    ): CharSequence? {
        mIC = refreshInputConnection()

        if (!isConnected()) {
            return null
        }

        val startTime = SystemClock.uptimeMillis()
        val result = try {
            mIC?.getTextBeforeCursor(n, flags)
        } catch (e: Exception) {
            // Host apps frequently throw RuntimeExceptions here when their editor view was
            // already destroyed but the framework still reports an active connection.
            Log.w(TAG, "getTextBeforeCursor threw in host app", e)
            null
        }

        detectLaggyConnection(operation, timeout, startTime)

        val isWeb = InputTypeUtils.isWebEditor(mParent.currentInputEditorInfo)
        if (operation != OPERATION_RELOAD_TEXT_CACHE && !isWeb && (mCommittedTextBeforeComposingText.isNotEmpty() || mComposingText.isNotEmpty()) &&
            result != null &&
            !checkTextBeforeCursorConsistency(result)
        ) {
            val pkg = mParent.currentInputEditorInfo?.packageName ?: "unknown"
            val inputTypeHex = Integer.toHexString(mParent.currentInputEditorInfo?.inputType ?: 0)
            val expectedSel = "$mExpectedSelStart-$mExpectedSelEnd"
            val lastCached = when {
                mComposingText.isNotEmpty() -> mComposingText.last().toString()
                mCommittedTextBeforeComposingText.isNotEmpty() -> mCommittedTextBeforeComposingText.last().toString()
                else -> "<empty>"
            }
            val lastActual = if (result.isNotEmpty()) result.last().toString() else "<empty>"
            val sampleActual = if (result.length > 20) result.substring(result.length - 20) else result.toString()
            Log.w(
                TAG,
                "cached text out of sync, reloading: pkg=$pkg, inputType=0x$inputTypeHex, sel=$expectedSel, " +
                    "compLen=${mComposingText.length}, commitLen=${mCommittedTextBeforeComposingText.length}, " +
                    "actualLen=${result.length}, lastCached='$lastCached', lastActual='$lastActual', actualTail='$sampleActual'"
            )
            if (mComposingText.isNotEmpty() && mParent is LatinIME) {
                mParent.inputLogic.resetComposingState(true)
            }
            reloadCursorPosition()
            reloadTextCache()
        }

        if (!isWeb && mPendingInFlightDeletions > 0 && result != null) {
            val cachedText = if (mComposingText.isNotEmpty()) {
                mCommittedTextBeforeComposingText.toString() + mComposingText.toString()
            } else {
                mCommittedTextBeforeComposingText.toString()
            }
            if (result.length > cachedText.length &&
                result.length <= cachedText.length + mPendingInFlightDeletions &&
                result.startsWith(cachedText)
            ) {
                return cachedText
            }
        }

        return result
    }

    private fun checkTextBeforeCursorConsistency(textField: CharSequence): Boolean {
        val lastIndex = textField.length - 1
        if (lastIndex == -1) return true

        val lastChar = textField[lastIndex]
        val composingLength = mComposingText.length

        val lastCachedChar = when {
            composingLength > 0 -> mComposingText[composingLength - 1]
            mCommittedTextBeforeComposingText.isNotEmpty() ->
                mCommittedTextBeforeComposingText[mCommittedTextBeforeComposingText.length - 1]
            else -> return true
        }

        if (lastCachedChar != lastChar) {
            val cachedText = if (composingLength > 0) {
                mCommittedTextBeforeComposingText.toString() + mComposingText.toString()
            } else {
                mCommittedTextBeforeComposingText.toString()
            }
            val allowedInFlight = if (mPendingInFlightDeletions > 0) mPendingInFlightDeletions else 1
            if (textField.length > cachedText.length &&
                textField.length <= cachedText.length + allowedInFlight &&
                textField.startsWith(cachedText)
            ) {
                return true
            }
            return false
        }

        if (lastIndex > 0 && textField[lastIndex - 1] != lastChar) return true

        for (i in 0..lastIndex) {
            val currentTextFieldChar = textField[lastIndex - i]

            val currentCachedChar = if (i < composingLength) {
                mComposingText[composingLength - 1 - i]
            } else {
                val index = mCommittedTextBeforeComposingText.length - 1 - (i - composingLength)
                if (index < mCommittedTextBeforeComposingText.length && index >= 0) {
                    mCommittedTextBeforeComposingText[index]
                } else {
                    return lastIndex > 100
                }
            }

            if (currentTextFieldChar != currentCachedChar) return false
            if (lastChar != currentTextFieldChar) return true
        }

        return true
    }

    fun getTextAfterCursor(n: Int, flags: Int): CharSequence? {
        if (n <= 0) return "" // defensive: never forward a negative/zero request over IPC
        return getTextAfterCursorAndDetectLaggyConnection(
            OPERATION_GET_TEXT_AFTER_CURSOR,
            SLOW_INPUT_CONNECTION_ON_PARTIAL_RELOAD_MS,
            n,
            flags
        )
    }

    private fun getTextAfterCursorAndDetectLaggyConnection(
        operation: Int,
        timeout: Long,
        n: Int,
        flags: Int
    ): CharSequence? {
        mIC = refreshInputConnection()

        if (!isConnected()) {
            return null
        }

        val startTime = SystemClock.uptimeMillis()
        val result = try {
            mIC?.getTextAfterCursor(n, flags)
        } catch (e: Exception) {
            // Same defense as getTextBeforeCursor: contract-violating hosts must not crash the IME.
            Log.w(TAG, "getTextAfterCursor threw in host app", e)
            null
        }

        detectLaggyConnection(operation, timeout, startTime)

        return result
    }

    private fun detectLaggyConnection(operation: Int, timeout: Long, startTime: Long) {
        val duration = SystemClock.uptimeMillis() - startTime

        if (duration >= timeout) {
            val operationName = OPERATION_NAMES[operation]
            Log.w(TAG, "Slow InputConnection: $operationName took $duration ms.")
            StatsUtils.onInputConnectionLaggy(operation, duration)
            mLastSlowInputConnectionTime = SystemClock.uptimeMillis()
        } else if (duration < timeout / 5 && hasSlowInputConnection()) {
            mLastSlowInputConnectionTime -= SLOW_INPUTCONNECTION_PERSIST_MS / 2
            Log.d(TAG, "InputConnection: much faster now, reducing persist time")
        }
    }

    fun deleteTextBeforeCursor(beforeLength: Int) {
        if (DEBUG_BATCH_NESTING) checkBatchEdit()

        if (beforeLength <= 0) return // defensive: negative lengths corrupt the local cache offsets

        if (DebugFlags.DEBUG_ENABLED) {
            Log.d(TAG, "deleting $beforeLength characters before cursor")
        }

        val remainingChars = mComposingText.length - beforeLength
        mPendingInFlightDeletions = minOf(mPendingInFlightDeletions + beforeLength, 32)

        if (remainingChars >= 0) {
            mComposingText.setLength(remainingChars)
        } else {
            mComposingText.setLength(0)
            val len = max(mCommittedTextBeforeComposingText.length + remainingChars, 0)
            mCommittedTextBeforeComposingText.setLength(len)
        }

        if (mExpectedSelStart > beforeLength) {
            mExpectedSelStart -= beforeLength
            mExpectedSelEnd -= beforeLength
        } else {
            mExpectedSelEnd -= mExpectedSelStart
            mExpectedSelStart = 0
        }

        if (isConnected()) {
            try {
                mIC?.deleteSurroundingText(beforeLength, 0)
            } catch (e: Exception) {
                Log.w(TAG, "deleteSurroundingText threw in host app", e)
            }
        }

        if (DEBUG_PREVIOUS_TEXT) checkConsistencyForDebug()
    }

    fun deleteSurroundingText(beforeLength: Int, afterLength: Int) {
        if (DEBUG_BATCH_NESTING) checkBatchEdit()

        // defensive: negative lengths corrupt the local cache offsets and are rejected
        // (or crash) by many host InputConnection implementations
        val safeBefore = beforeLength.coerceAtLeast(0)
        val safeAfter = afterLength.coerceAtLeast(0)
        if (safeBefore == 0 && safeAfter == 0) return

        if (DebugFlags.DEBUG_ENABLED) {
            Log.d(TAG, "deleting $safeBefore before and $safeAfter after cursor")
        }

        val remainingChars = mComposingText.length - safeBefore
        if (safeBefore > 0) {
            mPendingInFlightDeletions = minOf(mPendingInFlightDeletions + safeBefore, 32)
        }

        if (remainingChars >= 0) {
            mComposingText.setLength(remainingChars)
        } else {
            mComposingText.setLength(0)
            val len = max(mCommittedTextBeforeComposingText.length + remainingChars, 0)
            mCommittedTextBeforeComposingText.setLength(len)
        }

        if (mExpectedSelStart > safeBefore) {
            mExpectedSelStart -= safeBefore
            mExpectedSelEnd -= safeBefore
        } else {
            mExpectedSelEnd -= mExpectedSelStart
            mExpectedSelStart = 0
        }

        if (isConnected()) {
            try {
                mIC?.deleteSurroundingText(safeBefore, safeAfter)
            } catch (e: Exception) {
                Log.w(TAG, "deleteSurroundingText threw in host app", e)
            }
        }

        if (DEBUG_PREVIOUS_TEXT) checkConsistencyForDebug()
    }

    fun performEditorAction(actionId: Int) {
        mIC = refreshInputConnection()
        val ic = mIC ?: return

        if (mComposingText.isNotEmpty()) {
            finishComposingText()
        }

        try {
            ic.performEditorAction(actionId)
        } catch (e: Exception) {
            // Some hosts throw on editor actions (e.g. custom action views already detached).
            Log.w(TAG, "performEditorAction($actionId) threw in host app", e)
        }
    }

    /**
     * Deletes the selection through the input connection, in order with [setSelection] (a delete key event is not).
     * The cached text ends at the selection start, so it stays as it is.
     */
    fun deleteSelection() {
        if (DEBUG_BATCH_NESTING) checkBatchEdit()
        mExpectedSelEnd = mExpectedSelStart
        mComposingText.setLength(0)
        if (!isConnected()) return
        try {
            mIC?.commitText("", 1)
        } catch (e: Exception) {
            Log.w(TAG, "commitText threw in host app", e)
        }
    }

    fun sendKeyEvent(keyEvent: KeyEvent) {
        if (DEBUG_BATCH_NESTING) checkBatchEdit()

        if (DebugFlags.DEBUG_ENABLED) {
            Log.d(
                TAG,
                "key event with action ${keyEvent.action}, is control: " +
                        Character.isISOControl(keyEvent.unicodeChar)
            )
        }

        if (keyEvent.action == KeyEvent.ACTION_DOWN) {
            if (DEBUG_PREVIOUS_TEXT) checkConsistencyForDebug()

            when (keyEvent.keyCode) {
                KeyEvent.KEYCODE_ENTER -> {
                    mCommittedTextBeforeComposingText.append("\n")
                    mExpectedSelStart += 1
                    mExpectedSelEnd = mExpectedSelStart
                }

                KeyEvent.KEYCODE_DEL -> {
                    val hadSelection = mExpectedSelStart != mExpectedSelEnd
                    if (hadSelection) {
                        mExpectedSelEnd = mExpectedSelStart
                        mComposingText.setLength(0)
                    } else {
                        if (mComposingText.isEmpty()) {
                            if (mCommittedTextBeforeComposingText.isNotEmpty()) {
                                mCommittedTextBeforeComposingText.delete(
                                    mCommittedTextBeforeComposingText.length - 1,
                                    mCommittedTextBeforeComposingText.length
                                )
                            }
                        } else {
                            mComposingText.delete(mComposingText.length - 1, mComposingText.length)
                        }

                        if (mExpectedSelStart > 0) {
                            mExpectedSelStart -= 1
                        }

                        mExpectedSelEnd = mExpectedSelStart
                    }
                }

                KeyEvent.KEYCODE_UNKNOWN -> {
                    val characters = keyEvent.characters
                    if (characters != null) {
                        mCommittedTextBeforeComposingText.append(characters)
                        mExpectedSelStart += characters.length
                        mExpectedSelEnd = mExpectedSelStart
                    }
                }

                else -> {
                    val codePoint = keyEvent.unicodeChar
                    if (!Character.isISOControl(codePoint)) {
                        val text = StringUtils.newSingleCodePointString(codePoint)
                        mCommittedTextBeforeComposingText.append(text)
                        mExpectedSelStart += text.length
                        mExpectedSelEnd = mExpectedSelStart
                    }
                }
            }
        }

        if (isConnected()) {
            try {
                mIC?.sendKeyEvent(keyEvent)
            } catch (e: Exception) {
                Log.w(TAG, "sendKeyEvent threw in host app", e)
            }
        }
    }

    fun setComposingRegion(start: Int, end: Int): Boolean {
        if (DEBUG_BATCH_NESTING) checkBatchEdit()
        if (DEBUG_PREVIOUS_TEXT) checkConsistencyForDebug()

        if (start < 0 || end < start || mExpectedSelStart < 0) return false

        var adjustedStart = start
        val moveBy = mExpectedSelStart - adjustedStart
        if (moveBy < 0) return false

        val textBeforeCursor = getTextBeforeCursor(
            Constants.EDITOR_CONTENTS_CACHE_SIZE + (end - adjustedStart),
            0
        ) ?: return false

        // In case getTextBeforeCursor triggered a cache/cursor reload (e.g. out of sync detection),
        // revalidate that the cursor position is still valid and at or after adjustedStart.
        if (mExpectedSelStart < adjustedStart || mExpectedSelStart < 0) return false

        val charsBeforeCursor = mExpectedSelStart - adjustedStart
        var indexOfStartOfComposingText = (textBeforeCursor.length - charsBeforeCursor).coerceIn(0, textBeforeCursor.length)
        while (indexOfStartOfComposingText < textBeforeCursor.length && Character.isWhitespace(textBeforeCursor[indexOfStartOfComposingText])) {
            indexOfStartOfComposingText++
            adjustedStart++
        }

        if (adjustedStart > end) return false

        val safeIndex = indexOfStartOfComposingText.coerceIn(0, textBeforeCursor.length)
        mCommittedTextBeforeComposingText.setLength(0)
        mComposingText.setLength(0)

        mComposingText.append(
            textBeforeCursor.subSequence(safeIndex, textBeforeCursor.length)
        )

        mCommittedTextBeforeComposingText.append(
            textBeforeCursor.subSequence(0, safeIndex)
        )

        return if (isConnected()) {
            try {
                mIC?.setComposingRegion(adjustedStart, end) ?: false
            } catch (e: Exception) {
                Log.w(TAG, "setComposingRegion threw in host app", e)
                false
            }
        } else {
            false
        }
    }

    fun setComposingTextWithBackgroundColor(
        newComposingText: CharSequence,
        newCursorPosition: Int,
        backgroundColor: Int,
        coloredTextLength: Int
    ): Boolean {
        val composingTextToBeSet = if (backgroundColor == Color.TRANSPARENT) {
            newComposingText
        } else {
            val spannable = SpannableString(newComposingText)
            val backgroundColorSpan = BackgroundColorSpan(backgroundColor)
            val spanLength = minOf(coloredTextLength, spannable.length)

            spannable.setSpan(
                backgroundColorSpan,
                0,
                spanLength,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE or Spanned.SPAN_COMPOSING
            )

            spannable
        }

        return setComposingText(composingTextToBeSet, newCursorPosition)
    }

    fun setComposingText(text: CharSequence, newCursorPosition: Int): Boolean {
        if (DEBUG_BATCH_NESTING) checkBatchEdit()
        if (DEBUG_PREVIOUS_TEXT) checkConsistencyForDebug()

        mExpectedSelStart += text.length - mComposingText.length
        mExpectedSelEnd = mExpectedSelStart

        mComposingText.setLength(0)
        mComposingText.append(text)

        if (isConnected()) {
            if (DebugFlags.DEBUG_ENABLED) {
                Log.d(TAG, "setting composing text of length ${text.length}")
            }
            try {
                mIC?.setComposingText(text, newCursorPosition)
            } catch (e: Exception) {
                Log.w(TAG, "setComposingText threw in host app", e)
                return false
            }
        }

        if (DEBUG_PREVIOUS_TEXT) checkConsistencyForDebug()

        return true
    }

    fun setSelection(start: Int, end: Int): Boolean {
        if (DEBUG_BATCH_NESTING) checkBatchEdit()
        if (DEBUG_PREVIOUS_TEXT) checkConsistencyForDebug()

        if (DebugFlags.DEBUG_ENABLED) {
            Log.d(TAG, "setting selection from $start to $end")
        }

        if (start < 0 || end < 0) {
            return false
        }

        if (start > end) {
            mExpectedSelStart = end
            mExpectedSelEnd = start
        } else {
            mExpectedSelStart = start
            mExpectedSelEnd = end
        }

        if (isConnected()) {
            val isIcValid = try {
                mIC?.setSelection(start, end) ?: false
            } catch (e: Exception) {
                Log.w(TAG, "setSelection threw in host app", e)
                false
            }
            if (!isIcValid) {
                return false
            }
        }

        return reloadTextCache()
    }

    fun performContextMenuAction(actionId: Int): Boolean {
        mIC = refreshInputConnection()

        return if (isConnected()) {
            try {
                mIC?.performContextMenuAction(actionId) ?: false
            } catch (e: Exception) {
                Log.w(TAG, "performContextMenuAction threw in host app", e)
                false
            }
        } else {
            false
        }
    }

    fun selectAll() {
        if (!isConnected()) return

        try {
            if (mExpectedSelStart != mExpectedSelEnd &&
                mExpectedSelStart == 0 &&
                !hasTextAfterCursor()
            ) {
                mIC?.setSelection(mExpectedSelEnd, mExpectedSelEnd)
            } else {
                mIC?.performContextMenuAction(android.R.id.selectAll)
            }
        } catch (e: Exception) {
            Log.w(TAG, "selectAll threw in host app", e)
        }
    }

    fun selectWord(spacingAndPunctuations: SpacingAndPunctuations, script: String) {
        if (!isConnected()) return

        try {
            if (mExpectedSelStart != mExpectedSelEnd) {
                mIC?.setSelection(mExpectedSelEnd, mExpectedSelEnd)
                return
            }

            val range = getWordRangeAtCursor(spacingAndPunctuations, script) ?: return

            mIC?.setSelection(
                mExpectedSelStart - range.getNumberOfCharsInWordBeforeCursor(),
                mExpectedSelStart + range.getNumberOfCharsInWordAfterCursor()
            )
        } catch (e: Exception) {
            Log.w(TAG, "selectWord threw in host app", e)
        }
    }

    fun copyText(getSelection: Boolean) {
        if (getSelection && hasSelection()) {
            if (performContextMenuAction(android.R.id.copy)) {
                return
            }
        }

        var text: CharSequence? = if (getSelection) {
            getSelectedText(InputConnection.GET_TEXT_WITH_STYLES)
        } else {
            null
        }

        if (text == null || text.isEmpty()) {
            val etr = ExtractedTextRequest()
            etr.flags = InputConnection.GET_TEXT_WITH_STYLES
            etr.hintMaxChars = Int.MAX_VALUE

            val et = try {
                mIC?.getExtractedText(etr, 0)
            } catch (e: Exception) {
                Log.w(TAG, "getExtractedText threw in host app", e)
                null
            } ?: return
            text = et.text
        }

        if (text == null || text.isEmpty()) return

        val cm = mParent.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("copied text", text))

        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) {
            KeyboardSwitcher.getInstance()
                .showToast(mParent.getString(R.string.toast_msg_clipboard_copy), true)
        }
    }

    fun commitCorrection(correctionInfo: CorrectionInfo) {
        if (DEBUG_BATCH_NESTING) checkBatchEdit()
        if (DEBUG_PREVIOUS_TEXT) checkConsistencyForDebug()

        if (isConnected()) {
            try {
                mIC?.commitCorrection(correctionInfo)
            } catch (e: Exception) {
                Log.w(TAG, "commitCorrection threw in host app", e)
            }
        }

        if (DEBUG_PREVIOUS_TEXT) checkConsistencyForDebug()
    }

    fun commitCompletion(completionInfo: CompletionInfo?) {
        if (completionInfo == null) return
        if (DEBUG_BATCH_NESTING) checkBatchEdit()
        if (DEBUG_PREVIOUS_TEXT) checkConsistencyForDebug()

        var text: CharSequence? = completionInfo.text

        if (DebugFlags.DEBUG_ENABLED) {
            Log.d(TAG, "committing completion of length ${text?.length ?: 0}")
        }

        if (text == null) {
            text = ""
        }

        mCommittedTextBeforeComposingText.append(text)

        mExpectedSelStart += text.length - mComposingText.length
        mExpectedSelEnd = mExpectedSelStart
        mComposingText.setLength(0)

        if (isConnected()) {
            try {
                mIC?.commitCompletion(completionInfo)
            } catch (e: Exception) {
                Log.w(TAG, "commitCompletion threw in host app", e)
            }
        }

        if (DEBUG_PREVIOUS_TEXT) checkConsistencyForDebug()
    }

    fun getNgramContextFromNthPreviousWord(
        spacingAndPunctuations: SpacingAndPunctuations,
        n: Int
    ): NgramContext {
        mIC = refreshInputConnection()

        if (!isConnected()) {
            return NgramContext.EMPTY_PREV_WORDS_INFO
        }

        val prev = getTextBeforeCursor(NUM_CHARS_TO_GET_BEFORE_CURSOR, 0)

        if (DEBUG_PREVIOUS_TEXT && prev != null) {
            val checkLength = NUM_CHARS_TO_GET_BEFORE_CURSOR - 1

            val reference = if (prev.length <= checkLength) {
                prev.toString()
            } else {
                prev.subSequence(prev.length - checkLength, prev.length).toString()
            }

            val internal = StringBuilder()
                .append(mCommittedTextBeforeComposingText)
                .append(mComposingText)

            if (internal.length > checkLength) {
                internal.delete(0, internal.length - checkLength)

                if (reference != internal.toString()) {
                    val context = "Expected text = $internal\nActual text = $reference"
                    (mParent as LatinIME).debugDumpStateAndCrashWithException(context)
                }
            }
        }

        return NgramContextUtils.getNgramContextFromNthPreviousWord(prev, spacingAndPunctuations, n)
    }

    fun getWordRangeAtCursor(
        spacingAndPunctuations: SpacingAndPunctuations,
        script: String
    ): TextRange? {
        mIC = refreshInputConnection()

        if (!isConnected()) {
            return null
        }

        val before = getTextBeforeCursor(
            NUM_CHARS_TO_GET_BEFORE_CURSOR,
            InputConnection.GET_TEXT_WITH_STYLES
        )

        val after = getTextAfterCursor(
            NUM_CHARS_TO_GET_AFTER_CURSOR,
            InputConnection.GET_TEXT_WITH_STYLES
        )

        if (before == null || after == null) {
            return null
        }

        return getTouchedWordRange(before, after, script, spacingAndPunctuations)
    }

    /** @param readWebEditor ask a web editor for the text, as the cache is emptied there after each commit */
    fun isCursorTouchingWord(
        spacingAndPunctuations: SpacingAndPunctuations,
        checkTextAfter: Boolean,
        readWebEditor: Boolean = false
    ): Boolean {
        if (checkTextAfter && isCursorFollowedByWordCharacter(spacingAndPunctuations)) {
            return true
        }

        if (mComposingText.isNotEmpty()) {
            return true
        }

        val textBeforeCursor = if (readWebEditor && InputTypeUtils.isWebEditor(mParent.currentInputEditorInfo)) {
            getTextBeforeCursor(NUM_CHARS_TO_GET_BEFORE_CURSOR, 0) ?: ""
        } else {
            mCommittedTextBeforeComposingText
        }
        return endsWithWordCodepoint(textBeforeCursor.toString(), spacingAndPunctuations)
    }

    fun isCursorFollowedByWordCharacter(spacingAndPunctuations: SpacingAndPunctuations): Boolean {
        val after = getTextAfterCursor(1, 0)

        if (after.isNullOrEmpty()) {
            return false
        }

        val codePointAfterCursor = Character.codePointAt(after, 0)

        return !spacingAndPunctuations.isWordSeparator(codePointAfterCursor) &&
                !spacingAndPunctuations.isWordConnector(codePointAfterCursor)
    }

    fun removeTrailingSpace() {
        if (DEBUG_BATCH_NESTING) checkBatchEdit()

        val codePointBeforeCursor = codePointBeforeCursor

        if (Constants.CODE_SPACE == codePointBeforeCursor) {
            deleteTextBeforeCursor(1)
        }
    }

    fun sameAsTextBeforeCursor(text: CharSequence): Boolean {
        val beforeText = getTextBeforeCursor(text.length, 0)
        return TextUtils.equals(text, beforeText)
    }

    fun revertDoubleSpacePeriod(spacingAndPunctuations: SpacingAndPunctuations): Boolean {
        if (DEBUG_BATCH_NESTING) checkBatchEdit()

        val textBeforeCursor = getTextBeforeCursor(2, 0)

        if (!TextUtils.equals(spacingAndPunctuations.mSentenceSeparatorAndSpace, textBeforeCursor)) {
            Log.d(
                TAG,
                "Tried to revert double-space combo but we didn't find \"" +
                        spacingAndPunctuations.mSentenceSeparatorAndSpace +
                        "\" just before the cursor."
            )
            return false
        }

        deleteTextBeforeCursor(2)
        commitText(" ", 1)

        return true
    }

    fun revertSwapPunctuation(): Boolean {
        if (DEBUG_BATCH_NESTING) checkBatchEdit()

        val textBeforeCursor = getTextBeforeCursor(2, 0)

        if (textBeforeCursor.isNullOrEmpty() ||
            textBeforeCursor.length < 2 ||
            Constants.CODE_SPACE != textBeforeCursor[1].code
        ) {
            Log.d(TAG, "Tried to revert a swap of punctuation but we didn't find a space just before the cursor.")
            return false
        }

        deleteTextBeforeCursor(2)

        val text = " " + textBeforeCursor.subSequence(0, 1)
        commitText(text, 1)

        return true
    }

    /** Where the selection of the running delete swipe ends, -1 if there is none */
    var swipeSelectionEnd = -1

    fun isBelatedExpectedUpdate(
        oldSelStart: Int,
        newSelStart: Int,
        oldSelEnd: Int,
        newSelEnd: Int,
        composingSpanStart: Int,
        composingSpanEnd: Int
    ): Boolean {
        if (mExpectedSelStart == newSelStart && mExpectedSelEnd == newSelEnd) {
            mPendingInFlightDeletions = 0
            if (composingSpanStart >= 0 && composingSpanEnd >= 0) {
                if (composingSpanEnd - composingSpanStart < mComposingText.length) {
                    return false
                }
            }
            return true
        }

        // a slow editor reports an earlier step of the running delete swipe, which only moves the selection start
        if (newSelEnd == swipeSelectionEnd && mExpectedSelEnd == swipeSelectionEnd && newSelStart != newSelEnd) {
            return true
        }

        if (mExpectedSelStart == oldSelStart &&
            mExpectedSelEnd == oldSelEnd &&
            (oldSelStart != newSelStart || oldSelEnd != newSelEnd)
        ) {
            return false
        }

        val isExpected = (newSelStart == newSelEnd) &&
                (newSelStart - oldSelStart) * (mExpectedSelStart - newSelStart) >= 0 &&
                (newSelEnd - oldSelEnd) * (mExpectedSelEnd - newSelEnd) >= 0
        if (isExpected) {
            val moved = kotlin.math.abs(newSelStart - oldSelStart)
            mPendingInFlightDeletions = maxOf(0, mPendingInFlightDeletions - moved)
        }
        return isExpected
    }

    fun textBeforeCursorLooksLikeURL(): Boolean {
        val text = if (InputTypeUtils.isWebEditor(mParent.currentInputEditorInfo)) {
            getTextBeforeCursor(64, 0) ?: ""
        } else {
            mCommittedTextBeforeComposingText
        }
        return StringUtils.lastPartLooksLikeURL(text)
    }

    fun nonWordCodePointAndNoSpaceBeforeCursor(spacingAndPunctuations: SpacingAndPunctuations): Boolean {
        val text = if (InputTypeUtils.isWebEditor(mParent.currentInputEditorInfo)) {
            getTextBeforeCursor(64, 0) ?: ""
        } else {
            mCommittedTextBeforeComposingText
        }
        return nonWordCodePointAndNoSpaceBeforeCursor(
            text,
            spacingAndPunctuations
        )
    }

    fun spaceBeforeCursor(): Boolean {
        val text = if (InputTypeUtils.isWebEditor(mParent.currentInputEditorInfo)) {
            getTextBeforeCursor(64, 0) ?: ""
        } else {
            mCommittedTextBeforeComposingText
        }
        return text.indexOf(" ") != -1
    }

    val charCountToDeleteBeforeCursor: Int
        get() {
            val lastCodePoint = codePointBeforeCursor

            if (lastCodePoint in 0x0300..0x036F || lastCodePoint in 0x1AB0..0x1DFF || lastCodePoint in 0x20D0..0x20FF) {
                val text = (getTextBeforeCursor(16, 0) ?: "").toString()
                if (text.isNotEmpty()) {
                    var count = 0
                    var i = text.length
                    while (i > 0) {
                        val cp = text.codePointBefore(i)
                        val charCount = Character.charCount(cp)
                        count += charCount
                        i -= charCount
                        val isCombining = cp in 0x0300..0x036F || cp in 0x1AB0..0x1DFF || cp in 0x20D0..0x20FF
                        if (!isCombining) break
                    }
                    if (count > 0) return count
                }
            }

            if (StringUtils.mightBeEmoji(lastCodePoint)) {
                val text = if (InputTypeUtils.isWebEditor(mParent.currentInputEditorInfo)) {
                    (getTextBeforeCursor(32, 0) ?: "").toString()
                } else {
                    mCommittedTextBeforeComposingText.toString() + mComposingText.toString()
                }
                val emojiLength = getFullEmojiAtEnd(text).length

                if (emojiLength > 0) {
                    return emojiLength
                }
            }

            return if (Character.isSupplementaryCodePoint(lastCodePoint)) 2 else 1
        }

    fun hasLetterBeforeLastSpaceBeforeCursor(): Boolean {
        return hasLetterBeforeLastSpaceBeforeCursor(mCommittedTextBeforeComposingText)
    }

    fun wordBeforeCursorMayBeEmail(): Boolean {
        return mCommittedTextBeforeComposingText.lastIndexOf(" ") <
                mCommittedTextBeforeComposingText.lastIndexOf("@")
    }

    fun textBeforeCursorUntilLastWhitespaceOrDoubleSlash(): CharSequence {
        var startIndex = 0
        var previousWasSlash = false

        for (i in mCommittedTextBeforeComposingText.length - 1 downTo 0) {
            val c = mCommittedTextBeforeComposingText[i]

            if (Character.isWhitespace(c)) {
                startIndex = i + 1
                break
            }

            if (c == '/') {
                if (previousWasSlash) {
                    startIndex = i + 2
                    break
                }
                previousWasSlash = true
            } else {
                previousWasSlash = false
            }
        }

        return mCommittedTextBeforeComposingText.subSequence(
            startIndex,
            mCommittedTextBeforeComposingText.length
        )
    }

    fun isInsideDoubleQuoteOrAfterDigit(): Boolean {
        val text = if (InputTypeUtils.isWebEditor(mParent.currentInputEditorInfo)) {
            getTextBeforeCursor(64, 0) ?: ""
        } else {
            mCommittedTextBeforeComposingText
        }
        return StringUtils.isInsideDoubleQuoteOrAfterDigit(text)
    }

    fun tryFixIncorrectCursorPosition() {
        mIC = refreshInputConnection()

        val textBeforeCursor = getTextBeforeCursor(Constants.EDITOR_CONTENTS_CACHE_SIZE, 0)
        val selectedText = if (isConnected()) {
            try {
                mIC?.getSelectedText(0)
            } catch (e: Exception) {
                Log.w(TAG, "getSelectedText threw in host app", e)
                null
            }
        } else null

        if (textBeforeCursor == null ||
            (!TextUtils.isEmpty(selectedText) && mExpectedSelEnd == mExpectedSelStart)
        ) {
            mExpectedSelStart = Constants.NOT_A_CURSOR_POSITION
            mExpectedSelEnd = Constants.NOT_A_CURSOR_POSITION
        } else {
            val textLength = textBeforeCursor.length

            if (textLength < Constants.EDITOR_CONTENTS_CACHE_SIZE &&
                (textLength > mExpectedSelStart || mExpectedSelStart < Constants.EDITOR_CONTENTS_CACHE_SIZE)
            ) {
                val wasEqual = mExpectedSelStart == mExpectedSelEnd

                mExpectedSelStart = textLength

                if (wasEqual || mExpectedSelStart > mExpectedSelEnd) {
                    mExpectedSelEnd = mExpectedSelStart
                }
            } else {
                reloadCursorPosition()
            }
        }
    }

    override fun performPrivateCommand(action: String?, data: Bundle?): Boolean {
        mIC = refreshInputConnection()

        if (!isConnected()) {
            return false
        }

        return try {
            mIC?.performPrivateCommand(action, data) ?: false
        } catch (e: Exception) {
            Log.w(TAG, "performPrivateCommand threw in host app", e)
            false
        }
    }

    val expectedSelectionStart: Int
        get() = mExpectedSelStart

    val expectedSelectionEnd: Int
        get() = mExpectedSelEnd

    fun hasSelection(): Boolean =
        mExpectedSelEnd != mExpectedSelStart &&
        mExpectedSelStart != INVALID_CURSOR_POSITION &&
        mExpectedSelEnd != INVALID_CURSOR_POSITION

    fun isCursorPositionKnown(): Boolean = INVALID_CURSOR_POSITION != mExpectedSelStart

    /** Latest cursor anchor info the editor sent (needs [requestCursorUpdates] with monitoring), or null. */
    @Volatile var lastCursorAnchorInfo: CursorAnchorInfo? = null

    /**
     * Asks the editor for the geometry of the characters inside [bounds] (editor coordinates), without touching
     * the selection or sending key events. Android 14+ only; [callback] runs on the main thread with null if the
     * editor doesn't support the request or failed. Returns false if the request could not be sent at all.
     */
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    fun requestTextBoundsInfo(bounds: RectF, callback: (TextBoundsInfo?) -> Unit): Boolean {
        val ic = mIC ?: return false
        val mainHandler = Handler(Looper.getMainLooper())
        return try {
            ic.requestTextBoundsInfo(bounds, Executor { mainHandler.post(it) }, Consumer<TextBoundsInfoResult> { result ->
                callback(if (result.resultCode == TextBoundsInfoResult.CODE_SUCCESS) result.textBoundsInfo else null)
            })
            true
        } catch (e: Exception) {
            Log.w(TAG, "requestTextBoundsInfo failed", e)
            false
        }
    }

    fun requestCursorUpdates(enableMonitor: Boolean, requestImmediateCallback: Boolean): Boolean {
        mIC = refreshInputConnection()

        if (!isConnected()) {
            return false
        }

        val cursorUpdateMode =
            (if (enableMonitor) InputConnection.CURSOR_UPDATE_MONITOR else 0) or
                    (if (requestImmediateCallback) InputConnection.CURSOR_UPDATE_IMMEDIATE else 0)

        return try {
            mIC?.requestCursorUpdates(cursorUpdateMode) ?: false
        } catch (e: Exception) {
            Log.w(TAG, "requestCursorUpdates threw in host app", e)
            false
        }
    }

    companion object {
        private const val SELECT_ALL_TIMEOUT_MS = 1_000L
        private const val TAG = "RichInputConnection"
        private const val DBG = false
        private const val DEBUG_PREVIOUS_TEXT = false
        private const val DEBUG_BATCH_NESTING = false

        private const val NUM_CHARS_TO_GET_BEFORE_CURSOR = 40
        private const val NUM_CHARS_TO_GET_AFTER_CURSOR = 40
        private const val INVALID_CURSOR_POSITION = -1

        private const val SLOW_INPUT_CONNECTION_ON_FULL_RELOAD_MS = 300L
        private const val SLOW_INPUT_CONNECTION_ON_PARTIAL_RELOAD_MS = 200L

        private const val OPERATION_GET_TEXT_BEFORE_CURSOR = 0
        private const val OPERATION_GET_TEXT_AFTER_CURSOR = 1
        private const val OPERATION_GET_WORD_RANGE_AT_CURSOR = 2
        private const val OPERATION_RELOAD_TEXT_CACHE = 3

        val OPERATION_NAMES = arrayOf(
            "GET_TEXT_BEFORE_CURSOR",
            "GET_TEXT_AFTER_CURSOR",
            "GET_WORD_RANGE_AT_CURSOR",
            "RELOAD_TEXT_CACHE"
        )

        private val SLOW_INPUTCONNECTION_PERSIST_MS = TimeUnit.MINUTES.toMillis(2)
        private const val LARGE_COMMIT_GUARD_DURATION_MS = 3000L
    }
}
