package org.calamares.miga.data.export

import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import okio.Buffer
import okio.buffer
import okio.use

class BackupCryptoTest {

    // Few iterations and tiny segments keep the tests fast and cover the segment boundaries.
    private val password = "correcto caballo pila grapa".toCharArray()

    private fun encrypt(data: ByteArray): ByteArray {
        val out = Buffer()
        BackupCrypto.encrypt(out, password, iterations = 1000, segmentSize = 16).buffer().use { it.write(data) }
        return out.readByteArray()
    }

    private fun decrypt(data: ByteArray, pass: CharArray = password): ByteArray =
        BackupCrypto.decrypt(Buffer().write(data), pass).buffer().use { it.readByteArray() }

    @Test
    fun roundTripAcrossSegmentBoundaries() {
        listOf(0, 1, 15, 16, 17, 32, 33, 1000).forEach { size ->
            val data = Random(size).nextBytes(size)
            assertContentEquals(data, decrypt(encrypt(data)), "size $size")
        }
    }

    /** Put together with Java's own cryptography, as Miga for Android did before this code was shared. */
    @Test
    fun opensTheBackupsOfEarlierVersions() {
        assertTrue(decrypt(OLD_BACKUP.hexToByteArray(), "patatas y huevos: ñ".toCharArray()).decodeToString() == "Tortilla de patatas con cebolla")
    }

    @Test
    fun theResultIsRecognisedAndDoesNotRevealTheContent() {
        val encrypted = encrypt("manifest.json receta de tortilla".encodeToByteArray())
        assertTrue(BackupCrypto.isEncrypted(encrypted))
        assertFalse(BackupCrypto.isEncrypted("PK\u0003\u0004 zip".encodeToByteArray()))
        assertFalse("tortilla" in encrypted.decodeToString())
    }

    @Test
    fun aWrongPasswordIsReportedAsSuch() {
        val encrypted = encrypt("hola".encodeToByteArray())
        assertFailsWith<WrongBackupPasswordException> { decrypt(encrypted, "otra".toCharArray()) }
    }

    @Test
    fun aTruncatedOrAlteredBackupIsDetected() {
        val encrypted = encrypt(Random(7).nextBytes(100))
        // 100 bytes in 16-byte segments: six full ones and a last one with 4 bytes (plus its tag).
        assertFailsWith<CorruptedBackupException> { decrypt(encrypted.copyOf(encrypted.size - (4 + 16))) }
        val altered = encrypted.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }
        assertFailsWith<CorruptedBackupException> { decrypt(altered) }
    }

    @Test
    fun theSameContentEncryptsDifferentlyEveryTime() {
        val data = "igual".encodeToByteArray()
        assertFalse(encrypt(data).contentEquals(encrypt(data)))
    }

    private companion object {
        const val OLD_BACKUP = "4d494741454e43310101000003e8bf5903bb58cb352d441a9816e01ca09c86f614bb78e89700000010b85d6005a7fb3cd57c6516677f6f7992e863fbdedae43ba32cc49cfd129f2d92f4f5351d940bba9f3a31b8ae9d00215c8b56402d1fe40d86d0e5018458d913"
    }
}
