package org.calamares.miga.data.follow

import org.calamares.miga.data.support.Lock

/**
 * Remembers a value worked out from a text, for the latest [capacity] texts (least recently used
 * go first). Thread-safe: feeds are worked out on background threads.
 */
internal class TextCache<T : Any>(private val capacity: Int = 4000) {

    /** The least recently used first. */
    private val values = LinkedHashMap<String, T>()
    private val lock = Lock()

    fun get(key: String, compute: () -> T): T {
        lock.locked { values.remove(key)?.also { values[key] = it } }?.let { return it }
        val value = compute()
        lock.locked {
            values.remove(key)
            values[key] = value
            if (values.size > capacity) values.remove(values.keys.first())
        }
        return value
    }
}
