package org.calamares.miga

/**
 * Runs [block] and drops any failure, for calls that may fail without harm: moving the focus,
 * opening another app, cleaning up a file. Unlike a bare `runCatching`, it says so and returns
 * nothing to ignore.
 */
inline fun bestEffort(block: () -> Unit) {
    try {
        block()
    } catch (_: Throwable) {
    }
}
