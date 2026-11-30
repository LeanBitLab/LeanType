/*
 * Copyright (C) 2026 LeanBitLab
 * SPDX-License-Identifier: GPL-3.0-only
 */
package helium314.keyboard.latin.utils

object GroqModels {
    val AVAILABLE_MODELS = listOf(
        "openai/gpt-oss-20b",
        "openai/gpt-oss-120b",
        "qwen/qwen3.8-27b"
    )
    const val DEFAULT_MODEL = "openai/gpt-oss-20b"

    val VOICE_MODELS = listOf(
        "whisper-large-v3-turbo",
        "whisper-large-v3"
    )
    const val DEFAULT_VOICE_MODEL = "whisper-large-v3-turbo"
}
