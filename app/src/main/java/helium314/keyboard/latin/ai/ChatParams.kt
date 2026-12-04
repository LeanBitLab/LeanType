// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.ai

/**
 * The request as chat messages, in addition to the plain prompt: a plugin from 1.0.2 on puts them into the chat format
 * stored in the model file. Older plugins ignore these parameters.
 */
fun chatParams(instruction: String, text: String, thinking: Boolean): Map<String, Any> {
    val (system, user) = when {
        instruction.contains("{text}") -> null to instruction.replace("{text}", text)
        // no text, e.g. a custom key that only uses the clipboard: the instruction is the request
        text.isBlank() -> null to instruction.trim()
        else -> instruction.trim() to text
    }
    val params = mapOf("chat_user" to user, "enable_thinking" to thinking, "show_thinking" to thinking)
    return if (system == null) params else params + ("chat_system" to system)
}
