package org.calamares.miga.data.io

/** Bytes nobody can guess, for keys. */
expect fun secureRandom(size: Int): ByteArray

/** The key PBKDF2-HMAC-SHA256 gets out of [password] (UTF-8). */
expect fun passwordKey(password: CharArray, salt: ByteArray, iterations: Int, size: Int): ByteArray

/**
 * AES-256-GCM with a [nonce] of 12 bytes: the encrypted [plain] followed by a tag of [GCM_TAG_BYTES],
 * which also covers [authenticated], sent in the clear.
 */
expect fun aesGcmEncrypt(key: ByteArray, nonce: ByteArray, authenticated: ByteArray, plain: ByteArray): ByteArray

/** What [aesGcmEncrypt] was given; null when the key is another or anything was changed. */
expect fun aesGcmDecrypt(key: ByteArray, nonce: ByteArray, authenticated: ByteArray, encrypted: ByteArray): ByteArray?

const val GCM_TAG_BYTES = 16

/**
 * The tag of AES-GCM without its last step, for the systems that only offer plain AES (GHASH, NIST
 * SP 800-38D). [hashKey] is the encryption of sixteen zeros.
 */
internal fun gcmHash(hashKey: ByteArray, authenticated: ByteArray, encrypted: ByteArray): ByteArray {
    // The products of the key with every value of four bits.
    val high = LongArray(16)
    val low = LongArray(16)
    var h = hashKey.longAt(0)
    var l = hashKey.longAt(8)
    high[8] = h
    low[8] = l
    var bit = 4
    while (bit > 0) {
        val carry = if (l and 1L != 0L) REDUCTION else 0L
        l = (h shl 63) or (l ushr 1)
        h = (h ushr 1) xor carry
        high[bit] = h
        low[bit] = l
        bit = bit shr 1
    }
    for (power in listOf(2, 4, 8)) for (rest in 1 until power) {
        high[power + rest] = high[power] xor high[rest]
        low[power + rest] = low[power] xor low[rest]
    }

    var stateHigh = 0L
    var stateLow = 0L
    fun add(blockHigh: Long, blockLow: Long) {
        val inHigh = stateHigh xor blockHigh
        val inLow = stateLow xor blockLow
        var outHigh = 0L
        var outLow = 0L
        for (digit in 0 until 32) {
            val value = ((if (digit < 16) inLow ushr (digit * 4) else inHigh ushr (digit * 4 - 64)) and 0xF).toInt()
            if (digit > 0) {
                val dropped = (outLow and 0xF).toInt()
                outLow = (outHigh shl 60) or (outLow ushr 4)
                outHigh = (outHigh ushr 4) xor REDUCED[dropped]
            }
            outHigh = outHigh xor high[value]
            outLow = outLow xor low[value]
        }
        stateHigh = outHigh
        stateLow = outLow
    }
    fun addAll(bytes: ByteArray) {
        var at = 0
        while (at + 16 <= bytes.size) {
            add(bytes.longAt(at), bytes.longAt(at + 8))
            at += 16
        }
        if (at < bytes.size) bytes.copyOfRange(at, bytes.size).copyOf(16).let { add(it.longAt(0), it.longAt(8)) }
    }
    addAll(authenticated)
    addAll(encrypted)
    add(authenticated.size * 8L, encrypted.size * 8L)
    return ByteArray(16) { ((if (it < 8) stateHigh ushr (56 - it * 8) else stateLow ushr (120 - it * 8)) and 0xFF).toByte() }
}

private const val REDUCTION = 0xE1L shl 56

/** What the four bits that fall off when moving a product add to it. */
private val REDUCED = LongArray(16) { bits ->
    var value = 0L
    for (bit in 0 until 4) if (bits and (1 shl bit) != 0) value = value xor (REDUCTION ushr (3 - bit))
    value
}

private fun ByteArray.longAt(at: Int): Long {
    var value = 0L
    for (i in 0 until 8) value = (value shl 8) or (this[at + i].toLong() and 0xFF)
    return value
}
