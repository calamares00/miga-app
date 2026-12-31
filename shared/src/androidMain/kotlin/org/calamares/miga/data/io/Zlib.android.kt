package org.calamares.miga.data.io

import java.io.ByteArrayOutputStream
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater

actual fun deflate(bytes: ByteArray): ByteArray {
    val deflater = Deflater(Deflater.BEST_COMPRESSION)
    deflater.setInput(bytes)
    deflater.finish()
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(1024)
    while (!deflater.finished()) {
        out.write(buffer, 0, deflater.deflate(buffer))
    }
    deflater.end()
    return out.toByteArray()
}

actual fun inflate(bytes: ByteArray, maxBytes: Int): ByteArray? {
    val inflater = Inflater()
    inflater.setInput(bytes)
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(1024)
    try {
        while (!inflater.finished()) {
            val count = inflater.inflate(buffer)
            if (count == 0 && !inflater.finished() && (inflater.needsInput() || inflater.needsDictionary())) return null
            out.write(buffer, 0, count)
            if (out.size() > maxBytes) return null
        }
    } catch (e: DataFormatException) {
        return null
    } finally {
        inflater.end()
    }
    return out.toByteArray()
}
