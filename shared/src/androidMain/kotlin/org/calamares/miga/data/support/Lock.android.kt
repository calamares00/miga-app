package org.calamares.miga.data.support

actual class Lock {
    actual fun <T> locked(action: () -> T): T = synchronized(this) { action() }
}
