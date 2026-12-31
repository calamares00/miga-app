package org.calamares.miga.data.io

/** [bytes] compressed as much as zlib can. */
expect fun deflate(bytes: ByteArray): ByteArray

/** What [deflate] compressed; null when it is damaged or takes more than [maxBytes]. */
expect fun inflate(bytes: ByteArray, maxBytes: Int): ByteArray?
