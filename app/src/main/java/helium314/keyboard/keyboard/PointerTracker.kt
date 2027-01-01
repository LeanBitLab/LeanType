/*
 * Copyright (C) 2010 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.keyboard

import android.content.res.Resources
import android.content.res.TypedArray
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import helium314.keyboard.event.HapticEvent
import helium314.keyboard.keyboard.internal.BatchInputArbiter
import helium314.keyboard.keyboard.internal.BatchInputArbiter.BatchInputArbiterListener
import helium314.keyboard.keyboard.internal.BogusMoveEventDetector
import helium314.keyboard.keyboard.internal.DrawingProxy
import helium314.keyboard.keyboard.internal.GestureEnabler
import helium314.keyboard.keyboard.internal.GestureStrokeDrawingParams
import helium314.keyboard.keyboard.internal.GestureStrokeDrawingPoints
import helium314.keyboard.keyboard.internal.GestureStrokeRecognitionParams
import helium314.keyboard.keyboard.internal.PointerTrackerQueue
import helium314.keyboard.keyboard.internal.TimerProxy
import helium314.keyboard.keyboard.internal.TypingTimeRecorder
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.latin.R
import helium314.keyboard.latin.common.Constants
import helium314.keyboard.latin.common.CoordinateUtils
import helium314.keyboard.latin.common.InputPointers
import helium314.keyboard.latin.define.DebugFlags
import helium314.keyboard.latin.settings.Defaults
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.SettingsValues
import helium314.keyboard.latin.utils.Log
import helium314.keyboard.latin.utils.dpToPx
import java.util.ArrayList
import java.util.Locale
import java.util.WeakHashMap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

class PointerTracker private constructor(
    val mPointerId: Int
) : PointerTrackerQueue.Element, BatchInputArbiterListener {

    internal class PointerTrackerParams(mainKeyboardViewAttr: TypedArray) {
        val mKeySelectionByDraggingFinger: Boolean = mainKeyboardViewAttr.getBoolean(
            R.styleable.MainKeyboardView_keySelectionByDraggingFinger, false
        )
        val mTouchNoiseThresholdTime: Int = mainKeyboardViewAttr.getInt(
            R.styleable.MainKeyboardView_touchNoiseThresholdTime, 0
        )
        val mTouchNoiseThresholdDistance: Int = mainKeyboardViewAttr.getDimensionPixelSize(
            R.styleable.MainKeyboardView_touchNoiseThresholdDistance, 0
        )
        val mSuppressKeyPreviewAfterBatchInputDuration: Int = mainKeyboardViewAttr.getInt(
            R.styleable.MainKeyboardView_suppressKeyPreviewAfterBatchInputDuration, 0
        )
        val mKeyRepeatStartTimeout: Int = mainKeyboardViewAttr.getInt(
            R.styleable.MainKeyboardView_keyRepeatStartTimeout, 0
        )
        val mKeyRepeatInterval: Int = mainKeyboardViewAttr.getInt(
            R.styleable.MainKeyboardView_keyRepeatInterval, 0
        )
    }

    // The KeyDetector is set whenever the down event is processed. Also this is updated
    // when new Keyboard is set by setKeyDetector(KeyDetector).
    private var mKeyDetector = KeyDetector()
    private var mKeyboard: Keyboard? = null
    private val mBogusMoveEventDetector = BogusMoveEventDetector()

    private var mIsDetectingGesture = false // per PointerTracker.

    // The position and time at which first down event occurred.
    private var mDownTime = 0L
    private val mDownCoordinates = CoordinateUtils.newInstance()
    private var mUpTime = 0L

    // The current key where this pointer is.
    private var mCurrentKey: Key? = null
    // The position where the current key was recognized for the first time.
    private var mKeyX = 0
    private var mKeyY = 0

    // Last pointer position.
    private var mLastX = 0
    private var mLastY = 0
    private var mStartX = 0
    /** words selected by the word delete swipe, see [WordSwipeCurve] */
    private var mDeleteSwipeWords = 0
    /** the delete swipe has selected lines: from then on words move in even steps, as the curve no longer applies */
    private var mDeleteSwipeLineMoved = false
    private var mStartY = 0
    private var mDeleteRunX = 0
    private var mDeleteRunY = 0
    private var mStartTime = 0L
    private var mInHorizontalSwipe = false
    private var mInVerticalSwipe = false
    private var mSelectingBySwipe = false
    private var mVerticalSwipeAction = KeyboardActionListener.SWIPE_NO_ACTION

    // true if keyboard layout has been changed.
    private var mKeyboardLayoutHasBeenChanged = false

    // True as long as every keyboard change since the flag above was last reset only dropped the one-shot
    // (automatic or manual) shift of the same alphabet layout. Such a change must not make us
    // re-detect the key on release, see detectAndSendKey.
    private var mOnlyShiftStateHasChanged = true
    private var mHadOlderNonModifierOnDown = false
    private var keyboardChangeOccupiedHeightDifference = 0

    // true if this pointer is no longer triggering any action because it has been canceled.
    private var mIsTrackingForActionDisabled = false

    // the popup keys panel currently being shown. equals null if no panel is active.
    private var mPopupKeysPanel: PopupKeysPanel? = null

    // true if this pointer is in the dragging finger mode.
    private var mIsInDraggingFinger = false
    // true if this pointer is sliding from a modifier key and in the sliding key input mode,
    // so that further modifier keys should be ignored.
    private var mIsInSlidingKeyInput = false
    // if not a NOT_A_CODE, the key of this code is repeating
    private var mCurrentRepeatingKeyCode = Constants.NOT_A_CODE

    // true if dragging finger is allowed.
    private var mIsAllowedDraggingFinger = false
    // true if a keyswipe gesture is enabled and warranted.
    private var mKeySwipeAllowed = false
    private var deferredSwipeModifier = false
    private var mFullSwipeStarted = false

    // Keep the selected direction and threshold stable for the life of this pointer.
    private var layoutFlickDistance = sPointerStep
    private val stroke = FlickStroke()
    private var mFlicks: List<KeyFlick?>? = null
    private var mFlickDirection: FlickDirection? = null
    private var mFlick: KeyFlick? = null

    private var mInTouchpadMode = false
    private var mTouchpadLastX = 0
    private var mTouchpadLastY = 0
    // Accumulators for fractional movement
    private var mTouchpadAccX = 0
    private var mTouchpadAccY = 0

    private val mBatchInputArbiter: BatchInputArbiter = BatchInputArbiter(
        mPointerId,
        sGestureStrokeRecognitionParams ?: GestureStrokeRecognitionParams.DEFAULT
    )
    val gestureStrokeDrawingPoints: GestureStrokeDrawingPoints = GestureStrokeDrawingPoints(
        requireNotNull(sGestureStrokeDrawingParams) { "sGestureStrokeDrawingParams must be initialized before creating PointerTracker" }
    )

    // Returns true if keyboard has been changed by this callback.
    private fun callListenerOnPressAndCheckKeyboardLayoutChange(key: Key, repeatCount: Int): Boolean {
        // While gesture input is going on, this method should be a no-operation. But when gesture
        // input has been canceled, sInGesture and mIsDetectingGesture are set to false.
        // To keep this method is a no-operation, mIsTrackingForActionDisabled should also be taken account of.
        if (sInGesture || mIsDetectingGesture || mIsTrackingForActionDisabled) {
            return false
        }
        val ignoreModifierKey = mIsInDraggingFinger && key.isModifier()
        if (DEBUG_LISTENER) {
            Log.d(TAG, String.format(Locale.US, "[%d] onPress    : %s%s%s%s", mPointerId,
                Constants.printableCode(key.code),
                if (ignoreModifierKey) " ignoreModifier" else "",
                if (key.isEnabled) "" else " disabled",
                if (repeatCount > 0) " repeatCount=$repeatCount" else ""))
        }
        if (ignoreModifierKey) {
            return false
        }
        if (key.isEnabled) {
            val isSinglePointer = getActivePointerTrackerCount() == 1 || !hasOlderLetterKeyDown()
            sListener.onPressKey(key.code, repeatCount, isSinglePointer, HapticEvent.KEY_PRESS)
            val keyboardLayoutHasBeenChanged = mKeyboardLayoutHasBeenChanged
            mKeyboardLayoutHasBeenChanged = false
            getTimerProxy().startTypingStateTimer(key)
            return keyboardLayoutHasBeenChanged
        }
        return false
    }

    // Note that we need primaryCode argument because the keyboard may in shifted state and the
    // primaryCode is different from Key.mKeyCode.
    private fun callListenerOnCodeInput(
        key: Key, primaryCode: Int, x: Int, y: Int, eventTime: Long, isKeyRepeat: Boolean,
        swipe: KeyFlick? = null
    ) {
        val ignoreModifierKey = mIsInDraggingFinger && key.isModifier() && key.code != KeyCode.NUMPAD
        val altersCode = swipe == null && key.altCodeWhileTyping() && getTimerProxy().isTypingState() && !isClearlyInsideKey(key, x, y)
        val code = if (altersCode) key.altCode else primaryCode
        if (DEBUG_LISTENER) {
            val output = if (code == KeyCode.MULTIPLE_CODE_POINTS) swipe?.outputText ?: key.outputText else Constants.printableCode(code)
            Log.d(TAG, String.format(Locale.US, "[%d] onCodeInput: %4d %4d %s%s%s%s", mPointerId, x, y,
                output, if (ignoreModifierKey) " ignoreModifier" else "",
                if (altersCode) " altersCode" else "", if (key.isEnabled) "" else " disabled"))
        }
        if (ignoreModifierKey || (!key.isEnabled && !altersCode)) return
        dispatchWithTraining(key, code) {
            deliverInput(key, code, x, y, eventTime, isKeyRepeat, swipe)
        }
    }

    private fun deliverInput(
        key: Key, code: Int, x: Int, y: Int, eventTime: Long, isKeyRepeat: Boolean, swipe: KeyFlick?
    ) {
        if (code != KeyCode.NOT_SPECIFIED) {
            sTypingTimeRecorder?.onCodeInput(code, eventTime)
            if (code == KeyCode.MULTIPLE_CODE_POINTS) {
                sListener.onTextInput(swipe?.outputText ?: key.outputText)
            } else if (code != KeyCode.NOT_SPECIFIED) {
                if (swipe == null && mKeyboard?.hasProximityCharsCorrection(code) == true) {
                    sListener.onCodeInput(code, x, y, isKeyRepeat)
                } else {
                    sListener.onCodeInput(code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, isKeyRepeat)
                }
            }
        }
    }

    private val training get() = (sDrawingProxy as? MainKeyboardView)?.training

    private fun canPress(key: Key): Boolean {
        val session = training ?: return true
        // Space and Delete can already move the cursor on MOVE. Letters can wait for an older thumb.
        if (key.code == KeyCode.DELETE || key.code == Constants.CODE_SPACE) return session.accepts(key)
        return sPointerTrackerQueue.hasNonModifierKeyOlderThan(this) || session.accepts(key)
    }

    private inline fun dispatchWithTraining(key: Key, code: Int, dispatch: () -> Unit) {
        val session = training
        if (session == null) dispatch() else session.dispatch(key, code, dispatch)
    }

    // Note that we need primaryCode argument because the keyboard may be in shifted state and the
    // primaryCode is different from Key.mKeyCode.
    private fun callListenerOnRelease(key: Key, primaryCode: Int, withSliding: Boolean) {
        if (sInGesture || mIsDetectingGesture || mIsTrackingForActionDisabled) {
            return
        }
        val ignoreModifierKey = mIsInDraggingFinger && key.isModifier()
        if (DEBUG_LISTENER) {
            Log.d(TAG, String.format(Locale.US, "[%d] onRelease  : %s%s%s%s", mPointerId,
                Constants.printableCode(primaryCode),
                if (withSliding) " sliding" else "", if (ignoreModifierKey) " ignoreModifier" else "",
                if (key.isEnabled) "" else " disabled"))
        }
        if (ignoreModifierKey) {
            return
        }
        if (key.isEnabled) {
            sListener.onReleaseKey(primaryCode, withSliding)
        }
    }

    private fun callListenerOnFinishSlidingInput() {
        if (DEBUG_LISTENER) {
            Log.d(TAG, String.format(Locale.US, "[%d] onFinishSlidingInput", mPointerId))
        }
        sListener.onFinishSlidingInput()
    }

    private fun callListenerOnCancelInput() {
        if (DEBUG_LISTENER) {
            Log.d(TAG, String.format(Locale.US, "[%d] onCancelInput", mPointerId))
        }
        sListener.onCancelInput()
    }

    private fun setKeyDetectorInner(keyDetector: KeyDetector) {
        val keyboard = keyDetector.getKeyboard() ?: return
        if (keyDetector === mKeyDetector && keyboard === mKeyboard) {
            return
        }
        val oldKeyboard = mKeyboard
        if (oldKeyboard != null) {
            // changing keyboards may change height
            // since y is measured from top of view, this change needs to be considered in some places
            keyboardChangeOccupiedHeightDifference = keyboard.mOccupiedHeight - oldKeyboard.mOccupiedHeight
        }
        val onlyShiftStateChanged = oldKeyboard != null && isOnlyShiftStateChange(oldKeyboard, keyboard)
        val shouldPreserveShift = onlyShiftStateChanged && !mHadOlderNonModifierOnDown
        mOnlyShiftStateHasChanged = if (mKeyboardLayoutHasBeenChanged) mOnlyShiftStateHasChanged && shouldPreserveShift
                                    else shouldPreserveShift
        mKeyDetector = keyDetector
        mKeyboard = keyboard
        // Mark that keyboard layout has been changed.
        mKeyboardLayoutHasBeenChanged = true
        val keyWidth = keyboard.mMostCommonKeyWidth
        val keyHeight = keyboard.mMostCommonKeyHeight
        mBatchInputArbiter.setKeyboardGeometry(keyWidth, keyboard.mOccupiedHeight)
        mBogusMoveEventDetector.setKeyboardGeometry(keyWidth, keyHeight)
    }

    /**
     * True if [newKb] is the same alphabet keyboard as [oldKb], but the one-shot shift (automatic or manual)
     * has been dropped. This happens when a second finger touches a key while the first one is still down.
     * The opposite direction (e.g. chording with the shift key) is not matched, as re-detecting the key
     * is intended there.
     */
    private fun isOnlyShiftStateChange(oldKb: Keyboard, newKb: Keyboard): Boolean {
        val oldId = oldKb.mId
        val newId = newKb.mId
        return oldId.isAlphabetKeyboard && newId.isAlphabetKeyboard
                && oldId.mSubtype == newId.mSubtype
                && oldId.mHeight == newId.mHeight
    }

    /**
     * True if [newCode], found at the same position after the layout changed because of this key press,
     * matches [pressedCode]. Letters that only differ in case match on alphabet shift changes.
     */
    private fun isSameKeyOnChangedLayout(newCode: Int, pressedCode: Int): Boolean {
        if (newCode == pressedCode) return true
        if (newCode <= 0 || pressedCode <= 0) return false
        return Character.toLowerCase(newCode) == Character.toLowerCase(pressedCode)
    }

    private fun hasOlderLetterKeyDown(): Boolean = sPointerTrackerQueue.hasOlderNonModifierElementMatching(this) {
        val code = (it as? PointerTracker)?.mCurrentKey?.code ?: return@hasOlderNonModifierElementMatching false
        code > 0 && Character.isLetter(code)
    }

    override fun isInDraggingFinger(): Boolean = mIsInDraggingFinger

    val key: Key? get() = mCurrentKey

    override fun isModifier(): Boolean = mCurrentKey?.isModifier() == true

    fun getKeyOn(x: Int, y: Int): Key? = mKeyDetector.detectHitKey(x, y)

    private fun setReleasedKeyGraphics(key: Key?, withAnimation: Boolean) {
        if (key == null || sDrawingProxy == null) {
            return
        }

        sDrawingProxy?.onKeyReleased(key, withAnimation)

        if (key.isShift()) {
            mKeyboard?.mShiftKeys?.forEach { shiftKey ->
                if (shiftKey !== key) {
                    sDrawingProxy?.onKeyReleased(shiftKey, false)
                }
            }
        }

        if (key.altCodeWhileTyping()) {
            val altCode = key.altCode
            val altKey = mKeyboard?.getKey(altCode)
            if (altKey != null) {
                sDrawingProxy?.onKeyReleased(altKey, false)
            }
            mKeyboard?.mAltCodeKeysWhileTyping?.forEach { k ->
                if (k !== key && k.altCode == altCode) {
                    sDrawingProxy?.onKeyReleased(k, false)
                }
            }
        }
    }

    private fun setPressedKeyGraphics(key: Key?, eventTime: Long) {
        if (key == null) {
            return
        }

        // Even if the key is disabled, it should respond if it is in the altCodeWhileTyping state.
        val altersCode = key.altCodeWhileTyping() && getTimerProxy().isTypingState()
        val needsToUpdateGraphics = key.isEnabled || altersCode
        if (!needsToUpdateGraphics || sDrawingProxy == null) {
            return
        }

        val noKeyPreview = sInGesture || needsToSuppressKeyPreviewPopup(eventTime)
        sDrawingProxy?.onKeyPressed(key, !noKeyPreview)

        if (key.isShift()) {
            mKeyboard?.mShiftKeys?.forEach { shiftKey ->
                if (shiftKey !== key) {
                    sDrawingProxy?.onKeyPressed(shiftKey, false)
                }
            }
        }

        if (altersCode) {
            val altCode = key.altCode
            val altKey = mKeyboard?.getKey(altCode)
            if (altKey != null) {
                sDrawingProxy?.onKeyPressed(altKey, false)
            }
            mKeyboard?.mAltCodeKeysWhileTyping?.forEach { k ->
                if (k !== key && k.altCode == altCode) {
                    sDrawingProxy?.onKeyPressed(k, false)
                }
            }
        }
    }

    fun getLastCoordinates(outCoords: IntArray) {
        CoordinateUtils.set(outCoords, mLastX, mLastY)
    }

    val downTime: Long get() = mDownTime

    fun getDownCoordinates(outCoords: IntArray) {
        CoordinateUtils.copy(outCoords, mDownCoordinates)
    }

    private fun onDownKey(x: Int, y: Int, eventTime: Long, hit: Key?): Key? {
        mDownTime = eventTime
        CoordinateUtils.set(mDownCoordinates, x, y)
        mBogusMoveEventDetector.onDownKey()
        recordMovement(x, y)
        return onMoveToNewKey(hit, x, y)
    }

    private fun onMoveKeyInternal(x: Int, y: Int): Key? {
        recordMovement(x, y)
        return getKeyOn(x, y)
    }

    private fun recordMovement(x: Int, y: Int) {
        mBogusMoveEventDetector.onMoveKey(getDistance(x, y, mLastX, mLastY))
        mLastX = x
        mLastY = y
    }

    private fun onMoveKey(x: Int, y: Int): Key? =
        onMoveKeyInternal(x, y)?.takeIf { isShowingPopupKeysPanel() || canPress(it) }

    private fun onMoveToNewKey(newKey: Key?, x: Int, y: Int): Key? {
        mCurrentKey = newKey
        mKeyX = x
        mKeyY = y
        return newKey
    }

    // an older finger whose popup the gesture closed is action-disabled and never positions the preview
    private fun isOldestTrackerInQueue(): Boolean {
        val oldest = sPointerTrackerQueue.getOldestElement()
        return oldest === this || (oldest as? PointerTracker)?.mIsTrackingForActionDisabled == true
    }

    // Implements BatchInputArbiterListener.
    override fun onStartBatchInput() {
        if (DEBUG_LISTENER) {
            Log.d(TAG, String.format(Locale.US, "[%d] onStartBatchInput", mPointerId))
        }
        sListener.onStartBatchInput()
        dismissAllPopupKeysPanels()
        getTimerProxy().cancelLongPressTimersOf(this)
    }

    private fun showGestureTrail() {
        if (mIsTrackingForActionDisabled) {
            return
        }
        // A gesture floating preview text will be shown at the oldest pointer/finger on the screen.
        sDrawingProxy?.showGestureTrail(this, isOldestTrackerInQueue())
    }

    fun updateBatchInputByTimer(syntheticMoveEventTime: Long) {
        mBatchInputArbiter.updateBatchInputByTimer(syntheticMoveEventTime, this)
    }

    // Implements BatchInputArbiterListener.
    override fun onUpdateBatchInput(aggregatedPointers: InputPointers, moveEventTime: Long) {
        if (DEBUG_LISTENER) {
            Log.d(TAG, String.format(Locale.US, "[%d] onUpdateBatchInput: batchPoints=%d", mPointerId,
                aggregatedPointers.pointerSize))
        }
        sListener.onUpdateBatchInput(aggregatedPointers)
    }

    // Implements BatchInputArbiterListener.
    override fun onStartUpdateBatchInputTimer() {
        getTimerProxy().startUpdateBatchInputTimer(this)
    }

    // Implements BatchInputArbiterListener.
    override fun onEndBatchInput(aggregatedPointers: InputPointers, upEventTime: Long) {
        sTypingTimeRecorder?.onEndBatchInput(upEventTime)
        getTimerProxy().cancelAllUpdateBatchInputTimers()
        // the gesture belongs to whichever finger started it: a finger whose popup was closed by the gesture
        // (long press, then swipe with the other hand) must still end it, or the preview and tail result are lost
        if (mIsTrackingForActionDisabled && !sInGesture) {
            return
        }
        if (DEBUG_LISTENER) {
            Log.d(TAG, String.format(Locale.US, "[%d] onEndBatchInput   : batchPoints=%d",
                mPointerId, aggregatedPointers.pointerSize))
        }
        sListener.onEndBatchInput(aggregatedPointers)
    }

    private fun cancelBatchInput() {
        cancelAllPointerTrackers()
        mIsDetectingGesture = false
        if (!sInGesture) {
            return
        }
        sInGesture = false
        if (DEBUG_LISTENER) {
            Log.d(TAG, String.format(Locale.US, "[%d] onCancelBatchInput", mPointerId))
        }
        sListener.onCancelBatchInput()
    }

    fun processMotionEvent(me: MotionEvent, keyDetector: KeyDetector) {
        val action = me.actionMasked
        val eventTime = me.eventTime
        if (action == MotionEvent.ACTION_MOVE) {
            // When this pointer is the only active pointer and is showing a popup keys panel,
            // we should ignore other pointers' motion event.
            val shouldIgnoreOtherPointers = isShowingPopupKeysPanel() && getActivePointerTrackerCount() == 1
            val pointerCount = me.pointerCount
            for (index in 0 until pointerCount) {
                val id = me.getPointerId(index)
                if (shouldIgnoreOtherPointers && id != mPointerId) {
                    continue
                }
                val x = me.getX(index).toInt()
                val y = me.getY(index).toInt()
                val tracker = getPointerTracker(id)
                tracker.onMoveEvent(x, y, eventTime, me, index)
            }
            return
        }
        val index = me.actionIndex
        val x = me.getX(index).toInt()
        val y = me.getY(index).toInt()
        when (action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> onDownEvent(x, y, eventTime, keyDetector)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> onUpEvent(x, y, eventTime)
            MotionEvent.ACTION_CANCEL -> onCancelEvent(x, y, eventTime)
        }
    }

    private fun onDownEvent(
        x: Int, y: Int, eventTime: Long, keyDetector: KeyDetector
    ) {
        setKeyDetectorInner(keyDetector)
        if (DEBUG_EVENT) {
            printTouchEvent("onDownEvent:", x, y, eventTime)
        }
        // Naive up-to-down noise filter.
        val deltaT = eventTime - mUpTime
        val params = sParams
        if (params != null && deltaT < params.mTouchNoiseThresholdTime) {
            val distance = getDistance(x, y, mLastX, mLastY)
            if (distance < params.mTouchNoiseThresholdDistance) {
                if (DEBUG_MODE) {
                    Log.w(TAG, String.format(Locale.US, "[%d] onDownEvent: ignore potential noise: time=%d distance=%d",
                        mPointerId, deltaT, distance))
                }
                cancelTrackingForAction()
                return
            }
        }

        val key = getKeyOn(x, y)
        if (key != null && !canPress(key)) return cancelTrackingForAction()
        mBogusMoveEventDetector.onActualDownEvent(x, y)
        val hit = if (key != null && key.isModifier()) {
            if (sInGesture) return
            // Releasing older pointers can switch the layout under this modifier.
            sPointerTrackerQueue.releaseAllPointers(eventTime)
            getKeyOn(x, y)
        } else key
        sPointerTrackerQueue.add(this)
        onDownEventInternal(x, y, eventTime, hit)
        if (!sGestureEnabler.shouldHandleGesture()) {
            return
        }
        // A gesture should start only from a non-modifier key. Note that the gesture detection is
        // disabled when the key is repeating.
        mIsDetectingGesture = mKeyboard?.mId?.supportsGlide == true &&
                key != null && !key.isModifier() && !isAnyKeySwiping()
        if (mIsDetectingGesture) {
            mBatchInputArbiter.addDownEventPoint(x, y, eventTime,
                sTypingTimeRecorder?.lastLetterTypingTime ?: 0L, getActivePointerTrackerCount())
            gestureStrokeDrawingPoints.onDownEvent(
                x, y, mBatchInputArbiter.getElapsedTimeSinceFirstDown(eventTime)
            )
        }
    }

    fun isShowingPopupKeysPanel(): Boolean = mPopupKeysPanel != null

    private fun dismissPopupKeysPanel() {
        if (isShowingPopupKeysPanel()) {
            mPopupKeysPanel?.dismissPopupKeysPanel()
            mPopupKeysPanel = null
            mIsTrackingForActionDisabled = true
        }
    }

    private fun onDownEventInternal(x: Int, y: Int, eventTime: Long, hit: Key?) {
        var key = onDownKey(x, y, eventTime, hit)
        val isEmojiClipBottomRow = mKeyboard?.mId?.isEmojiClipBottomRow == true
        mIsAllowedDraggingFinger = (sParams?.mKeySelectionByDraggingFinger == true) ||
                (key != null && key.isModifier() && !(isEmojiClipBottomRow && key.code == KeyCode.ALPHA)) ||
                mKeyDetector.alwaysAllowsKeySelectionByDraggingFinger()
        mFullSwipeStarted = false
        resetFlick()
        mFlicks = mKeyboard?.let { keyboard -> key?.let { KeyFlick.allOf(it, keyboard) } }
        if (mFlicks is LayoutFlicks) {
            // The grid uses a shorter travel than ordinary letter flicks. Scale both with the user's setting.
            layoutFlickDistance = (sPointerStep * Settings.getValues().mFlickDistance / Defaults.PREF_FLICK_DISTANCE).coerceAtLeast(1)
        }
        mKeySwipeAllowed = key != null && isSwiper(key) && !sInGesture
        deferredSwipeModifier = mKeySwipeAllowed && key?.layoutFlicks != null && key.isModifier()
        mHadOlderNonModifierOnDown = hasOlderLetterKeyDown()
        mKeyboardLayoutHasBeenChanged = false
        mOnlyShiftStateHasChanged = !mHadOlderNonModifierOnDown
        mIsTrackingForActionDisabled = false
        resetKeySelectionByDraggingFinger()
        if (key != null) {
            val pressedKey = key
            if (!deferredSwipeModifier && callListenerOnPressAndCheckKeyboardLayoutChange(pressedKey, 0)) {
                val yOffset = keyboardChangeOccupiedHeightDifference
                keyboardChangeOccupiedHeightDifference = 0
                CoordinateUtils.set(mDownCoordinates, x, y + yOffset)
                val newKey = mKeyDetector.detectHitKey(x, y + yOffset)
                if (newKey != null && isSameKeyOnChangedLayout(newKey.code, pressedKey.code)) {
                    key = onDownKey(x, y + yOffset, eventTime, newKey)
                } else {
                    key = null
                    mCurrentKey = pressedKey
                    mKeyX = x
                    mKeyY = y
                }
            }

            if (key != null) {
                startRepeatKey(key)
                startLongPressTimer(key)
                setPressedKeyGraphics(key, eventTime)
            }
            mStartX = x
            mDeleteSwipeWords = 0
            mDeleteSwipeLineMoved = false
            mStartY = y
            mDeleteRunX = x
            mDeleteRunY = y
            mStartTime = System.currentTimeMillis()
        }
    }

    private fun startKeySelectionByDraggingFinger(key: Key) {
        if (!mIsInDraggingFinger) {
            val code = key.code
            val isEmojiClipBottomRow = mKeyboard?.mId?.isEmojiClipBottomRow == true
            mIsInSlidingKeyInput = key.isModifier() && code != KeyCode.CTRL_LOCK && code != KeyCode.ALT_LOCK &&
                    code != KeyCode.FN_LOCK && code != KeyCode.META_LOCK && !(isEmojiClipBottomRow && code == KeyCode.ALPHA)
        }
        mIsInDraggingFinger = true
    }

    private fun resetKeySelectionByDraggingFinger() {
        mIsInDraggingFinger = false
        mIsInSlidingKeyInput = false
        sDrawingProxy?.showSlidingKeyInputPreview(null)
    }

    private fun dispatchDeferredSwipeModifier(key: Key) {
        deferredSwipeModifier = false
        if (callListenerOnPressAndCheckKeyboardLayoutChange(key, 0)) {
            keyboardChangeOccupiedHeightDifference = 0
        }
    }

    private fun isSwiper(key: Key?): Boolean {
        if (key == null) return false
        if (key.layoutFlicks != null) return true
        val sv = Settings.getValues()
        if (key.code == KeyCode.DELETE && sv.mDeleteSwipeEnabled) return true
        val hasSpaceSwipeAction = sv.mSpaceSwipeHorizontal != KeyboardActionListener.SWIPE_NO_ACTION ||
                sv.mSpaceSwipeVertical != KeyboardActionListener.SWIPE_NO_ACTION ||
                sv.mSpaceSwipeVerticalDown != KeyboardActionListener.SWIPE_NO_ACTION
        if (key.code == Constants.CODE_SPACE && hasSpaceSwipeAction) return true
        if (sv.mFullKeyboardSwipe != KeyboardActionListener.SWIPE_NO_ACTION) {
            return !key.isModifier() && key.code != KeyCode.DELETE
        }
        return false
    }

    // Glide is shared by all fingers. A key swipe belongs only to its own pointer.
    private fun isAnyKeySwiping(): Boolean {
        if (mKeySwipeAllowed) return true
        for (i in sTrackers.indices) {
            val other = sTrackers[i]
            if (other !== this && other.mKeySwipeAllowed && other.mCurrentKey != null && other.isInOperation) return true
        }
        return false
    }

    private fun onGestureMoveEvent(
        x: Int, y: Int, eventTime: Long, isMajorEvent: Boolean, key: Key?
    ) {
        if (!mIsDetectingGesture || isAnyKeySwiping()) {
            return
        }
        val onValidArea = mBatchInputArbiter.addMoveEventPoint(
            x, y, eventTime, isMajorEvent, this
        )
        // If the move event goes out from valid batch input area, cancel batch input.
        if (!onValidArea) {
            if (isShowingPopupKeysPanel()) {
                // A tall popup (e.g. Vietnamese 'a', 5 rows) reaches above the gesture area: stop
                // gesture detection only, cancelling all trackers would dismiss the popup (#920)
                mIsDetectingGesture = false
                return
            }
            cancelBatchInput()
            return
        }
        gestureStrokeDrawingPoints.onMoveEvent(
            x, y, mBatchInputArbiter.getElapsedTimeSinceFirstDown(eventTime)
        )
        // If the PopupKeysPanel is showing then do not attempt to enter gesture mode.
        if (isShowingPopupKeysPanel()) {
            return
        }
        if (!sInGesture && key != null && Character.isLetter(key.code) && mBatchInputArbiter.mayStartBatchInput(this)) {
            sListener.resetMetaState() // avoid metaState getting stuck, doesn't work with gesture typing anyway
            sInGesture = true
        }
        if (sInGesture) {
            if (key != null) {
                mBatchInputArbiter.updateBatchInput(eventTime, this)
            }
            showGestureTrail()
        }
    }

    private fun onMoveEvent(x: Int, y: Int, eventTime: Long, me: MotionEvent, pointerIndex: Int) {
        if (DEBUG_MOVE_EVENT) {
            printTouchEvent("onMoveEvent:", x, y, eventTime)
        }
        if (mIsTrackingForActionDisabled) {
            return
        }

        if (mIsDetectingGesture && sGestureEnabler.shouldHandleGesture()) {
            // Add historical points to gesture path.
            val historicalSize = me.historySize
            for (h in 0 until historicalSize) {
                val historicalX = me.getHistoricalX(pointerIndex, h).toInt()
                val historicalY = me.getHistoricalY(pointerIndex, h).toInt()
                val historicalTime = me.getHistoricalEventTime(h)
                onGestureMoveEvent(historicalX, historicalY, historicalTime, false, null)
            }
        }

        if (isShowingPopupKeysPanel()) {
            val panel = mPopupKeysPanel ?: return
            val translatedX = panel.translateX(x)
            val translatedY = panel.translateY(y)
            panel.onMoveEvent(translatedX, translatedY, mPointerId, eventTime)
            onMoveKey(x, y)
            if (mIsInSlidingKeyInput) {
                sDrawingProxy?.showSlidingKeyInputPreview(this)
            }
            return
        }
        onMoveEventInternal(x, y, eventTime)
    }

    private fun processDraggingFingerInToNewKey(newKey: Key, x: Int, y: Int, eventTime: Long) {
        var key: Key? = newKey
        val pressedKey = newKey
        if (callListenerOnPressAndCheckKeyboardLayoutChange(pressedKey, 0)) {
            val candidateKey = onMoveKey(x, y)
            key = if (candidateKey != null && isSameKeyOnChangedLayout(candidateKey.code, pressedKey.code)) candidateKey else null
        }
        onMoveToNewKey(key, x, y)
        if (mIsTrackingForActionDisabled) {
            return
        }
        if (key != null) {
            startLongPressTimer(key)
            setPressedKeyGraphics(key, eventTime)
        }
    }

    private fun processProximateBogusDownMoveUpEventHack(
        key: Key, x: Int, y: Int, eventTime: Long, oldKey: Key, lastX: Int, lastY: Int
    ) {
        if (DEBUG_MODE) {
            val mostCommonKeyWidth = (mKeyboard?.mMostCommonKeyWidth ?: 0).toDouble()
            val mostCommonKeyHeight = (mKeyboard?.mMostCommonKeyHeight ?: 0).toDouble()
            val keyDiagonal = hypot(mostCommonKeyWidth, mostCommonKeyHeight).toFloat()
            val radiusRatio = mBogusMoveEventDetector.getDistanceFromDownEvent(x, y) / keyDiagonal
            Log.w(TAG, String.format(Locale.US, "[%d] onMoveEvent: bogus down-move-up event (raidus=%.2f key diagonal) is translated to up[%d,%d,%s]/down[%d,%d,%s] events",
                mPointerId, radiusRatio,
                lastX, lastY, Constants.printableCode(oldKey.code),
                x, y, Constants.printableCode(key.code)))
        }
        onUpEventInternal(x, y, eventTime)
        onDownEventInternal(x, y, eventTime, getKeyOn(x, y))
    }

    private fun processDraggingFingerOutFromOldKey(oldKey: Key) {
        setReleasedKeyGraphics(oldKey, true)
        callListenerOnRelease(oldKey, oldKey.code, true)
        startKeySelectionByDraggingFinger(oldKey)
        getTimerProxy().cancelKeyTimersOf(this)
    }

    private fun dragFingerFromOldKeyToNewKey(
        key: Key, x: Int, y: Int, eventTime: Long, oldKey: Key, lastX: Int, lastY: Int
    ) {
        processDraggingFingerOutFromOldKey(oldKey)
        startRepeatKey(key)
        if (mIsAllowedDraggingFinger) {
            processDraggingFingerInToNewKey(key, x, y, eventTime)
        } else if (sTypingTimeRecorder?.isInFastTyping(eventTime) == true && mBogusMoveEventDetector.isCloseToActualDownEvent(x, y)) {
            processProximateBogusDownMoveUpEventHack(key, x, y, eventTime, oldKey, lastX, lastY)
        } else if (getActivePointerTrackerCount() > 1 && !sPointerTrackerQueue.hasModifierKeyOlderThan(this)) {
            if (DEBUG_MODE) {
                Log.w(TAG, String.format(Locale.US, "[%d] onMoveEvent: detected sliding finger while multi touching", mPointerId))
            }
            onUpEvent(x, y, eventTime)
            cancelTrackingForAction()
            setReleasedKeyGraphics(oldKey, true)
        } else {
            if (!mIsDetectingGesture) {
                cancelTrackingForAction()
            }
            setReleasedKeyGraphics(oldKey, true)
        }
        if (mKeyboard?.mId?.supportsGlide == true && sGestureEnabler.isGestureHandlingEnabledByUser() &&
            !sGestureEnabler.isMainDictionaryAvailable()) {
            if (mKeyboard?.mId?.isAlphabetKeyboard == true && (oldKey.code > 0 || key.code > 0)) {
                checkAndWarnMissingDictionaryForGesture()
            }
        }
    }

    private fun dragFingerOutFromOldKey(oldKey: Key, x: Int, y: Int) {
        processDraggingFingerOutFromOldKey(oldKey)
        if (mIsAllowedDraggingFinger) {
            onMoveToNewKey(null, x, y)
        } else {
            if (!mIsDetectingGesture) {
                cancelTrackingForAction()
            }
        }
    }

    private fun oneShotSwipe(swipeSetting: Int, isVertical: Boolean = false): Boolean = when (swipeSetting) {
        KeyboardActionListener.SWIPE_NO_ACTION,
        KeyboardActionListener.SWIPE_TOGGLE_NUMPAD,
        KeyboardActionListener.SWIPE_HIDE_KEYBOARD -> true
        KeyboardActionListener.SWIPE_SWITCH_LANGUAGE -> isVertical
        else -> false
    }

    private fun onKeySwipe(code: Int, x: Int, y: Int, eventTime: Long) {
        val sv = Settings.getValues()
        val fastTypingTimeout = 2 * sv.mKeyLongpressTimeout / 3
        if (code == Constants.CODE_SPACE && System.currentTimeMillis() < mStartTime + fastTypingTimeout &&
            sTypingTimeRecorder?.isInFastTyping(eventTime) == true) {
            return
        }
        val hasSpaceSwipeAction = sv.mSpaceSwipeHorizontal != KeyboardActionListener.SWIPE_NO_ACTION ||
                sv.mSpaceSwipeVertical != KeyboardActionListener.SWIPE_NO_ACTION ||
                sv.mSpaceSwipeVerticalDown != KeyboardActionListener.SWIPE_NO_ACTION
        if ((code == Constants.CODE_SPACE && hasSpaceSwipeAction) || sTouchpadModeActive || sPersistentTouchpadModeActive) {
            val dX = x - mStartX
            val dY = y - mStartY

            // Check if touchpad mode is active and we're in it
            if ((sTouchpadModeActive || sPersistentTouchpadModeActive) && !mInTouchpadMode) {
                mInTouchpadMode = true
                mTouchpadLastX = x
                mTouchpadLastY = y
                mTouchpadAccX = 0
                mTouchpadAccY = 0
                getTimerProxy().cancelKeyTimersOf(this)
                dismissPopupKeysPanel()
                if (!sPersistentTouchpadModeActive) {
                    sListener.onCustomRequest(KeyboardActionListener.CODE_TOUCHPAD_ON)
                }
                return
            }

            if (mInTouchpadMode) {
                val deltaX = x - mTouchpadLastX
                val deltaY = y - mTouchpadLastY

                mTouchpadLastX = x
                mTouchpadLastY = y

                val accFactorX = 1.0f + (((deltaX xor (deltaX shr 31)) - (deltaX shr 31)).toFloat() / TOUCHPAD_ACCELERATION_FACTOR)
                val accFactorY = 1.0f + (((deltaY xor (deltaY shr 31)) - (deltaY shr 31)).toFloat() / TOUCHPAD_ACCELERATION_FACTOR)

                mTouchpadAccX += (deltaX * accFactorX).toInt()
                mTouchpadAccY += (deltaY * accFactorY).toInt()

                val currentTime = System.currentTimeMillis()
                if (currentTime - sLastTouchpadSensitivityUpdateTime > TOUCHPAD_SENSITIVITY_UPDATE_INTERVAL_MS) {
                    sCachedTouchpadSensitivity = Settings.getInstance().current.mTouchpadSensitivity
                    sLastTouchpadSensitivityUpdateTime = currentTime
                }
                val moveThresholdX = 70 - (sCachedTouchpadSensitivity * 0.6f).toInt()
                val moveThresholdY = (moveThresholdX * 1.75f).toInt()

                while (mTouchpadAccX >= moveThresholdX || mTouchpadAccX <= -moveThresholdX) {
                    val positive = mTouchpadAccX > 0
                    val direction = if (positive) KeyCode.ARROW_RIGHT else KeyCode.ARROW_LEFT
                    sListener.onCodeInput(direction, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                    mTouchpadAccX -= if (positive) moveThresholdX else -moveThresholdX
                }

                while (mTouchpadAccY >= moveThresholdY || mTouchpadAccY <= -moveThresholdY) {
                    val positive = mTouchpadAccY > 0
                    val direction = if (positive) KeyCode.ARROW_DOWN else KeyCode.ARROW_UP
                    sListener.onCodeInput(direction, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                    mTouchpadAccY -= if (positive) moveThresholdY else -moveThresholdY
                }
                return
            }

            // Vertical movement
            val verticalPointerStep = max(1, sv.mVerticalSwipeThreshold.dpToPx(Resources.getSystem()))
            val stepsY = dY / verticalPointerStep
            // Selecting can also start in the middle of a cursor swipe. That needs twice the height, so that
            // a thumb drifting upwards doesn't start selecting.
            if (code == Constants.CODE_SPACE && sv.mSpaceSwipeVertical == KeyboardActionListener.SWIPE_SELECT_TEXT
                && !mSelectingBySwipe && !mInVerticalSwipe
                && if (mInHorizontalSwipe) stepsY <= -2 else stepsY < 0 && abs(dX) < abs(dY)
            ) {
                getTimerProxy().cancelKeyTimersOf(this)
                mInHorizontalSwipe = true
                mSelectingBySwipe = true
                mStartX = x
                sListener.onVerticalSpaceSwipe(stepsY, KeyboardActionListener.SWIPE_SELECT_TEXT)
                return
            }
            if (stepsY != 0 && abs(dX) < abs(dY) && !mInHorizontalSwipe) {
                if (!mInVerticalSwipe) {
                    val action = if (stepsY < 0) sv.mSpaceSwipeVertical else sv.mSpaceSwipeVerticalDown
                    if (action == KeyboardActionListener.SWIPE_NO_ACTION) {
                        return
                    }
                    getTimerProxy().cancelKeyTimersOf(this)
                    mInVerticalSwipe = true
                    mVerticalSwipeAction = action
                } else if (oneShotSwipe(mVerticalSwipeAction, isVertical = true)) {
                    return
                }
                if (sListener.onVerticalSpaceSwipe(stepsY, mVerticalSwipeAction)) {
                    mStartY += stepsY * verticalPointerStep
                }
                return
            }

            // Horizontal movement
            val cursorStep = cursorSwipeStepPx(sv)
            val stepsX = dX / cursorStep
            if (stepsX != 0 && !mInVerticalSwipe) {
                if (!mInHorizontalSwipe) {
                    getTimerProxy().cancelKeyTimersOf(this)
                    mInHorizontalSwipe = true
                } else if (!mSelectingBySwipe && oneShotSwipe(sv.mSpaceSwipeHorizontal)) {
                    return
                }
                if (sListener.onHorizontalSpaceSwipe(stepsX)) {
                    mStartX += stepsX * cursorStep
                }
            }
        } else if (code == KeyCode.DELETE) {
            val byWord = sv.mDeleteSwipeWordByWord
            val density = Resources.getSystem().displayMetrics.density
            // The curve is only for a purely sideways word swipe. A line step restarts the word count (see
            // prepareExactVertical), so after it the even steps count from the finger, not from the swipe start.
            val curved = byWord && !mDeleteSwipeLineMoved
            val evenStep = if (byWord) sWordDeletePointerStep else cursorSwipeStepPx(sv)
            // on the curve mStartX stays at the position that selected the current word count
            fun boundaryPx(words: Int) = (WordSwipeCurve.boundary(words) * density).roundToInt()
            var words = mDeleteSwipeWords
            if (curved) words = WordSwipeCurve.wordCount((mStartX + boundaryPx(words) - x) / density, words)
            val verticalPointerStep = max(1, sv.mVerticalSwipeThreshold.dpToPx(Resources.getSystem()))
            // negative is to the left: more is selected
            val stepsX = if (curved) mDeleteSwipeWords - words else (x - mStartX) / evenStep
            var stepsY = (y - mStartY) / verticalPointerStep

            // Track lowest point (largest y) of the current upward run.
            if (y >= mDeleteRunY) {
                mDeleteRunY = y
                mDeleteRunX = x
            }
            if (stepsY < 0 && mInHorizontalSwipe) {
                // Upward step candidate. If horizontal motion dominates, it is thumb drift
                // from swiping left or right across the keyboard, so ignore vertical line delete.
                val runDx = abs(x - mDeleteRunX)
                val runDy = mDeleteRunY - y
                // capped at one even step: the wider word steps must not make line swipes harder
                val sinceStepX = min(abs(x - mStartX), evenStep)
                if (runDx >= runDy || sinceStepX >= abs(y - mStartY) || stepsX != 0) {
                    stepsY = 0
                    mStartY = y
                    mDeleteRunX = x
                    mDeleteRunY = y
                }
            }

            if (stepsX != 0 || stepsY != 0) {
                if (!mInHorizontalSwipe) {
                    getTimerProxy().cancelKeyTimersOf(this)
                    mInHorizontalSwipe = true
                }
                if (stepsX != 0) {
                    if (curved) {
                        mStartX += boundaryPx(mDeleteSwipeWords) - boundaryPx(words)
                        mDeleteSwipeWords = words
                    } else {
                        mStartX += stepsX * evenStep
                    }
                }
                if (stepsY != 0) {
                    mStartY += stepsY * verticalPointerStep
                    // only upward selects lines, a downward wobble in a sideways swipe keeps the curve
                    if (curved && stepsY < 0) {
                        mDeleteSwipeLineMoved = true
                        // keep at most a partial even step, else a wide curve step would jump words at once
                        mStartX = x + (mStartX - x).coerceIn(1 - evenStep, evenStep - 1)
                    }
                    mDeleteRunX = x
                    mDeleteRunY = y
                }
                sListener.onMoveDeletePointer(stepsX, stepsY)
            }
        } else if (sv.mFullKeyboardSwipe != KeyboardActionListener.SWIPE_NO_ACTION) {
            val action = sv.mFullKeyboardSwipe
            val dX = x - mStartX
            val dY = y - mStartY
            val absDx = abs(dX)
            val absDy = abs(dY)

            val context = (sDrawingProxy as? View)?.context
            val density = Resources.getSystem().displayMetrics.density
            val touchSlop = context?.let { ViewConfiguration.get(it).scaledTouchSlop } ?: (8 * density).toInt()

            // Directional filter: reject vertical or diagonal inter-row movement (ratio 2.0)
            if (absDy > touchSlop * 2 && absDy >= absDx) {
                return
            }
            if (absDx < absDy * 2.0f) {
                return
            }

            // Only enter swipe mode when movement is clearly a swipe (> 24 dp)
            // Below 24 dp, normal typing, key highlights, and single-click popups are 100% preserved
            val swipeStartThreshold = 24.dpToPx(Resources.getSystem())
            if (absDx > swipeStartThreshold) {
                if (!mFullSwipeStarted) {
                    mFullSwipeStarted = true
                    getTimerProxy().cancelKeyTimersOf(this)
                    dismissPopupKeysPanel()
                    mCurrentKey?.let { setReleasedKeyGraphics(it, false) }
                }
            } else if (!mInHorizontalSwipe) {
                return
            }

            if (action == KeyboardActionListener.SWIPE_MOVE_CURSOR) {
                val cursorStep = cursorSwipeStepPx(sv)
                val stepsX = dX / cursorStep
                if (stepsX != 0) {
                    mInHorizontalSwipe = true
                    if (sListener.onFullKeyboardSwipe(stepsX, action)) {
                        mStartX += stepsX * cursorStep
                    }
                }
            } else {
                if (mInHorizontalSwipe) {
                    return
                }

                // Delete / Space is a quick repeated flick: half the configured distance
                val distance = sv.mLanguageSwipeDistance * sPointerStep
                val minDistance = max(swipeStartThreshold,
                    if (action == KeyboardActionListener.SWIPE_DELETE_SPACE) distance / 2 else distance)
                if (absDx >= minDistance) {
                    mInHorizontalSwipe = true
                    val steps = if (dX > 0) 1 else -1
                    sListener.onFullKeyboardSwipe(steps, action)
                }
            }
        }
    }

    private fun updateFlick(key: Key, x: Int, y: Int) {
        val flicks = mFlicks ?: return
        // a delete swipe or a repeating key goes on until the finger is lifted
        if (mInHorizontalSwipe || mInVerticalSwipe || mCurrentRepeatingKeyCode != Constants.NOT_A_CODE) return
        val dx = x - CoordinateUtils.x(mDownCoordinates)
        val dy = y - CoordinateUtils.y(mDownCoordinates)
        val direction = if (flicks is LayoutFlicks) {
            // Keep the last armed direction on the way back to the center.
            if (!mKeySwipeAllowed) return
            stroke.update(flicks, dx, dy, layoutFlickDistance)
            stroke.direction
        } else FlickDirection.of(dx, dy,
            (mKeyboard?.mMostCommonKeyHeight ?: return) * Settings.getValues().mFlickDistance / 100f, flicks)
        if (direction == mFlickDirection) return
        mFlickDirection = direction
        mFlick = direction?.let { flicks[it.ordinal] }
        if (mFlick != null) getTimerProxy().cancelKeyTimersOf(this)
        sDrawingProxy?.showFlick(key, mFlick)
    }

    /** Whether this move on a key that also has swipes, like delete, belongs to a flick instead of the swipe. */
    private fun isFlickOnSwipeKey(key: Key, x: Int, y: Int): Boolean {
        val flicks = mFlicks ?: return false
        updateFlick(key, x, y)
        if (flicks is LayoutFlicks || mFlick != null) return true
        val dy = y - CoordinateUtils.y(mDownCoordinates)
        return !mInHorizontalSwipe && !mInVerticalSwipe && flicks[FlickDirection.S.ordinal] != null
            && dy > abs(x - CoordinateUtils.x(mDownCoordinates))
    }

    private fun resetFlick() {
        stroke.reset()
        mFlicks = null
        mFlickDirection = null
        mFlick = null
    }

    private fun sendFlick(key: Key, flick: KeyFlick, eventTime: Long) {
        sTypingTimeRecorder?.onCodeInput(flick.code, eventTime)
        if (flick.code == KeyCode.MULTIPLE_CODE_POINTS) sListener.onTextInput(flick.outputText)
        else if (flick.code != KeyCode.NOT_SPECIFIED) sListener.onCodeInput(flick.code, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
        callListenerOnRelease(key, key.code, false)
    }

    private fun checkAndWarnMissingDictionaryForGesture() {
        val now = SystemClock.uptimeMillis()
        if (now - sLastMissingDictToastTime < MISSING_DICT_TOAST_INTERVAL_MS) return
        sLastMissingDictToastTime = now
        val context = (sDrawingProxy as? android.view.View)?.context ?: return
        android.widget.Toast.makeText(context, R.string.glide_typing_no_dict_warning_toast, android.widget.Toast.LENGTH_LONG).show()
    }

    private fun onMoveEventInternal(x: Int, y: Int, eventTime: Long) {
        val oldKey = mCurrentKey

        if (mKeySwipeAllowed || sTouchpadModeActive || sPersistentTouchpadModeActive) {
            if (oldKey != null && !sTouchpadModeActive && !sPersistentTouchpadModeActive && isFlickOnSwipeKey(oldKey, x, y)) return
            onKeySwipe(oldKey?.code ?: 0, x, y, eventTime)
            return
        }

        if (mFlicks != null && oldKey != null) {
            recordMovement(x, y)
            updateFlick(oldKey, x, y)
            return
        }

        val newKey = onMoveKey(x, y)
        val lastX = mLastX
        val lastY = mLastY

        if (sGestureEnabler.shouldHandleGesture()) {
            onGestureMoveEvent(x, y, eventTime, true, newKey)
            if (sInGesture) {
                mCurrentKey = null
                setReleasedKeyGraphics(oldKey, true)
                return
            }
        }

        if (newKey != null) {
            if (oldKey != null && isMajorEnoughMoveToBeOnNewKey(x, y, eventTime, newKey)) {
                dragFingerFromOldKeyToNewKey(newKey, x, y, eventTime, oldKey, lastX, lastY)
            } else if (oldKey == null) {
                processDraggingFingerInToNewKey(newKey, x, y, eventTime)
            }
        } else {
            if (oldKey != null && isMajorEnoughMoveToBeOnNewKey(x, y, eventTime, newKey)) {
                dragFingerOutFromOldKey(oldKey, x, y)
            }
        }
        if (mIsInSlidingKeyInput) {
            sDrawingProxy?.showSlidingKeyInputPreview(this)
        }
    }

    private fun onUpEvent(x: Int, y: Int, eventTime: Long) {
        if (DEBUG_EVENT) {
            printTouchEvent("onUpEvent  :", x, y, eventTime)
        }

        getTimerProxy().cancelUpdateBatchInputTimer(this)
        // An ignored or already released pointer is no longer in the queue.
        if (!sInGesture && !mIsTrackingForActionDisabled) {
            if (mCurrentKey?.isModifier() == true) {
                sPointerTrackerQueue.releaseAllPointersExcept(this, eventTime)
            } else {
                sPointerTrackerQueue.releaseAllPointersOlderThan(this, eventTime)
            }
        }
        onUpEventInternal(x, y, eventTime)
        sPointerTrackerQueue.remove(this)
    }

    override fun onPhantomUpEvent(eventTime: Long) {
        if (DEBUG_EVENT) {
            printTouchEvent("onPhntEvent:", mLastX, mLastY, eventTime)
        }
        onUpEventInternal(mLastX, mLastY, eventTime)
        cancelTrackingForAction()
    }

    private fun onUpEventInternal(x: Int, y: Int, eventTime: Long) {
        finishKey(x, y, eventTime)
        resetFlick()
    }

    private fun finishKey(x: Int, y: Int, eventTime: Long) {
        getTimerProxy().cancelKeyTimersOf(this)
        val isInDraggingFinger = mIsInDraggingFinger
        val isInSlidingKeyInput = mIsInSlidingKeyInput
        resetKeySelectionByDraggingFinger()
        mIsDetectingGesture = false
        val currentKey = mCurrentKey
        if (currentKey != null && !mIsTrackingForActionDisabled && !isShowingPopupKeysPanel() &&
            !sTouchpadModeActive && !sPersistentTouchpadModeActive) {
            updateFlick(currentKey, x, y)
        }
        val direction = if (mFlicks is LayoutFlicks) mFlickDirection else null
        val flick = mFlick
        val deferred = deferredSwipeModifier
        deferredSwipeModifier = false
        mCurrentKey = null
        val currentRepeatingKeyCode = mCurrentRepeatingKeyCode
        mCurrentRepeatingKeyCode = Constants.NOT_A_CODE
        setReleasedKeyGraphics(currentKey, true)

        if (mInHorizontalSwipe && currentKey?.code == KeyCode.DELETE && !mIsTrackingForActionDisabled) {
            val session = training
            if (session == null) sListener.onUpWithDeletePointerActive()
            else session.observe(currentKey, KeyCode.DELETE) { sListener.onUpWithDeletePointerActive() }
        }

        if (isShowingPopupKeysPanel()) {
            if (!mIsTrackingForActionDisabled) {
                val panel = mPopupKeysPanel
                if (panel != null) {
                    val translatedX = panel.translateX(x)
                    val translatedY = panel.translateY(y)
                    panel.onUpEvent(translatedX, translatedY, mPointerId, eventTime)
                }
            }
            dismissPopupKeysPanel()
            if (isInSlidingKeyInput) {
                callListenerOnFinishSlidingInput()
            }
            return
        }

        if (mKeySwipeAllowed || mInTouchpadMode || sTouchpadModeActive) {
            mKeySwipeAllowed = false

            val wasTouchpad = mInTouchpadMode
            if (mInTouchpadMode || sTouchpadModeActive) {
                mInTouchpadMode = false
                if (!sPersistentTouchpadModeActive) {
                    sTouchpadModeActive = false
                    sListener.onCustomRequest(KeyboardActionListener.CODE_TOUCHPAD_OFF)
                }
            }

            if (mInHorizontalSwipe || mInVerticalSwipe || wasTouchpad || mFullSwipeStarted) {
                mFullSwipeStarted = false
                mInHorizontalSwipe = false
                mInVerticalSwipe = false
                mSelectingBySwipe = false
                mVerticalSwipeAction = KeyboardActionListener.SWIPE_NO_ACTION
                sListener.onEndSpaceSwipe()
                return
            }
        }

        if (sInGesture) {
            if (currentKey != null) {
                callListenerOnRelease(currentKey, currentKey.code, true)
            }
            if (mBatchInputArbiter.mayEndBatchInput(eventTime, getActivePointerTrackerCount(), this)) {
                sInGesture = false
            }
            showGestureTrail()
            return
        }

        if (deferred && direction == null && currentKey != null && !mIsTrackingForActionDisabled &&
            training?.accepts(currentKey) == false) return
        if (mIsTrackingForActionDisabled) {
            return
        }
        if (direction != null && currentKey != null) {
            // Preserve the same shift rules as a tap when the other thumb just used one-shot Shift.
            val target = keyForRelease(currentKey, mKeyX, mKeyY)
            val action = target.layoutFlicks?.get(direction.ordinal)
            if (action != null && action.code != KeyCode.NOT_SPECIFIED) {
                callListenerOnCodeInput(target, action.code, mKeyX, mKeyY, eventTime, false, action)
            }
            if (!deferred) callListenerOnRelease(currentKey, currentKey.code, false)
            return
        }
        if (deferred && currentKey != null) dispatchDeferredSwipeModifier(currentKey)
        if (currentKey != null && currentKey.isRepeatable() && (currentKey.code == currentRepeatingKeyCode) && !isInDraggingFinger) {
            return
        }
        if (flick != null && currentKey != null) sendFlick(currentKey, flick, eventTime)
        else detectAndSendKey(currentKey, mKeyX, mKeyY, eventTime)
        if (isInSlidingKeyInput) {
            callListenerOnFinishSlidingInput()
        }
    }

    override fun cancelTrackingForAction() {
        if (isShowingPopupKeysPanel()) {
            dismissPopupKeysPanel()
        }
        mIsTrackingForActionDisabled = true
    }

    val isInOperation: Boolean get() = !mIsTrackingForActionDisabled

    fun onLongPressed() {
        if (!mIsTrackingForActionDisabled && !isShowingPopupKeysPanel() && mFlickDirection == null &&
            key?.let { training?.accepts(it) } == false) return cancelKeyTracking()
        getTimerProxy().cancelLongPressTimersOf(this)
        if (isShowingPopupKeysPanel() || mIsTrackingForActionDisabled || mFlickDirection != null) return
        val key = key ?: return
        val popupKey = key.popupKeys?.firstOrNull()?.takeIf { key.hasNoPanelAutoPopupKey() }
        // An automatic popup replaces the modifier. Pressing Shift first would leave it held.
        if (deferredSwipeModifier && popupKey == null) {
            mKeySwipeAllowed = false
            dispatchDeferredSwipeModifier(key)
        }
        sListener.onLongPressKey(key.code)
        if (popupKey != null) {
            cancelKeyTracking()
            val popupKeyCode = popupKey.mCode
            dispatchWithTraining(key, popupKeyCode) {
                sListener.onPressKey(popupKeyCode, 0, true, HapticEvent.NO_HAPTICS)
                sListener.onCodeInput(popupKeyCode, Constants.NOT_A_COORDINATE, Constants.NOT_A_COORDINATE, false)
                sListener.onReleaseKey(popupKeyCode, false)
            }
            return
        }
        val code = key.code
        val sv = Settings.getValues()
        val spaceLongPress = if (code == Constants.CODE_SPACE && key.popupKeys.isNullOrEmpty()) sv.mSpaceLongPress else null
        val request = when {
            code == KeyCode.LANGUAGE_SWITCH || spaceLongPress == "input_method_picker" -> Constants.CUSTOM_CODE_SHOW_INPUT_METHOD_PICKER
            spaceLongPress == "switch_language" -> Constants.CUSTOM_CODE_SWITCH_LANGUAGE
            else -> null
        }
        if (request != null && sListener.onCustomRequest(request)) {
            cancelKeyTracking()
            sListener.onReleaseKey(code, false)
            return
        }
        if (code == Constants.CODE_SPACE && key.popupKeys.isNullOrEmpty()) {
            return
        }
        if (code == KeyCode.SYMBOL_ALPHA && sv.mLongPressSymbolsForNumpad) {
            sListener.toggleNumpad(true, true)
            return
        }

        setReleasedKeyGraphics(key, false)
        val drawingProxy = sDrawingProxy ?: return
        val popupKeysPanel = drawingProxy.showPopupKeysKeyboard(key, this) ?: return
        val translatedX = popupKeysPanel.translateX(mLastX)
        val translatedY = popupKeysPanel.translateY(mLastY)
        popupKeysPanel.onDownEvent(translatedX, translatedY, mPointerId, SystemClock.uptimeMillis())
        mPopupKeysPanel = popupKeysPanel
        mKeySwipeAllowed = false
    }

    private fun cancelKeyTracking() {
        resetKeySelectionByDraggingFinger()
        cancelTrackingForAction()
        setReleasedKeyGraphics(mCurrentKey, true)
        sPointerTrackerQueue.remove(this)
    }

    private fun onCancelEvent(x: Int, y: Int, eventTime: Long) {
        if (DEBUG_EVENT) {
            printTouchEvent("onCancelEvt:", x, y, eventTime)
        }

        cancelBatchInput()
        cancelAllPointerTrackers()
        sPointerTrackerQueue.releaseAllPointers(eventTime)
        // the system cancels all fingers at once, the swiping one may be another
        sTrackers.forEach { it.onCancelEventInternal() }
    }

    private fun onCancelEventInternal() {
        if (mSelectingBySwipe || mInHorizontalSwipe || mInVerticalSwipe) sListener.onEndSpaceSwipe()
        mSelectingBySwipe = false
        mFullSwipeStarted = false
        mKeySwipeAllowed = false
        deferredSwipeModifier = false
        mInHorizontalSwipe = false
        mInVerticalSwipe = false
        mVerticalSwipeAction = KeyboardActionListener.SWIPE_NO_ACTION
        getTimerProxy().cancelKeyTimersOf(this)
        resetFlick()
        val currentKey = mCurrentKey
        mCurrentKey = null
        setReleasedKeyGraphics(currentKey, true)
        resetKeySelectionByDraggingFinger()
        dismissPopupKeysPanel()
    }

    private fun isMajorEnoughMoveToBeOnNewKey(
        x: Int, y: Int, eventTime: Long, newKey: Key?
    ): Boolean {
        val curKey = mCurrentKey
        if (newKey === curKey) {
            return false
        }
        if (curKey == null) {
            return true
        }
        val keyHysteresisDistanceSquared = mKeyDetector.getKeyHysteresisDistanceSquared(mIsInSlidingKeyInput)
        val distanceFromKeyEdgeSquared = curKey.squaredDistanceToEdge(x, y)
        val mostCommonKeyWidth = mKeyboard?.mMostCommonKeyWidth ?: 0
        if (distanceFromKeyEdgeSquared >= keyHysteresisDistanceSquared) {
            if (DEBUG_MODE && mostCommonKeyWidth > 0) {
                val distanceToEdgeRatio = sqrt(distanceFromKeyEdgeSquared.toDouble()).toFloat() / mostCommonKeyWidth
                Log.d(TAG, String.format(Locale.US, "[%d] isMajorEnoughMoveToBeOnNewKey: %.2f key width from key edge",
                    mPointerId, distanceToEdgeRatio))
            }
            return true
        }
        if (!mIsAllowedDraggingFinger && sTypingTimeRecorder?.isInFastTyping(eventTime) == true &&
            mBogusMoveEventDetector.hasTraveledLongDistance(x, y)) {
            if (DEBUG_MODE) {
                val mostCommonKeyHeight = mKeyboard?.mMostCommonKeyHeight ?: 0
                val keyDiagonal = hypot(mostCommonKeyWidth.toDouble(), mostCommonKeyHeight.toDouble()).toFloat()
                if (keyDiagonal > 0f) {
                    val lengthFromDownRatio = mBogusMoveEventDetector.getAccumulatedDistanceFromDownKey() / keyDiagonal
                    Log.d(TAG, String.format(Locale.US, "[%d] isMajorEnoughMoveToBeOnNewKey: %.2f key diagonal from virtual down point",
                        mPointerId, lengthFromDownRatio))
                }
            }
            return true
        }
        return false
    }

    private fun startLongPressTimer(key: Key?) {
        getTimerProxy().cancelLongPressShiftKeyTimer()
        if (sInGesture || key == null || !key.isLongPressEnabled) {
            return
        }
        if (mIsInDraggingFinger && key.popupKeys == null) {
            return
        }

        val delay = getLongPressTimeout(key.code)
        if (delay <= 0) {
            return
        }
        getTimerProxy().startLongPressTimerOf(this, delay)
    }

    private fun getLongPressTimeout(code: Int): Int {
        val longpressTimeout = Settings.getValues().mKeyLongpressTimeout
        return when {
            code == KeyCode.SHIFT || code == KeyCode.SYMBOL_ALPHA -> longpressTimeout * 3 / 2
            mIsInSlidingKeyInput -> longpressTimeout * 3
            else -> longpressTimeout
        }
    }

    private fun isClearlyInsideKey(key: Key, x: Int, y: Int): Boolean {
        return x > key.x + key.width * 0.15 && x < key.x + key.width * 0.85 &&
                y > key.y + key.height * 0.15 && y < key.y + key.height * 0.85
    }

    private fun detectAndSendKey(key: Key?, x: Int, y: Int, eventTime: Long) {
        if (key == null) {
            callListenerOnCancelInput()
            return
        }

        val targetKey = keyForRelease(key, x, y)
        val code = targetKey.code
        callListenerOnCodeInput(targetKey, code, x, y, eventTime, false)
        callListenerOnRelease(targetKey, code, false)
    }

    private fun keyForRelease(key: Key, x: Int, y: Int): Key {
        // Don't re-detect the key if the layout only changed its shift state after this pointer went down.
        // Otherwise typing fast (second key touched before the first one is released) resets the automatic
        // shift, and the first key would then be re-detected on the unshifted layout and typed as lower case.
        return if (mKeyboardLayoutHasBeenChanged && !mOnlyShiftStateHasChanged && !key.isModifier()) {
            mKeyDetector.detectHitKey(x, y) ?: key
        } else {
            key
        }
    }

    private fun startRepeatKey(key: Key?) {
        if (sInGesture || key == null || !key.isRepeatable() || mIsInDraggingFinger) {
            return
        }
        val startRepeatCount = 1
        startKeyRepeatTimer(startRepeatCount)
    }

    fun onKeyRepeat(code: Int, repeatCount: Int) {
        val key = key
        if (key == null || key.code != code || mIsTrackingForActionDisabled || mFlickDirection != null) {
            mCurrentRepeatingKeyCode = Constants.NOT_A_CODE
            return
        }
        mCurrentRepeatingKeyCode = code
        mKeySwipeAllowed = false
        mIsDetectingGesture = false
        if (training?.accepts(key) == false) {
            cancelKeyTracking()
            return
        }
        val nextRepeatCount = repeatCount + 1
        startKeyRepeatTimer(nextRepeatCount)
        callListenerOnPressAndCheckKeyboardLayoutChange(key, repeatCount)
        callListenerOnCodeInput(key, code, mKeyX, mKeyY, SystemClock.uptimeMillis(), true)
    }

    private fun startKeyRepeatTimer(repeatCount: Int) {
        val params = sParams
        val settings = Settings.getValues()
        val delay = when {
            repeatCount != 1 -> params?.mKeyRepeatInterval ?: 0
            // whole words are costly to delete by accident, so wait as long as for a long press
            key?.code == KeyCode.DELETE && settings.mBackspaceRepeatDeletesWords
                    && settings.mSpacingAndPunctuations.mCurrentLanguageHasSpaces -> settings.mKeyLongpressTimeout
            else -> params?.mKeyRepeatStartTimeout ?: 0
        }
        getTimerProxy().startKeyRepeatTimerOf(this, repeatCount, delay)
    }

    private fun printTouchEvent(title: String, x: Int, y: Int, eventTime: Long) {
        val key = mKeyDetector.detectHitKey(x, y)
        val code = if (key == null) "none" else Constants.printableCode(key.code)
        Log.d(TAG, String.format(Locale.US, "[%d]%s%s %4d %4d %5d %s", mPointerId,
            if (mIsTrackingForActionDisabled) "-" else " ", title, x, y, eventTime, code))
    }

    companion object {
        private val TAG = PointerTracker::class.java.simpleName
        private const val DEBUG_EVENT = false
        private const val DEBUG_MOVE_EVENT = false
        private const val DEBUG_LISTENER = false
        private val DEBUG_MODE = DebugFlags.DEBUG_ENABLED || DEBUG_EVENT

        private val sProxyMap = WeakHashMap<DrawingProxy, Array<Any?>>(4)

        fun clearOldViewData() {
            sProxyMap.clear()
            sDrawingProxy = null
        }

        fun switchTo(drawingProxy: DrawingProxy?) {
            if (drawingProxy == null) return
            sDrawingProxy = drawingProxy
            (drawingProxy as? MainKeyboardView)?.let {
                sListener = it.keyboardActionListener
            }
            val thatArray = sProxyMap[drawingProxy] ?: return
            sParams = thatArray[0] as? PointerTrackerParams
            sGestureStrokeRecognitionParams = thatArray[1] as? GestureStrokeRecognitionParams
            sGestureStrokeDrawingParams = thatArray[2] as? GestureStrokeDrawingParams
            sTypingTimeRecorder = thatArray[3] as? TypingTimeRecorder
            sTimerProxy = (thatArray[4] as? TimerProxy) ?: TimerProxy.NULL
            @Suppress("UNCHECKED_CAST")
            sTrackers = (thatArray[5] as? ArrayList<PointerTracker>) ?: ArrayList()
            (drawingProxy as? MainKeyboardView)?.let {
                if (it.keyboard != null) {
                    setKeyDetector(it.keyDetector)
                }
            }
        }

        private fun getTimerProxy(): TimerProxy = sTimerProxy

        private val sGestureEnabler = GestureEnabler()

        private var sParams: PointerTrackerParams? = null
        internal val sPointerStep = 10.dpToPx(Resources.getSystem())
        /** finger travel for one character when moving the cursor or deleting by swipe, from the settings */
        private fun cursorSwipeStepPx(sv: SettingsValues) = max(1, sv.mCursorSwipeStep.dpToPx(Resources.getSystem()))
        private val sWordDeletePointerStep = 24.dpToPx(Resources.getSystem())
        private var sGestureStrokeRecognitionParams: GestureStrokeRecognitionParams? = null
        private var sGestureStrokeDrawingParams: GestureStrokeDrawingParams? = null

        private var sTrackers = ArrayList<PointerTracker>()
        private val sPointerTrackerQueue = PointerTrackerQueue()

        private var sDrawingProxy: DrawingProxy? = null
        private var sTimerProxy: TimerProxy = TimerProxy.NULL
        private var sListener: KeyboardActionListener = KeyboardActionListener.EMPTY_LISTENER

        private var sInGesture = false
        private var sTypingTimeRecorder: TypingTimeRecorder? = null

        var sPersistentTouchpadModeActive = false
        private var sTouchpadModeActive = false

        @Volatile
        private var sCachedTouchpadSensitivity = -1
        @Volatile
        private var sLastTouchpadSensitivityUpdateTime = 0L
        private const val TOUCHPAD_SENSITIVITY_UPDATE_INTERVAL_MS = 100
        private const val TOUCHPAD_ACCELERATION_FACTOR = 300.0f

        private var sLastMissingDictToastTime = 0L
        private const val MISSING_DICT_TOAST_INTERVAL_MS = 25_000L

        fun setTouchpadModeActive(active: Boolean) {
            sTouchpadModeActive = active
        }

        fun isTouchpadModeActive(): Boolean = sTouchpadModeActive

        fun init(
            mainKeyboardViewAttr: TypedArray,
            timerProxy: TimerProxy?,
            drawingProxy: DrawingProxy
        ) {
            val params = PointerTrackerParams(mainKeyboardViewAttr)
            val gestureRecognition = GestureStrokeRecognitionParams(mainKeyboardViewAttr)
            val gestureDrawing = GestureStrokeDrawingParams(mainKeyboardViewAttr)
            sParams = params
            sGestureStrokeRecognitionParams = gestureRecognition
            sGestureStrokeDrawingParams = gestureDrawing
            sTypingTimeRecorder = TypingTimeRecorder(
                gestureRecognition.mStaticTimeThresholdAfterFastTyping,
                params.mSuppressKeyPreviewAfterBatchInputDuration
            )

            val res = mainKeyboardViewAttr.resources
            BogusMoveEventDetector.init(res)

            sTimerProxy = timerProxy ?: TimerProxy.NULL
            sDrawingProxy = drawingProxy
            sTrackers = ArrayList()

            sProxyMap[drawingProxy] = arrayOf(
                sParams,
                sGestureStrokeRecognitionParams,
                sGestureStrokeDrawingParams,
                sTypingTimeRecorder,
                sTimerProxy,
                sTrackers
            )
        }

        fun setMainDictionaryAvailability(mainDictionaryAvailable: Boolean) {
            sGestureEnabler.setMainDictionaryAvailability(mainDictionaryAvailable)
        }

        fun setGestureHandlingEnabledByUser(gestureHandlingEnabledByUser: Boolean) {
            sGestureEnabler.setGestureHandlingEnabledByUser(gestureHandlingEnabledByUser)
        }

        fun setClipboardInlineInputActive(active: Boolean) {
            val changed = sGestureEnabler.setClipboardInlineInputActive(active)
            if (changed && active) {
                sPointerTrackerQueue.cancelAllPointerTrackers()
            }
        }

        fun getPointerTracker(id: Int): PointerTracker {
            val trackers = sTrackers
            for (i in trackers.size..id) {
                val tracker = PointerTracker(i)
                trackers.add(tracker)
            }
            return trackers[id]
        }

        fun isAnyInDraggingFinger(): Boolean = sPointerTrackerQueue.isAnyInDraggingFinger()

        fun cancelAllPointerTrackers() {
            sPointerTrackerQueue.cancelAllPointerTrackers()
        }

        fun releaseAllPointers(eventTime: Long = SystemClock.uptimeMillis()) {
            sPointerTrackerQueue.releaseAllPointers(eventTime)
        }

        fun setKeyboardActionListener(listener: KeyboardActionListener) {
            sListener = listener
        }

        fun setKeyDetector(keyDetector: KeyDetector) {
            val keyboard = keyDetector.getKeyboard() ?: return
            val trackersSize = sTrackers.size
            for (i in 0 until trackersSize) {
                val tracker = sTrackers[i]
                tracker.setKeyDetectorInner(keyDetector)
            }
            sGestureEnabler.setPasswordMode(keyboard.mId.passwordInput())
        }

        fun setReleasedKeyGraphicsToAllKeys() {
            val trackersSize = sTrackers.size
            for (i in 0 until trackersSize) {
                val tracker = sTrackers[i]
                tracker.setReleasedKeyGraphics(tracker.key, true)
                tracker.mCurrentKey = null
            }
        }

        fun dismissAllPopupKeysPanels() {
            val trackersSize = sTrackers.size
            for (i in 0 until trackersSize) {
                val tracker = sTrackers[i]
                tracker.dismissPopupKeysPanel()
            }
        }

        fun getActivePointerTrackerCount(): Int = sPointerTrackerQueue.size()

        private fun needsToSuppressKeyPreviewPopup(eventTime: Long): Boolean {
            if (!sGestureEnabler.shouldHandleGesture()) {
                return false
            }
            return sTypingTimeRecorder?.needsToSuppressKeyPreviewPopup(eventTime) == true
        }

        private fun getDistance(x1: Int, y1: Int, x2: Int, y2: Int): Int =
            hypot((x1 - x2).toDouble(), (y1 - y2).toDouble()).toInt()
    }
}
