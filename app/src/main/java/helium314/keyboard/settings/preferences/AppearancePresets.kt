// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings.preferences

import android.content.Context
import android.util.Base64
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.settings.getProfileAwarePrefKey
import helium314.keyboard.latin.utils.DeviceProtectedUtils
import helium314.keyboard.latin.utils.ScreenProfile
import helium314.keyboard.latin.utils.prefs
import java.io.File
import java.util.UUID
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

private val themeSlots = listOf(Settings.PREF_THEME_COLORS, Settings.PREF_THEME_COLORS_NIGHT)
private val palettes = ThemePreferences.palettePrefixes

// Some appearance controls have other backup categories (e.g. the clipboard font).
private val extraKeys = setOf(
    Settings.PREF_KEY_BORDER_RADIUS, Settings.PREF_KEY_BORDER_RADIUS_FUNCTIONAL, Settings.PREF_KEY_BORDER_RADIUS_ACTION,
    Settings.PREF_BACKGROUND_BLUR_AMOUNT, Settings.PREF_USE_SYSTEM_WALLPAPER, Settings.PREF_CLEAR_CLIPBOARD_ICON,
    Settings.PREF_ENABLE_SPLIT_KEYBOARD, Settings.PREF_ENABLE_SPLIT_KEYBOARD_LANDSCAPE, Settings.PREF_ENABLE_SPLIT_KEYBOARD_UNFOLDED,
    Settings.PREF_USE_SYSTEM_EMOJI, Settings.PREF_SHOW_EMOJI_DESCRIPTIONS, Settings.PREF_CLIPBOARD_FONT_SCALE,
    Settings.PREF_SHOW_HINTS, Settings.PREF_POPUP_KEYS_LABELS_ORDER, Settings.PREF_POPUP_KEYS_ORDER,
    Settings.PREF_SHOW_POPUP_HINTS, Settings.PREF_SHOW_TLD_POPUP_KEYS, Settings.PREF_POPUP_ON,
    Settings.PREF_KEY_PREVIEW_WIDTH_SCALE, Settings.PREF_KEY_PREVIEW_HEIGHT_SCALE, Settings.PREF_KEY_PREVIEW_RADIUS,
    Settings.PREF_POPUP_KEYS_VERTICAL_OFFSET_PERCENT, Settings.PREF_ANIMATION_SPEED_SCALE,
    Settings.PREF_TOOLBAR_LONG_PRESS_HINT, Settings.PREF_FADE_UNAVAILABLE_TOOLBAR_KEYS
) + ScreenProfile.entries.flatMap { profile ->
    listOf(getProfileAwarePrefKey(Settings.PREF_ENABLE_SPLIT_KEYBOARD, profile),
        getProfileAwarePrefKey(Settings.PREF_ENABLE_SPLIT_KEYBOARD_LANDSCAPE, profile))
}

private fun isSetting(key: String) = key in extraKeys || ThemePreferences.isSetting(key)

private fun Map<String, *>.snapshot(): Map<String, *> {
    // Include only the active palettes. Looking up their keys directly avoids building
    // every prefix/name combination for each unrelated preference.
    val selected = filterTo(mutableMapOf<String, Any?>()) { isSetting(it.key) }
    for (slot in themeSlots) {
        val name = this[slot] as? String ?: continue
        for (prefix in palettes) {
            val key = prefix + name
            this[key]?.let { selected[key] = it }
        }
    }
    return selected
}

// Reuse an identical palette on later switches. Keep a palette edited since the snapshot intact.
private fun resolvePalettes(saved: Map<String, Any>, current: Map<String, *>): Map<String, Any> {
    val result = saved.filterTo(mutableMapOf<String, Any>()) { isSetting(it.key) }
    for (slot in themeSlots) {
        val name = saved[slot] as? String ?: continue
        val values = palettes.map { saved[it + name] }
        if (values.all { it == null }) continue // built-in
        var target = name
        var suffix = 1
        while (palettes.indices.any { i -> current.containsKey(palettes[i] + target) || result.containsKey(palettes[i] + target) }) {
            if (palettes.indices.all { i ->
                val key = palettes[i] + target
                (result[key] ?: current[key]) == values[i]
            }) break
            target = "$name (${suffix++})"
        }
        result[slot] = target
        palettes.forEachIndexed { i, prefix -> values[i]?.let { result[prefix + target] = it } }
    }
    return result
}

/** Private snapshots, accessed only from the settings screen on the IO dispatcher. */
internal class AppearancePresets(context: Context) {
    private val prefs = context.prefs()
    private val files = DeviceProtectedUtils.getFilesDir(context)
    private val directory = File(context.filesDir, "appearance_presets")

    private fun file(name: String): File {
        require(name.isNotBlank() && name == name.trim() && name.length <= MAX_NAME_LENGTH)
        val id = Base64.encodeToString(name.toByteArray(), ENCODING)
        return File(directory, "$id.zip")
    }

    fun names(): List<String> = directory.listFiles().orEmpty().filter { it.extension == "zip" }
        .mapNotNull { runCatching { Base64.decode(it.nameWithoutExtension, ENCODING).decodeToString() }.getOrNull() }
        .sortedWith(String.CASE_INSENSITIVE_ORDER)

    fun delete(name: String) = check(file(name).delete())

    fun save(name: String) {
        val target = file(name)
        check(directory.isDirectory || directory.mkdirs())
        val temp = File.createTempFile("saving", ".tmp", directory)
        try {
            ZipOutputStream(temp.outputStream().buffered()).use { zip ->
                zip.putNextEntry(ZipEntry("appearance"))
                settingsToJsonStream(prefs.all.snapshot(), zip)
                zip.closeEntry()
                for (asset in assets(files)) {
                    // Background images are already compressed.
                    val image = asset.name.startsWith("custom_background_image")
                    zip.setLevel(if (image) Deflater.NO_COMPRESSION else Deflater.BEST_SPEED)
                    zip.putNextEntry(ZipEntry(asset.name))
                    asset.inputStream().use { it.copyTo(zip) }
                    zip.closeEntry()
                }
            }
            check(temp.renameTo(target))
        } finally {
            temp.delete()
        }
    }

    private fun assets(dir: File) = checkNotNull(dir.listFiles { _, name -> isThemeAsset(name) }).filter { it.isFile }

    class Changes(val fonts: Boolean, val emoji: Boolean, val backgrounds: Boolean)

    /** Null means that this appearance is already active and the IME needs no refresh. */
    fun apply(name: String): Changes? {
        val tmp = File(files, "apply-${UUID.randomUUID()}")
        val incoming = mutableListOf<File>()
        var cleanup = true
        try {
            val saved = ZipFile(file(name)).use { zip ->
                val settings = requireNotNull(zip.getEntry("appearance"))
                val lines = zip.getInputStream(settings).bufferedReader().use { it.readLines() }
                // A truncated or unrecognised file must not reset the active appearance.
                require(lines.firstOrNull() == "boolean settings" && lines.getOrNull(lines.size - 2) == "string set settings")
                val values = readJsonLinesToMap(lines)
                for (entry in zip.entries()) {
                    if (entry.name == "appearance") continue
                    require(isThemeAsset(entry.name))
                    if (incoming.isEmpty()) check(tmp.mkdir())
                    val asset = File(tmp, entry.name)
                    incoming.add(asset)
                    zip.getInputStream(entry).use { input -> asset.outputStream().use { input.copyTo(it) } }
                    check(asset.length() == entry.size)
                }
                values
            }
            val current = prefs.all
            val resolved = resolvePalettes(saved, current)
            val keys = current.keys.filterTo(mutableSetOf(), ::isSetting)
            keys.addAll(resolved.keys)
            keys.removeAll { current[it] == resolved[it] }
            val existing = assets(files)
            if (keys.isEmpty() && existing.isEmpty() && incoming.isEmpty()) return null
            val affected = existing + incoming
            val changes = Changes(
                fonts = affected.any { it.name.endsWith("_font") },
                emoji = Settings.PREF_USE_SYSTEM_EMOJI in keys ||
                    affected.any { it.name == "custom_font" || it.name == "custom_emoji_font" },
                backgrounds = Settings.PREF_USE_SYSTEM_WALLPAPER in keys || Settings.PREF_BACKGROUND_BLUR_AMOUNT in keys ||
                    affected.any { it.name.startsWith("custom_background_image") }
            )
            if (changes.emoji) keys.add(Settings.PREF_EMOJI_MAX_SDK)
            val previous = File(tmp, "previous")
            if (existing.isNotEmpty()) check(previous.mkdirs())
            val installed = mutableListOf<File>()
            try {
                for (old in existing) check(old.renameTo(File(previous, old.name)))
                for (asset in incoming) {
                    val target = File(files, asset.name)
                    check(asset.renameTo(target))
                    installed.add(target)
                }
                if (keys.isNotEmpty() && !replace(keys, resolved)) {
                    replace(keys, current)
                    error("Cannot write appearance")
                }
            } catch (failure: Exception) {
                installed.forEach { it.delete() }
                // Never discard an original file if the filesystem cannot move it back.
                cleanup = false
                for (old in existing) {
                    val backup = File(previous, old.name)
                    if (backup.exists()) check(backup.renameTo(old))
                }
                cleanup = true
                throw failure
            }
            return changes
        } finally {
            if (cleanup && tmp.exists()) tmp.deleteRecursively()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun replace(keys: Collection<String>, values: Map<String, *>): Boolean {
        val editor = prefs.edit()
        for (key in keys) {
            when (val value = values[key]) {
                null -> editor.remove(key)
                is Boolean -> editor.putBoolean(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is String -> editor.putString(key, value)
                is Set<*> -> editor.putStringSet(key, value as Set<String>)
            }
        }
        // Reload once after the files and preferences have both been installed.
        val settings = Settings.getInstance()
        settings.stopListener()
        return try { editor.commit() } finally { settings.startListener() }
    }

    companion object {
        const val MAX_NAME_LENGTH = 60
        private const val ENCODING = Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
    }
}
