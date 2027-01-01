package org.calamares.miga.data.local

import android.content.Context
import android.content.SharedPreferences

actual class SmallPrefs actual constructor(private val name: String) {
    private val prefs: SharedPreferences get() = AppContext.app.getSharedPreferences(name, Context.MODE_PRIVATE)

    actual fun string(key: String): String? = prefs.getString(key, null)
    // A copy: the set SharedPreferences gives must not be changed nor kept.
    actual fun strings(key: String): Set<String> = prefs.getStringSet(key, null).orEmpty().toSet()
    actual fun boolean(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)
    actual fun int(key: String, default: Int): Int = prefs.getInt(key, default)
    actual fun put(key: String, value: Int) = prefs.edit().putInt(key, value).apply()
    actual fun put(key: String, value: String) = prefs.edit().putString(key, value).apply()
    actual fun put(key: String, value: Set<String>) = prefs.edit().putStringSet(key, value).apply()
    actual fun put(key: String, value: Boolean) = prefs.edit().putBoolean(key, value).apply()
    actual fun remove(key: String) = prefs.edit().remove(key).apply()
}
