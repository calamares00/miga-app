package org.calamares.miga.data.local

/** A few values kept outside the database: SharedPreferences on Android, NSUserDefaults on iPhone. */
expect class SmallPrefs(name: String) {
    fun string(key: String): String?
    fun strings(key: String): Set<String>
    fun boolean(key: String, default: Boolean = false): Boolean
    fun int(key: String, default: Int): Int
    fun put(key: String, value: Int)
    fun put(key: String, value: String)
    fun put(key: String, value: Set<String>)
    fun put(key: String, value: Boolean)
    fun remove(key: String)
}
