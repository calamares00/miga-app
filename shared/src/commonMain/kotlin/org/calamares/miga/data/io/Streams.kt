package org.calamares.miga.data.io

import okio.Buffer
import okio.BufferedSource
import okio.Sink
import okio.Source
import okio.buffer

/** Reads the whole of it, throwing [TooLargeException] when it is longer than [limit] bytes. */
fun BufferedSource.readBytesAtMost(limit: Long): ByteArray {
    if (request(limit + 1)) throw TooLargeException(limit)
    return readByteArray()
}

/** UTF-8 text of the whole of it, with the same limit as [readBytesAtMost]. */
fun BufferedSource.readTextAtMost(limit: Long): String = readBytesAtMost(limit).decodeToString()

/** Lets through [limit] bytes and throws [TooLargeException] with one more, for what is copied straight to a file. */
fun Source.limitedTo(limit: Long): Source = CountedSource(this) { if (it > limit) throw TooLargeException(limit) }

/** [source], telling [onRead] after each read how many bytes went by until then. */
class CountedSource(private val source: Source, private val onRead: (total: Long) -> Unit = {}) : Source by source {
    var count = 0L
        private set

    override fun read(sink: Buffer, byteCount: Long): Long = source.read(sink, byteCount).also {
        if (it > 0) {
            count += it
            onRead(count)
        }
    }
}

/** Copies the whole of it to [sink], and closes neither. */
fun Source.copyTo(sink: Sink) {
    val chunk = Buffer()
    while (read(chunk, COPY_BYTES) >= 0) sink.write(chunk, chunk.size)
    sink.flush()
}

private const val COPY_BYTES = 64 * 1024L

/** The same, but closing it leaves the one underneath open. */
internal fun Sink.keptOpen(): Sink = object : Sink by this {
    override fun close() = flush()
}

internal fun Source.buffered(): BufferedSource = this as? BufferedSource ?: buffer()
