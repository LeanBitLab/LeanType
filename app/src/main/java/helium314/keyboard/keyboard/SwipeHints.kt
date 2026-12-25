// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode

internal fun swipeActionIcon(code: Int): String? = when (code) {
    KeyCode.CLIPBOARD_COPY -> "copy"
    KeyCode.CLIPBOARD_CUT -> "cut"
    KeyCode.CLIPBOARD_PASTE -> "paste"
    KeyCode.CLIPBOARD_SELECT_ALL -> "select_all"
    KeyCode.UNDO -> "undo"
    KeyCode.REDO -> "redo"
    else -> null
}

internal val SwipeAction.displayText: String
    get() = label ?: when (code) {
        KeyCode.ARROW_UP -> "↑"
        KeyCode.ARROW_DOWN -> "↓"
        KeyCode.WORD_LEFT, KeyCode.MOVE_START_OF_LINE -> "←"
        KeyCode.WORD_RIGHT, KeyCode.MOVE_END_OF_LINE -> "→"
        else -> "•"
    }
