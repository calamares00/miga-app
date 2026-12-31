package org.calamares.miga.data.local

/** Runs [block] in a transaction: all its writes are kept, or none when it fails. */
expect suspend fun <R> AppDatabase.withTransaction(block: suspend () -> R): R
