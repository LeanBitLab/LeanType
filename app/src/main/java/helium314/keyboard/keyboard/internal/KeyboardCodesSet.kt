/*
 * Copyright (C) 2012 The Android Open Source Project
 * modified
 * SPDX-License-Identifier: Apache-2.0 AND GPL-3.0-only
 */

package helium314.keyboard.keyboard.internal

import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode
import helium314.keyboard.keyboard.internal.keyboard_parser.floris.KeyCode.checkAndConvertCode
import helium314.keyboard.latin.common.Constants

object KeyboardCodesSet {
    const val PREFIX_CODE = "!code/"

    private val sNameToIdMap = HashMap<String, Int>()

    private val ID_TO_NAME = arrayOf(
        "key_tab", "key_enter", "key_space", "key_shift", "key_capslock",
        "key_switch_alpha_symbol", "key_switch_alpha", "key_switch_symbol",
        "key_output_text", "key_delete", "key_forward_delete", "key_settings", "key_voice_input",
        "key_action_next", "key_action_previous", "key_shift_enter",
        "key_language_switch", "key_emoji", "key_unspecified", "key_clipboard",
        "key_toggle_onehanded", "key_start_onehanded", "key_stop_onehanded", "key_switch_onehanded",
        "key_arrow_up", "key_arrow_down", "key_word_left", "key_word_right", "key_clipboard_copy",
        "key_clipboard_cut", "key_clipboard_paste", "key_clipboard_select_all",
        "key_undo", "key_redo", "key_move_start_of_line", "key_move_end_of_line"
    )

    private val DEFAULT = intArrayOf(
        Constants.CODE_TAB, Constants.CODE_ENTER, Constants.CODE_SPACE,
        KeyCode.SHIFT, KeyCode.CAPS_LOCK, KeyCode.SYMBOL_ALPHA, KeyCode.ALPHA,
        KeyCode.SYMBOL, KeyCode.MULTIPLE_CODE_POINTS, KeyCode.DELETE, KeyCode.FORWARD_DELETE,
        KeyCode.SETTINGS, KeyCode.VOICE_INPUT, KeyCode.ACTION_NEXT,
        KeyCode.ACTION_PREVIOUS, KeyCode.SHIFT_ENTER, KeyCode.LANGUAGE_SWITCH,
        KeyCode.EMOJI, KeyCode.NOT_SPECIFIED, KeyCode.CLIPBOARD,
        KeyCode.TOGGLE_ONE_HANDED_MODE, KeyCode.TOGGLE_ONE_HANDED_MODE,
        KeyCode.TOGGLE_ONE_HANDED_MODE, KeyCode.SWITCH_ONE_HANDED_MODE,
        KeyCode.ARROW_UP, KeyCode.ARROW_DOWN, KeyCode.WORD_LEFT, KeyCode.WORD_RIGHT,
        KeyCode.CLIPBOARD_COPY, KeyCode.CLIPBOARD_CUT, KeyCode.CLIPBOARD_PASTE, KeyCode.CLIPBOARD_SELECT_ALL,
        KeyCode.UNDO, KeyCode.REDO, KeyCode.MOVE_START_OF_LINE, KeyCode.MOVE_END_OF_LINE
    )

    init {
        for (i in ID_TO_NAME.indices) {
            sNameToIdMap[ID_TO_NAME[i]] = i
        }
    }

    fun getCode(name: String?): Int {
        if (name == null) return KeyCode.NOT_SPECIFIED
        val id = sNameToIdMap[name]
        return if (id == null) {
            try {
                name.toInt().checkAndConvertCode()
            } catch (e: Exception) {
                throw RuntimeException("Unknown key code: $name")
            }
        } else {
            DEFAULT[id]
        }
    }
}
