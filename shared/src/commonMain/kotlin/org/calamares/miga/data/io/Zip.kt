package org.calamares.miga.data.io

import okio.Buffer
import okio.BufferedSink
import okio.Closeable
import okio.Deflater
import okio.DeflaterSink
import okio.Sink
import okio.Source
import okio.Timeout
import okio.buffer
import okio.use
import org.calamares.miga.data.support.localNow

private const val LOCAL_HEADER = 0x04034b50
private const val DESCRIPTOR = 0x08074b50
private const val CENTRAL_HEADER = 0x02014b50
private const val END = 0x06054b50
private const val END_64 = 0x06064b50
private const val END_64_LOCATOR = 0x07064b50
private const val STORED = 0
private const val DEFLATED = 8
private const val ENCRYPTED_FLAG = 1
private const val DESCRIPTOR_FLAG = 1 shl 3
private const val UTF8_FLAG = 1 shl 11
private const val VERSION = 20
private const val VERSION_64 = 45
private const val EXTRA_64 = 1
private const val MAX_16 = 0xFFFF
private const val MAX_32 = 0xFFFFFFFFL

/**
 * Reads a ZIP from the start to the end, without needing it to be a file: it may be coming out of
 * an encrypted backup. [next] goes to the next entry, whose content [content] then gives.
 */
class ZipReader(source: Source) : Closeable {
    private val input = source.buffered()
    private var entry: EntrySource? = null

    /** The path of the next entry; null after the last one. A folder ends in "/". */
    fun next(): String? {
        entry?.skipRest()
        entry = null
        // After the entries comes their list, which repeats what was read.
        if (!input.request(4) || input.peek().readIntLe() != LOCAL_HEADER) return null
        input.skip(6)
        val flags = input.readShortLe().toInt()
        val method = input.readShortLe().toInt()
        input.skip(4)
        val crc = input.readIntLe()
        var packed = input.readIntLe().toLong() and MAX_32
        val size = input.readIntLe().toLong() and MAX_32
        val nameBytes = input.readShortLe().toInt() and MAX_16
        val extraBytes = input.readShortLe().toLong() and MAX_16.toLong()
        val name = input.readUtf8(nameBytes.toLong())
        val extra = Buffer().also { input.readFully(it, extraBytes) }
        var is64 = false
        while (extra.size >= 4) {
            val id = extra.readShortLe().toInt()
            val field = Buffer().also { extra.readUpTo(it, extra.readShortLe().toLong() and MAX_16.toLong()) }
            if (id != EXTRA_64) continue
            is64 = true
            if (size == MAX_32 && field.size >= 8) field.skip(8)
            if (packed == MAX_32 && field.size >= 8) packed = field.readLongLe()
        }
        if (flags and ENCRYPTED_FLAG != 0) throw IOException("Encrypted ZIP entry")
        val described = flags and DESCRIPTOR_FLAG != 0
        entry = when {
            method == DEFLATED -> EntrySource(null, crc, described, is64)
            method == STORED && !described -> EntrySource(packed, crc, described = false, is64)
            else -> throw IOException("Unsupported ZIP entry: $method")
        }
        return name
    }

    /** What the entry of the last [next] holds. Closing it is not needed. */
    fun content(): Source = checkNotNull(entry) { "No entry" }

    override fun close() {
        entry?.release()
        entry = null
        input.close()
    }

    private fun Buffer.readUpTo(sink: Buffer, bytes: Long) = sink.write(this, minOf(bytes, size))

    /** [storedBytes] is null when the content is compressed, which says itself where it ends. */
    private inner class EntrySource(private var storedBytes: Long?, private var crc: Int, private val described: Boolean, private val is64: Boolean) : Source {
        private val inflating = if (storedBytes == null) Inflating() else null

        /** Bytes given to [inflating] that are still in [input]: it may not need them all. */
        private var fed = 0L
        private val check = Crc32()
        private var size = 0L
        private var finished = false

        override fun read(sink: Buffer, byteCount: Long): Long {
            if (finished) return -1
            val chunk = Buffer()
            val read = if (inflating != null) readInflated(chunk, byteCount, inflating) else readStored(chunk, byteCount)
            if (read < 0) {
                finish()
                return -1
            }
            check.add(chunk)
            size += read
            sink.write(chunk, chunk.size)
            return read
        }

        private fun readInflated(sink: Buffer, byteCount: Long, inflating: Inflating): Long {
            val out = ByteArray(minOf(PIECE_BYTES.toLong(), byteCount).toInt())
            while (true) {
                val read = inflating.read(out)
                if (read > 0) {
                    sink.write(out, 0, read)
                    return read.toLong()
                }
                input.skip(fed - inflating.unused)
                fed = 0
                if (inflating.isFinished) return -1
                if (input.exhausted()) throw IOException("The ZIP is cut short")
                fed = minOf(input.buffer.size, PIECE_BYTES.toLong())
                inflating.feed(input.peek().readByteArray(fed))
            }
        }

        private fun readStored(sink: Buffer, byteCount: Long): Long {
            val left = storedBytes ?: 0L
            if (left == 0L) return -1
            val read = input.read(sink, minOf(byteCount, left))
            if (read < 0) throw IOException("The ZIP is cut short")
            storedBytes = left - read
            return read
        }

        private fun finish() {
            release()
            if (described) {
                if (input.peek().readIntLe() == DESCRIPTOR) input.skip(4)
                crc = input.readIntLe()
                input.skip(if (is64 || size > MAX_32) 16 else 8)
            }
            if (crc != check.value) throw IOException("The ZIP is damaged")
        }

        fun release() {
            if (!finished) inflating?.end()
            finished = true
        }

        fun skipRest() {
            val skipped = Buffer()
            while (read(skipped, SKIP_BYTES) >= 0) skipped.clear()
        }

        override fun timeout(): Timeout = input.timeout()
        override fun close() = Unit
    }

    private companion object {
        const val SKIP_BYTES = 64 * 1024L
        const val PIECE_BYTES = 8 * 1024
    }
}

/** Writes a ZIP to [sink] as its entries come. [close] adds their list, without which it is not valid. */
class ZipWriter(sink: Sink) : Closeable {
    private val counted = CountedSink(sink)
    private val out = counted.buffer()
    private val position: Long get() = counted.count + out.buffer.size
    private val entries = mutableListOf<Entry>()
    private val time: Int
    private val date: Int

    init {
        val now = localNow()
        time = (now.hour shl 11) or (now.minute shl 5) or (now.second / 2)
        date = ((now.year - 1980) shl 9) or ((now.month.ordinal + 1) shl 5) or now.day
    }

    private class Entry(val name: ByteArray, val start: Long, val crc: Int, val packed: Long, val size: Long)

    fun add(path: String, bytes: ByteArray) = add(path, Buffer().write(bytes))

    /** Adds [content], which it does not close, compressed. */
    fun add(path: String, content: Source) {
        val name = path.encodeToByteArray()
        val start = position
        out.writeIntLe(LOCAL_HEADER)
        out.writeCommon(VERSION)
        // The check and the sizes go after the content, once known.
        repeat(3) { out.writeIntLe(0) }
        out.writeShortLe(name.size).writeShortLe(0).write(name)
        val contentStart = position
        val check = Crc32()
        val source = CountedSource(content)
        DeflaterSink(out.keptOpen(), Deflater(COMPRESSION, true)).use { deflated ->
            val chunk = Buffer()
            while (source.read(chunk, CHUNK_BYTES) >= 0) {
                check.add(chunk)
                deflated.write(chunk, chunk.size)
            }
        }
        val entry = Entry(name, start, check.value, position - contentStart, source.count)
        out.writeIntLe(DESCRIPTOR).writeIntLe(entry.crc)
        if (entry.is64) out.writeLongLe(entry.packed).writeLongLe(entry.size) else out.writeIntLe(entry.packed.toInt()).writeIntLe(entry.size.toInt())
        entries += entry
    }

    private val Entry.is64: Boolean get() = packed > MAX_32 || size > MAX_32

    private fun BufferedSink.writeCommon(version: Int) {
        writeShortLe(version).writeShortLe(DESCRIPTOR_FLAG or UTF8_FLAG).writeShortLe(DEFLATED).writeShortLe(time).writeShortLe(date)
    }

    override fun close() {
        val listStart = position
        entries.forEach { it.list() }
        val listBytes = position - listStart
        val end = position
        if (entries.size >= MAX_16 || listStart >= MAX_32 || listBytes >= MAX_32) {
            out.writeIntLe(END_64).writeLongLe(44).writeShortLe(VERSION_64).writeShortLe(VERSION_64).writeIntLe(0).writeIntLe(0)
            out.writeLongLe(entries.size.toLong()).writeLongLe(entries.size.toLong()).writeLongLe(listBytes).writeLongLe(listStart)
            out.writeIntLe(END_64_LOCATOR).writeIntLe(0).writeLongLe(end).writeIntLe(1)
        }
        val count = minOf(entries.size, MAX_16)
        out.writeIntLe(END).writeShortLe(0).writeShortLe(0).writeShortLe(count).writeShortLe(count)
        out.writeIntLe(minOf(listBytes, MAX_32).toInt()).writeIntLe(minOf(listStart, MAX_32).toInt()).writeShortLe(0)
        out.close()
    }

    /** Closes what is underneath and leaves the ZIP unfinished, after a failure. */
    fun abandon() = counted.close()

    private fun Entry.list() {
        // What does not fit in four bytes goes in an extra field, in this order.
        val big = listOf(size, packed, start).filter { it >= MAX_32 }
        out.writeIntLe(CENTRAL_HEADER).writeShortLe(if (big.isEmpty()) VERSION else VERSION_64)
        out.writeCommon(if (big.isEmpty()) VERSION else VERSION_64)
        out.writeIntLe(crc).writeIntLe(minOf(packed, MAX_32).toInt()).writeIntLe(minOf(size, MAX_32).toInt())
        out.writeShortLe(name.size).writeShortLe(if (big.isEmpty()) 0 else 4 + big.size * 8)
        // Comment, disk and attributes.
        out.writeShortLe(0).writeShortLe(0).writeShortLe(0).writeIntLe(0)
        out.writeIntLe(minOf(start, MAX_32).toInt()).write(name)
        if (big.isNotEmpty()) {
            out.writeShortLe(EXTRA_64).writeShortLe(big.size * 8)
            big.forEach { out.writeLongLe(it) }
        }
    }

    private class CountedSink(private val sink: Sink) : Sink by sink {
        var count = 0L
            private set

        override fun write(source: Buffer, byteCount: Long) {
            sink.write(source, byteCount)
            count += byteCount
        }
    }

    private companion object {
        const val COMPRESSION = 6
        const val CHUNK_BYTES = 64 * 1024L
    }
}

/** The check a ZIP keeps of each entry. */
internal class Crc32 {
    private var state = -1
    val value: Int get() = state.inv()

    /** Adds all of [bytes], without taking them out. */
    fun add(bytes: Buffer) {
        val copy = bytes.peek()
        val chunk = ByteArray(8 * 1024)
        while (true) {
            val read = copy.read(chunk)
            if (read < 0) return
            var crc = state
            for (i in 0 until read) crc = TABLE[(crc xor chunk[i].toInt()) and 0xFF] xor (crc ushr 8)
            state = crc
        }
    }

    private companion object {
        val TABLE = IntArray(256) { index ->
            var value = index
            repeat(8) { value = if (value and 1 != 0) (value ushr 1) xor 0xEDB88320.toInt() else value ushr 1 }
            value
        }
    }
}
