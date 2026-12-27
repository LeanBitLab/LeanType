/*
 * Copyright (C) 2014 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.keyboard.internal

import helium314.keyboard.keyboard.Key
import helium314.keyboard.keyboard.KeyFlick
import helium314.keyboard.keyboard.PointerTracker
import helium314.keyboard.keyboard.PopupKeysPanel

interface DrawingProxy {
    fun onKeyPressed(key: Key, withPreview: Boolean)
    fun onKeyReleased(key: Key, withAnimation: Boolean)
    /** Shows [label] in the preview of the pressed [key], or the key's own label if null. */
    fun showFlick(key: Key, flick: KeyFlick?) {}
    fun showPopupKeysKeyboard(key: Key, tracker: PointerTracker): PopupKeysPanel?
    fun startWhileTypingAnimation(fadeInOrOut: Int)
    fun showSlidingKeyInputPreview(tracker: PointerTracker?)
    fun showGestureTrail(tracker: PointerTracker, showsFloatingPreviewText: Boolean)
    fun dismissGestureFloatingPreviewTextWithoutDelay()

    companion object {
        const val FADE_IN = 0
        const val FADE_OUT = 1
    }
}
