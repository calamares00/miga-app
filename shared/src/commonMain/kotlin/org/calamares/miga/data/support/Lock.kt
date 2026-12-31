package org.calamares.miga.data.support

/** Lets one thread at a time run what it is given; the same thread can enter again. */
expect class Lock() {
    fun <T> locked(action: () -> T): T
}
