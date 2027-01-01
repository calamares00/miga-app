package org.calamares.miga.data.io

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The examples of the specification of GCM (McGrew and Viega) and of PBKDF2 with SHA-256. */
class AesTest {
    private val authenticated = "feedfacedeadbeeffeedfacedeadbeefabaddad2".hexToByteArray()

    @Test
    fun hashOfTheSpecification() {
        val one = gcmHash("66e94bd4ef8a2c3b884cfa59ca342b2e".hexToByteArray(), ByteArray(0), "0388dace60b6a392f328c2b971b2fe78".hexToByteArray())
        assertEquals("f38cbb1ad69223dcc3457ae5b6b0f885", one.toHexString())
        val content = "42831ec2217774244b7221b784d0d49ce3aa212f2c02a4e035c17e2329aca12e21d514b25466931c7d8f6a5aac84aa051ba30b396a0aac973d58e091"
        val two = gcmHash("b83b533708bf535d0aa6e52980d53b78".hexToByteArray(), authenticated, content.hexToByteArray())
        assertEquals("698e57f70e6ecc7fd9463b7260a9ae5f", two.toHexString())
    }

    @Test
    fun encryptionOfTheSpecification() {
        val key = "feffe9928665731c6d6a8f9467308308feffe9928665731c6d6a8f9467308308".hexToByteArray()
        val nonce = "cafebabefacedbaddecaf888".hexToByteArray()
        val plain = "d9313225f88406e5a55909c5aff5269a86a7a9531534f7da2e4c303d8a318a721c3c0c95956809532fcf0e2449a6b525b16aedf5aa0de657ba637b39".hexToByteArray()
        val sealed = aesGcmEncrypt(key, nonce, authenticated, plain)
        assertEquals(
            "522dc1f099567d07f47f37a32a84427d643a8cdcbfe5c0c97598a2bd2555d1aa8cb08e48590dbb3da7b08b1056828838c5f61e6393ba7a0abcc9f662" +
                "76fc6ece0f4e1768cddf8853bb2d551b",
            sealed.toHexString()
        )
        assertContentEquals(plain, aesGcmDecrypt(key, nonce, authenticated, sealed))
        assertNull(aesGcmDecrypt(key, nonce, ByteArray(0), sealed))
        sealed[3] = (sealed[3] + 1).toByte()
        assertNull(aesGcmDecrypt(key, nonce, authenticated, sealed))
    }

    @Test
    fun keyOutOfAPassword() {
        val salt = "salt".encodeToByteArray()
        assertEquals("120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b", passwordKey("password".toCharArray(), salt, 1, 32).toHexString())
        assertEquals("c5e478d59288c841aa530db6845c4c8d962893a001ce4e11a4963873aa98134a", passwordKey("password".toCharArray(), salt, 4096, 32).toHexString())
    }
}
