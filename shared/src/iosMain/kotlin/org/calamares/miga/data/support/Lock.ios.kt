package org.calamares.miga.data.support

import platform.Foundation.NSRecursiveLock

actual class Lock {
    private val lock = NSRecursiveLock()

    actual fun <T> locked(action: () -> T): T {
        lock.lock()
        try {
            return action()
        } finally {
            lock.unlock()
        }
    }
}
