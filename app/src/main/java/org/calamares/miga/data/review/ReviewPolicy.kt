package org.calamares.miga.data.review

import android.content.Context
import androidx.core.content.edit

/**
 * When to ask for a Google Play rating: after finishing a recipe in cooking mode, a happy moment,
 * once the user has cooked a few times and used the app for some days, and at most every few
 * months. Play adds its own limits and may show nothing.
 */
object ReviewPolicy {

    const val MIN_COOKED = 2
    const val MIN_DAYS_INSTALLED = 3L
    const val DAYS_BETWEEN_ASKS = 120L
    private const val DAY_MS = 24L * 60 * 60 * 1000

    private const val PREFS = "review_prompt"
    private const val KEY_COOKED = "cooked"
    private const val KEY_LAST_ASKED = "last_asked"

    fun shouldAsk(cooked: Int, installedAt: Long, lastAskedAt: Long, now: Long): Boolean =
        cooked >= MIN_COOKED &&
            now - installedAt >= MIN_DAYS_INSTALLED * DAY_MS &&
            (lastAskedAt == 0L || now - lastAskedAt >= DAYS_BETWEEN_ASKS * DAY_MS)

    /** Counts a recipe finished in cooking mode; true when it is time to ask (and records the ask). */
    fun onCooked(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cooked = prefs.getInt(KEY_COOKED, 0) + 1
        val installedAt = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime }.getOrDefault(now)
        val ask = shouldAsk(cooked, installedAt, prefs.getLong(KEY_LAST_ASKED, 0L), now)
        prefs.edit {
            putInt(KEY_COOKED, cooked)
            if (ask) putLong(KEY_LAST_ASKED, now)
        }
        return ask
    }
}
