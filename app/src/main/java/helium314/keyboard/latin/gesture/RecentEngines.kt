// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.gesture

/** The [max] most recently used values by key, [destroy] gets each one that is replaced or dropped. Not thread safe. */
class RecentEngines<T : Any>(private val max: Int, private val destroy: (T) -> Unit) {
    private val values = LinkedHashMap<String, T>() // oldest first

    operator fun get(key: String): T? = values[key]

    /** Marks [key] as the one used last. */
    fun use(key: String) {
        values.remove(key)?.let { values[key] = it }
    }

    fun put(key: String, value: T) {
        values.remove(key)?.let(destroy)
        values[key] = value
        while (values.size > max) values.remove(values.keys.first())?.let(destroy)
    }

    fun clear() {
        values.values.forEach(destroy)
        values.clear()
    }
}
