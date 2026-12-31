package org.calamares.miga.data.io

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
