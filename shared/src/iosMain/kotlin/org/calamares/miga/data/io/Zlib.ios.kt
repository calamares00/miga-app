package org.calamares.miga.data.io

import kotlinx.cinterop.free
import kotlinx.cinterop.nativeHeap
import platform.zlib.Z_BUF_ERROR
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_STREAM_END
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2
import platform.zlib.z_stream
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.zlib.Z_BEST_COMPRESSION
import platform.zlib.Z_OK
import platform.zlib.compress2
import platform.zlib.compressBound
import platform.zlib.uLongfVar
import platform.zlib.uncompress

@OptIn(ExperimentalForeignApi::class)
actual fun deflate(bytes: ByteArray): ByteArray = memScoped {
    val out = ByteArray(compressBound(bytes.size.convert()).toInt())
    val length = alloc<uLongfVar>().apply { value = out.size.convert() }
    // An empty array has no first element to point at.
    val input = if (bytes.isEmpty()) ByteArray(1) else bytes
    input.usePinned { from ->
        out.usePinned { to ->
            compress2(to.addressOf(0).reinterpret<UByteVar>(), length.ptr, from.addressOf(0).reinterpret<UByteVar>(), bytes.size.convert(), Z_BEST_COMPRESSION)
        }
    }
    out.copyOf(length.value.toInt())
}

@OptIn(ExperimentalForeignApi::class)
actual fun inflate(bytes: ByteArray, maxBytes: Int): ByteArray? = memScoped {
    if (bytes.isEmpty()) return null
    val out = ByteArray(maxBytes)
    val length = alloc<uLongfVar>().apply { value = maxBytes.convert() }
    val result = bytes.usePinned { from ->
        out.usePinned { to ->
            uncompress(to.addressOf(0).reinterpret<UByteVar>(), length.ptr, from.addressOf(0).reinterpret<UByteVar>(), bytes.size.convert())
        }
    }
    if (result == Z_OK) out.copyOf(length.value.toInt()) else null
}

@OptIn(ExperimentalForeignApi::class)
actual class Inflating actual constructor() {
    private val stream = nativeHeap.alloc<z_stream>().apply {
        zalloc = null
        zfree = null
        opaque = null
        next_in = null
        avail_in = 0u
    }
    private var input = ByteArray(0)

    init {
        // Negative: without the header of zlib.
        check(inflateInit2(stream.ptr, -15) == Z_OK) { "zlib failed" }
    }

    private var finished = false
    actual val isFinished: Boolean get() = finished
    actual val unused: Int get() = stream.avail_in.toInt()

    actual fun feed(bytes: ByteArray) {
        input = bytes
        stream.avail_in = bytes.size.convert()
    }

    actual fun read(out: ByteArray): Int {
        if (isFinished || out.isEmpty() || input.isEmpty()) return 0
        val result = input.usePinned { from ->
            out.usePinned { to ->
                // With nothing left it points to the last byte, which is not read.
                stream.next_in = from.addressOf(minOf(input.size - unused, input.lastIndex)).reinterpret()
                stream.next_out = to.addressOf(0).reinterpret()
                stream.avail_out = out.size.convert()
                platform.zlib.inflate(stream.ptr, Z_NO_FLUSH)
            }
        }
        when (result) {
            Z_STREAM_END -> finished = true
            // Z_BUF_ERROR: it could not go on without more data.
            Z_OK, Z_BUF_ERROR -> Unit
            else -> throw IOException("The compressed data is damaged")
        }
        return out.size - stream.avail_out.toInt()
    }

    actual fun end() {
        inflateEnd(stream.ptr)
        nativeHeap.free(stream)
    }
}
