package org.calamares.miga.data.local

import platform.Foundation.NSUserDefaults

actual class SmallPrefs actual constructor(private val name: String) {
    private val prefs = NSUserDefaults.standardUserDefaults
    private fun full(key: String) = "$name.$key"

    actual fun string(key: String): String? = prefs.stringForKey(full(key))
    actual fun strings(key: String): Set<String> = prefs.stringArrayForKey(full(key)).orEmpty().map { it.toString() }.toSet()
    actual fun boolean(key: String, default: Boolean): Boolean = if (prefs.objectForKey(full(key)) == null) default else prefs.boolForKey(full(key))
    actual fun int(key: String, default: Int): Int = if (prefs.objectForKey(full(key)) == null) default else prefs.integerForKey(full(key)).toInt()
    actual fun put(key: String, value: Int) = prefs.setInteger(value.toLong(), full(key))
    actual fun put(key: String, value: String) = prefs.setObject(value, full(key))
    actual fun put(key: String, value: Set<String>) = prefs.setObject(value.toList(), full(key))
    actual fun put(key: String, value: Boolean) = prefs.setBool(value, full(key))
    actual fun remove(key: String) = prefs.removeObjectForKey(full(key))
}
