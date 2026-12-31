package org.calamares.miga.data.export

import okio.Buffer
import okio.EOFException
import okio.Sink
import okio.Source
import okio.Timeout
import org.calamares.miga.data.io.GCM_TAG_BYTES
import org.calamares.miga.data.io.IOException
import org.calamares.miga.data.io.aesGcmDecrypt
import org.calamares.miga.data.io.aesGcmEncrypt
import org.calamares.miga.data.io.buffered
import org.calamares.miga.data.io.passwordKey
import org.calamares.miga.data.io.secureRandom

/** The password does not open the encrypted backup. */
class WrongBackupPasswordException : IOException("Wrong backup password")

/** The encrypted backup is damaged or was cut short. */
class CorruptedBackupException(message: String) : IOException(message)

/**
 * Password protection for backups, with each system's own cryptography only (no third-party crypto):
 *
 * - The key is derived from the password with PBKDF2-HMAC-SHA256 and a random 16-byte salt,
 *   [DEFAULT_ITERATIONS] iterations (OWASP's recommendation). The password itself is never stored.
 * - The content is encrypted with AES-256-GCM in independent segments, so a large backup with
 *   photos is never held in memory and every segment is authenticated as it is read. This is the
 *   segmented AEAD scheme of Tink's streaming AEAD: each segment's nonce is a random prefix, the
 *   segment number and a "last segment" flag, so segments cannot be reordered, removed or the file
 *   truncated without the decryption failing. The whole header is authenticated as well.
 *
 * File layout: header ("MIGAENC1", version, KDF id, iterations, salt, nonce prefix, segment size)
 * followed by the encrypted segments, each the full segment size plus the 16-byte tag, except the
 * last one, which may be shorter.
 */
object BackupCrypto {

    private val MAGIC = "MIGAENC1".encodeToByteArray()
    private const val FORMAT_VERSION: Byte = 1
    private const val KDF_PBKDF2_SHA256: Byte = 1
    const val DEFAULT_ITERATIONS = 600_000
    private const val SALT_SIZE = 16
    private const val NONCE_PREFIX_SIZE = 7
    private const val KEY_SIZE = 32
    const val DEFAULT_SEGMENT_SIZE = 64 * 1024
    private const val HEADER_SIZE = 8 + 1 + 1 + 4 + SALT_SIZE + NONCE_PREFIX_SIZE + 4

    /** Recommended minimum password length shown to the user. */
    const val MIN_PASSWORD_LENGTH = 8

    /** Whether [start], the first bytes of a file, are those of an encrypted backup. */
    fun isEncrypted(start: ByteArray): Boolean = start.size >= MAGIC.size && MAGIC.indices.all { start[it] == MAGIC[it] }

    /** Bytes needed to recognise an encrypted backup with [isEncrypted]. */
    val signatureSize: Int get() = MAGIC.size

    private fun nonce(prefix: ByteArray, segment: Int, last: Boolean): ByteArray =
        Buffer().write(prefix).writeInt(segment).writeByte(if (last) 1 else 0).readByteArray()

    /**
     * Wraps [output] so everything written to it is encrypted with [password]. Closing the result
     * writes the last segment and closes [output].
     */
    fun encrypt(
        output: Sink,
        password: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
        segmentSize: Int = DEFAULT_SEGMENT_SIZE
    ): Sink {
        val salt = secureRandom(SALT_SIZE)
        val prefix = secureRandom(NONCE_PREFIX_SIZE)
        val header = Buffer()
            .write(MAGIC).writeByte(FORMAT_VERSION.toInt()).writeByte(KDF_PBKDF2_SHA256.toInt())
            .writeInt(iterations).write(salt).write(prefix).writeInt(segmentSize)
            .readByteArray()
        output.write(Buffer().write(header), header.size.toLong())
        return EncryptingSink(output, passwordKey(password, salt, iterations, KEY_SIZE), prefix, header, segmentSize.toLong())
    }

    /**
     * Wraps [input], an encrypted backup, so reading it gives the original content. Throws
     * [WrongBackupPasswordException] right away when [password] does not open it, and
     * [CorruptedBackupException] while reading if the file was altered or cut short.
     */
    fun decrypt(input: Source, password: CharArray): Source {
        val data = input.buffered()
        val header = try {
            data.readByteArray(HEADER_SIZE.toLong())
        } catch (_: EOFException) {
            throw CorruptedBackupException("Header too short")
        }
        val fields = Buffer().write(header)
        if (!fields.readByteArray(MAGIC.size.toLong()).contentEquals(MAGIC)) throw CorruptedBackupException("Not an encrypted backup")
        val version = fields.readByte()
        val kdf = fields.readByte()
        if (version != FORMAT_VERSION || kdf != KDF_PBKDF2_SHA256) throw CorruptedBackupException("Unsupported format $version/$kdf")
        val iterations = fields.readInt()
        val salt = fields.readByteArray(SALT_SIZE.toLong())
        val prefix = fields.readByteArray(NONCE_PREFIX_SIZE.toLong())
        val segmentSize = fields.readInt()
        if (iterations !in 1..10_000_000 || segmentSize !in 1..(16 * 1024 * 1024)) throw CorruptedBackupException("Invalid header")
        val source = DecryptingSource(data, passwordKey(password, salt, iterations, KEY_SIZE), prefix, header, segmentSize)
        source.openFirstSegment()
        return source
    }

    private class EncryptingSink(
        private val output: Sink,
        private val key: ByteArray,
        private val prefix: ByteArray,
        private val header: ByteArray,
        private val segmentSize: Long
    ) : Sink {
        private val pending = Buffer()
        private var segment = 0
        private var closed = false

        override fun write(source: Buffer, byteCount: Long) {
            check(!closed) { "Already closed" }
            var remaining = byteCount
            while (remaining > 0) {
                // A full segment is only sealed once more data arrives, so the last one is always
                // the one written by close().
                if (pending.size == segmentSize) sealSegment(last = false)
                val count = minOf(remaining, segmentSize - pending.size)
                pending.write(source, count)
                remaining -= count
            }
        }

        private fun sealSegment(last: Boolean) {
            val sealed = aesGcmEncrypt(key, nonce(prefix, segment, last), header, pending.readByteArray())
            output.write(Buffer().write(sealed), sealed.size.toLong())
            segment++
        }

        /** What does not fill a segment yet waits for the rest. */
        override fun flush() = output.flush()

        override fun timeout(): Timeout = output.timeout()

        override fun close() {
            if (closed) return
            closed = true
            try {
                sealSegment(last = true)
            } finally {
                output.close()
            }
        }
    }

    private class DecryptingSource(
        input: Source,
        private val key: ByteArray,
        private val prefix: ByteArray,
        private val header: ByteArray,
        segmentSize: Int
    ) : Source {
        private val input = input.buffered()
        private val encryptedSize = segmentSize.toLong() + GCM_TAG_BYTES
        private val plain = Buffer()
        private var segment = 0
        private var finished = false

        fun openFirstSegment() {
            // The first segment only fails to authenticate with the wrong key, as the header is
            // valid by now; a truncated file is reported as damaged.
            if (!nextSegment()) throw WrongBackupPasswordException()
        }

        /** False when it does not authenticate. */
        private fun nextSegment(): Boolean {
            // One byte more tells whether there is another one after it.
            val last = !input.request(encryptedSize + 1)
            val sealed = if (last) input.readByteArray() else input.readByteArray(encryptedSize)
            if (sealed.size < GCM_TAG_BYTES) throw CorruptedBackupException("Truncated backup")
            plain.write(aesGcmDecrypt(key, nonce(prefix, segment, last), header, sealed) ?: return false)
            segment++
            finished = last
            return true
        }

        override fun read(sink: Buffer, byteCount: Long): Long {
            if (byteCount == 0L) return 0
            while (plain.exhausted()) {
                if (finished) return -1
                if (!nextSegment()) throw CorruptedBackupException("Segment $segment does not authenticate")
            }
            return plain.read(sink, byteCount)
        }

        override fun timeout(): Timeout = input.timeout()
        override fun close() = input.close()
    }
}
