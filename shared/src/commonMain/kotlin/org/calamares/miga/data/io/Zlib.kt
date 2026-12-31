package org.calamares.miga.data.io

/** [bytes] compressed as much as zlib can. */
expect fun deflate(bytes: ByteArray): ByteArray

/** What [deflate] compressed; null when it is damaged or takes more than [maxBytes]. */
expect fun inflate(bytes: ByteArray, maxBytes: Int): ByteArray?

/** Undoes the compression of a ZIP entry (deflate without a header) in pieces, telling where it ends. */
expect class Inflating() {
    /** Whether the end of the compressed data was reached. */
    val isFinished: Boolean

    /** How many of the last bytes given to [feed] it has not needed yet. */
    val unused: Int

    /** More compressed data, once [read] gives nothing. */
    fun feed(bytes: ByteArray)

    /** How many bytes it left in [out]; 0 when it needs more data or it is finished. Damaged data throws [IOException]. */
    fun read(out: ByteArray): Int

    /** Frees its memory. Nothing else can be called after it. */
    fun end()
}
