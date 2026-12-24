/*
 * Copyright (C) 2011 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.latin

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Insets
import android.graphics.Rect
import android.util.AttributeSet
import android.util.DisplayMetrics
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import android.os.Build
import android.view.WindowInsets
import android.view.WindowManager
import helium314.keyboard.accessibility.AccessibilityUtils
import helium314.keyboard.keyboard.MainKeyboardView
import helium314.keyboard.latin.common.ColorType
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.suggestions.SuggestionStripView
import helium314.keyboard.latin.utils.Log
import kotlin.math.min

class InputView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : FrameLayout(context, attrs, defStyleAttr) {

    private val mInputViewRect = Rect()
    private var mMainKeyboardView: MainKeyboardView? = null
    private var mKeyboardTopPaddingForwarder: KeyboardTopPaddingForwarder? = null
    private var mSuggestionStripView: SuggestionStripView? = null
    private var mMainKeyboardFrame: View? = null
    private var mIsDismissingMoreSuggestions = false
    private var mActiveForwarder: MotionEventForwarder<*, *>? = null
    private var mNavBarBottomInsets = 0
    /** the bottom padding for the navigation bar that was applied last, see [navBarOverlap] */
    private var mAppliedNavPadding = -1

    private fun isFloatingMode(): Boolean = FloatingKeyboardManager.isFloatingMode(context)

    override fun dispatchApplyWindowInsets(insets: WindowInsets): WindowInsets {
        if (isFloatingMode()) {
            resetChildrenFloatingPadding()
            updateBottomPadding()
            return insets
        }
        return super.dispatchApplyWindowInsets(insets)
    }

    private fun getNavInsets(): Int {
        if (mNavBarBottomInsets > 0) return mNavBarBottomInsets
        val insets = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            rootWindowInsets?.getInsets(WindowInsets.Type.navigationBars())?.bottom ?: 0
        } else {
            @Suppress("DEPRECATION")
            rootWindowInsets?.systemWindowInsetBottom ?: 0
        }
        if (insets > 0) {
            mNavBarBottomInsets = insets
        }
        return mNavBarBottomInsets
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        val navInsets = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            insets.getInsets(WindowInsets.Type.navigationBars()).bottom
        } else {
            @Suppress("DEPRECATION")
            insets.systemWindowInsetBottom
        }
        // zero is a value too: the bar can move to the side, e.g. 3 button navigation in landscape
        mNavBarBottomInsets = navInsets
        if (isFloatingMode()) {
            resetChildrenFloatingPadding()
            updateBottomPadding()
            return insets
        }
        updateBottomPadding()
        return withBottomInset(super.onApplyWindowInsets(insets), mAppliedNavPadding)
    }

    /**
     * The children fit the system windows, so they pad themselves with the bottom inset they get. Some devices
     * (e.g. Samsung on Android 12) report the navigation bar inset although the window already leaves room for it,
     * which doubled the space below the keys. Give them what the keyboard really overlaps instead.
     */
    private fun withBottomInset(insets: WindowInsets, bottom: Int): WindowInsets {
        @Suppress("DEPRECATION")
        return if (bottom < 0 || insets.systemWindowInsetBottom == bottom) insets
        else insets.replaceSystemWindowInsets(insets.systemWindowInsetLeft, insets.systemWindowInsetTop, insets.systemWindowInsetRight, bottom)
    }

    /** The navigation bar inset as reported, or the height of the IME's own navigation bar if that is taller */
    private fun reportedNavInset(): Int =
        navigationBarFrameHeight().takeIf { it > 0 }
            ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                && screenNavInsets()?.let { isSideNavBar(it.left, it.right, it.bottom) } == true) 0
            else if (mNavBarBottomInsets > 0) mNavBarBottomInsets else getNavInsets()

    /** the navigation bar insets of the screen, independent of what is dispatched to this window */
    private fun screenNavInsets(): Insets? =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) null
        else context.getSystemService(WindowManager::class.java)
            ?.maximumWindowMetrics?.windowInsets?.getInsets(WindowInsets.Type.navigationBars())

    /** what [navPadding] was computed from, for the log when the padding changes */
    private var mLastNavMeasure = ""

    /**
     * Bottom padding needed for the navigation bar; known only once this view is laid out, until then the reported
     * inset is used. Measured on the screen, not in the window: a window that itself ends above the navigation bar
     * (seen on Samsung with Android 12) has this view end at its bottom, which in window coordinates looks like the
     * view is under the navigation bar.
     */
    private fun navPadding(): Int {
        val reported = reportedNavInset()
        val screenHeight = screenHeight()
        if (reported <= 0 || !isLaidOut || height == 0 || screenHeight == 0) {
            mLastNavMeasure = "reported=$reported ${insetSources()} laidOut=$isLaidOut height=$height screen=$screenHeight"
            return reported
        }
        val location = IntArray(2)
        getLocationOnScreen(location)
        val viewBottom = location[1] + height
        mLastNavMeasure = "reported=$reported ${insetSources()} viewBottom=$viewBottom screen=$screenHeight"
        // The IME's own navigation bar is drawn inside this window, which may end above the screen bottom
        // (OnePlus tablets with a taskbar), so measure the overlap against where the bar actually is.
        val frame = observedNavBarFrame
        if (frame != null && frame.visibility == View.VISIBLE && frame.isLaidOut && frame.height == reported) {
            frame.getLocationOnScreen(location)
            mLastNavMeasure += " navFrameTop=${location[1]}"
            return (viewBottom - location[1]).coerceIn(0, reported)
        }
        return navBarOverlap(reported, viewBottom, screenHeight)
    }

    /** where [reportedNavInset] can come from: the IME's own navigation bar frame (Android 13+) or the system inset */
    private fun insetSources() = "(imeNavFrame=${navigationBarFrameHeight()} systemInset=$mNavBarBottomInsets screenNav=${screenNavInsets()} sdk=${Build.VERSION.SDK_INT})"

    private fun screenHeight(): Int {
        val windowManager = context.getSystemService(WindowManager::class.java) ?: return 0
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.maximumWindowMetrics.bounds.height()
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            metrics.heightPixels
        }
    }

    fun resetChildrenFloatingPadding() {
        setPadding(0, 0, 0, 0)
        fitsSystemWindows = false
        val viewIds = intArrayOf(
            R.id.main_keyboard_frame,
            R.id.keyboard_view_wrapper,
            R.id.keyboard_view,
            R.id.emoji_palettes_view,
            R.id.clipboard_history_view,
            R.id.touchpad_view,
            R.id.floating_bottom_bar
        )
        for (id in viewIds) {
            findViewById<View>(id)?.let {
                it.setPadding(0, 0, 0, 0)
                it.fitsSystemWindows = false
            }
        }
    }

    private var observedNavBarFrame: View? = null
    private val navBarFrameListener = OnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
        if (bottom - top != oldBottom - oldTop) post { updateBottomPadding() }
    }

    /** The frame outlives this view, so listening while not attached would keep every replaced keyboard in memory. */
    private fun observeNavBarFrame(frame: View?) {
        if (frame === observedNavBarFrame) return
        observedNavBarFrame?.removeOnLayoutChangeListener(navBarFrameListener)
        observedNavBarFrame = frame
        frame?.addOnLayoutChangeListener(navBarFrameListener)
    }

    /**
     * Height of the IME's own navigation bar, which is drawn over the bottom of this view. It can be taller than
     * the system's navigation bar inset, so reserve its actual height. Updates padding when it gets laid out.
     */
    private fun navigationBarFrameHeight(): Int {
        val frame = LatinIME.getInstance()?.findNavigationBarFrame() ?: return 0
        if (isAttachedToWindow) observeNavBarFrame(frame)
        return if (frame.visibility == View.VISIBLE) frame.height else 0
    }

    fun updateBottomPadding() {
        val mainKeyboardFrame = findViewById<View>(R.id.main_keyboard_frame) ?: return
        if (isFloatingMode()) {
            resetChildrenFloatingPadding()
            if (mainKeyboardFrame.paddingBottom != 0 || mainKeyboardFrame.paddingTop != 0 || mainKeyboardFrame.paddingLeft != 0 || mainKeyboardFrame.paddingRight != 0) {
                mainKeyboardFrame.setPadding(0, 0, 0, 0)
                requestLayout()
            }
            return
        }
        val viewIds = intArrayOf(
            R.id.keyboard_view,
            R.id.emoji_palettes_view,
            R.id.clipboard_history_view,
            R.id.touchpad_view
        )
        val insets = navPadding()
        if (insets != mAppliedNavPadding) {
            // kept in exported logs, so reports of wrong space below the keys come with the numbers
            Log.i(TAG, "navigation bar padding $mAppliedNavPadding -> $insets ($mLastNavMeasure)")
        }
        mAppliedNavPadding = insets
        val wrapper = findViewById<View>(R.id.keyboard_view_wrapper)
        val showToolbarOnly = wrapper?.visibility != View.VISIBLE
        val bottomPadding = if (showToolbarOnly) insets else 0
        if (mainKeyboardFrame.paddingBottom != bottomPadding) {
            mainKeyboardFrame.setPadding(
                mainKeyboardFrame.paddingLeft,
                mainKeyboardFrame.paddingTop,
                mainKeyboardFrame.paddingRight,
                bottomPadding
            )
            requestLayout()
        }
        val childPadding = if (showToolbarOnly) 0 else insets
        for (id in viewIds) {
            findViewById<View>(id)?.let {
                it.fitsSystemWindows = true
                if (it.paddingBottom != childPadding) {
                    it.setPadding(it.paddingLeft, it.paddingTop, it.paddingRight, childPadding)
                    it.requestLayout()
                }
            }
        }
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        val suggestionStripView: SuggestionStripView? = findViewById(R.id.suggestion_strip_view)
        val mainKeyboardView: MainKeyboardView? = findViewById(R.id.keyboard_view)
        mMainKeyboardView = mainKeyboardView
        mSuggestionStripView = suggestionStripView
        if (mainKeyboardView != null && suggestionStripView != null) {
            mKeyboardTopPaddingForwarder = KeyboardTopPaddingForwarder(mainKeyboardView, suggestionStripView)
        }
        mMainKeyboardFrame = findViewById(R.id.main_keyboard_frame)
        mMainKeyboardFrame?.let { frame ->
            Settings.getValues().mColors.setBackground(frame, ColorType.MAIN_BACKGROUND)
        }
        updateBottomPadding()
        // where this view ends in the window is known after layout: correct the padding if it is not what is needed
        addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (!isFloatingMode() && mAppliedNavPadding != navPadding()) post {
                updateBottomPadding()
                requestApplyInsets()
            }
        }
        // Work around inset application being unreliable
        post { requestApplyInsets() }
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        // A settings change (font, toolbar mode, theme) replaces this view and re-shows the window at once, so the
        // first padding can be computed while the window is still settling. Check it again once the window is shown.
        if (visibility == View.VISIBLE && !isFloatingMode()) post {
            if (mAppliedNavPadding != navPadding()) {
                updateBottomPadding()
                requestApplyInsets()
            }
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        observeNavBarFrame(null)
        LatinIME.getInstance()?.floatingKeyboardManager?.resetDragAndResizeState()
    }

    fun setKeyboardTopPadding(keyboardTopPadding: Int) {
        mKeyboardTopPaddingForwarder?.setKeyboardTopPadding(keyboardTopPadding)
    }

    override fun dispatchHoverEvent(event: MotionEvent): Boolean {
        if (AccessibilityUtils.instance.isTouchExplorationEnabled && mMainKeyboardView?.isShowingPopupKeysPanel() == true) {
            // With accessibility mode on, discard hover events while a popup keys keyboard is shown.
            // The PopupKeysKeyboard receives hover events directly from the platform.
            return true
        }
        return super.dispatchHoverEvent(event)
    }

    override fun onInterceptTouchEvent(me: MotionEvent): Boolean {
        mActiveForwarder = null
        val rect = mInputViewRect
        getGlobalVisibleRect(rect)
        val index = me.actionIndex
        val x = me.getX(index).toInt() + rect.left
        val y = me.getY(index).toInt() + rect.top

        // A touch on the keys or above the keyboard only closes the suggestion popup (#1276).
        mIsDismissingMoreSuggestions = me.actionMasked == MotionEvent.ACTION_DOWN && isOutsideMoreSuggestions(x, y)
        if (mIsDismissingMoreSuggestions) {
            mSuggestionStripView?.dismissMoreSuggestionsPanel()
            return true
        }
        if (isFloatingMode()) {
            return false
        }

        // The touch events that hit the top padding of keyboard should be forwarded to
        // SuggestionStripView.
        if (mKeyboardTopPaddingForwarder?.onInterceptTouchEvent(x, y, me) == true) {
            mActiveForwarder = mKeyboardTopPaddingForwarder
            return true
        }

        return false
    }

    /** Whether the suggestion popup is open and the global coordinates are on the keys or above the keyboard */
    private fun isOutsideMoreSuggestions(x: Int, y: Int): Boolean {
        if (mSuggestionStripView?.isShowingMoreSuggestionPanel != true) return false
        val rect = Rect()
        if (mMainKeyboardView?.getGlobalVisibleRect(rect) == true && rect.contains(x, y)) return true
        return mMainKeyboardFrame?.getGlobalVisibleRect(rect) == true && y < rect.top
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(me: MotionEvent): Boolean {
        if (mIsDismissingMoreSuggestions) return true
        val forwarder = mActiveForwarder ?: return super.onTouchEvent(me)

        val rect = mInputViewRect
        getGlobalVisibleRect(rect)
        val index = me.actionIndex
        val x = me.getX(index).toInt() + rect.left
        val y = me.getY(index).toInt() + rect.top
        return forwarder.onTouchEvent(x, y, me)
    }

    /**
     * This class forwards series of [MotionEvent]s from `SenderView` to `ReceiverView`.
     */
    private abstract class MotionEventForwarder<SenderView : View, ReceiverView : View>(
        protected val mSenderView: SenderView,
        protected val mReceiverView: ReceiverView
    ) {
        protected val mEventSendingRect = Rect()
        protected val mEventReceivingRect = Rect()

        // Return true if a touch event of global coordinate x, y needs to be forwarded.
        protected abstract fun needsToForward(x: Int, y: Int): Boolean

        // Translate global x-coordinate to ReceiverView local coordinate.
        protected open fun translateX(x: Int): Int = x - mEventReceivingRect.left

        // Translate global y-coordinate to ReceiverView local coordinate.
        protected open fun translateY(y: Int): Int = y - mEventReceivingRect.top

        // Returns true if a MotionEvent is needed to be forwarded to ReceiverView. Otherwise returns false.
        fun onInterceptTouchEvent(x: Int, y: Int, me: MotionEvent): Boolean {
            // Forwards a MotionEvent only if both SenderView and ReceiverView are visible.
            if (mSenderView.visibility != View.VISIBLE || mReceiverView.visibility != View.VISIBLE) {
                return false
            }
            mSenderView.getGlobalVisibleRect(mEventSendingRect)
            if (!mEventSendingRect.contains(x, y)) {
                return false
            }

            if (me.actionMasked == MotionEvent.ACTION_DOWN) {
                // If the down event happens in the forwarding area, successive
                // MotionEvents should be forwarded to ReceiverView.
                return needsToForward(x, y)
            }

            return false
        }

        // Returns true if a MotionEvent is forwarded to ReceiverView. Otherwise returns false.
        fun onTouchEvent(x: Int, y: Int, me: MotionEvent): Boolean {
            mReceiverView.getGlobalVisibleRect(mEventReceivingRect)
            // Translate global coordinates to ReceiverView local coordinates.
            me.setLocation(translateX(x).toFloat(), translateY(y).toFloat())
            mReceiverView.dispatchTouchEvent(me)
            return true
        }
    }

    /**
     * This class forwards [MotionEvent]s happened in the top padding of
     * [MainKeyboardView] to [SuggestionStripView].
     */
    private class KeyboardTopPaddingForwarder(
        mainKeyboardView: MainKeyboardView,
        suggestionStripView: SuggestionStripView
    ) : MotionEventForwarder<MainKeyboardView, SuggestionStripView>(mainKeyboardView, suggestionStripView) {

        private var mKeyboardTopPadding = 0

        fun setKeyboardTopPadding(keyboardTopPadding: Int) {
            mKeyboardTopPadding = keyboardTopPadding
        }

        private fun isInKeyboardTopPadding(y: Int): Boolean = y < mEventSendingRect.top + mKeyboardTopPadding

        override fun needsToForward(x: Int, y: Int): Boolean {
            // Forwarding an event only when MainKeyboardView is visible.
            // Because the visibility of MainKeyboardView is controlled by its parent
            // view in KeyboardSwitcher#setMainKeyboardFrame(), we should check the
            // visibility of the parent view.
            val mainKeyboardFrame = mSenderView.parent as? View ?: return false
            return mainKeyboardFrame.visibility == View.VISIBLE && isInKeyboardTopPadding(y)
        }

        override fun translateY(y: Int): Int {
            val translatedY = super.translateY(y)
            return if (isInKeyboardTopPadding(y)) {
                // The forwarded event should have coordinates that are inside of the target.
                min(translatedY, mEventReceivingRect.height() - 1)
            } else {
                translatedY
            }
        }
    }
}

private const val TAG = "InputView"

/**
 * The part of the navigation bar (the bottom [reportedInset] pixels of a screen that is [screenHeight] high) that a
 * view ending at [viewBottom] (in screen coordinates) lies under. When the window already leaves room for the
 * navigation bar, the view ends above it and nothing has to be reserved, whatever the reported inset is.
 */
internal fun navBarOverlap(reportedInset: Int, viewBottom: Int, screenHeight: Int): Int =
    (viewBottom - (screenHeight - reportedInset)).coerceIn(0, maxOf(reportedInset, 0))

/**
 * Whether the screen has its navigation bar at a side. Some devices (3 button navigation in landscape, #1029) still
 * give the keyboard window a bottom inset then, which must not be padded for.
 */
internal fun isSideNavBar(left: Int, right: Int, bottom: Int): Boolean = bottom == 0 && (left > 0 || right > 0)
