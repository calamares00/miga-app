package org.calamares.miga.data.io

import java.io.FilterInputStream
import java.io.InputStream

/** UTF-8 text of the whole stream, with the same limit as [readBytesAtMost]. */
fun InputStream.readTextAtMost(limit: Long): String = readBytesAtMost(limit).toString(Charsets.UTF_8)

/**
 * Passes reads through and throws [TooLargeException] once more than [limit] bytes have been read,
 * for streams copied straight to a file.
 */
class LimitedInputStream(input: InputStream, private val limit: Long) : FilterInputStream(input) {
    private var count = 0L

    override fun read(): Int {
        val byte = super.read()
        if (byte >= 0) count(1)
        return byte
    }

    override fun read(b: ByteArray, off: Int, len: Int): Int {
        val read = super.read(b, off, len)
        if (read > 0) count(read.toLong())
        return read
    }

    override fun skip(n: Long): Long = super.skip(n).also { count(it) }

    private fun count(bytes: Long) {
        count += bytes
        if (count > limit) throw TooLargeException(limit)
    }
}
