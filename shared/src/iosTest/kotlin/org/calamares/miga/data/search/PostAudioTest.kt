@file:OptIn(ExperimentalForeignApi::class)

package org.calamares.miga.data.search

import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.runBlocking
import org.calamares.miga.data.io.toNSData
import platform.Foundation.NSFileManager
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.writeToFile

class PostAudioTest {

    @Test
    fun `the sound of a video comes out as a file of its own and as frames with their headers`() = runBlocking {
        val path = NSTemporaryDirectory() + "post-audio-test.mp4"
        assertTrue(Base64.decode(VIDEO).toNSData().writeToFile(path, atomically = true))
        try {
            val audio = assertNotNull(audioOfVideoFile(path))
            assertTrue(audio.seconds in 1..2, "seconds: ${audio.seconds}")

            // An MP4 file ("ftyp" after the size of its first box).
            assertEquals("ftyp", audio.m4a.copyOfRange(4, 8).decodeToString())
            assertTrue(audio.m4a.size > 500, "m4a of ${audio.m4a.size} bytes")

            // AAC-LC at 22050 Hz (index 7), one channel: each frame behind a header that says its size.
            val aac = assertNotNull(audio.aac)
            var at = 0
            var frames = 0
            while (at < aac.size) {
                assertEquals(0xFF, aac[at].toInt() and 0xFF, "frame $frames")
                assertEquals(0xF1, aac[at + 1].toInt() and 0xFF, "frame $frames")
                assertEquals(0x5C, aac[at + 2].toInt() and 0xFF, "frame $frames")
                val length = ((aac[at + 3].toInt() and 0x03) shl 11) or ((aac[at + 4].toInt() and 0xFF) shl 3) or ((aac[at + 5].toInt() and 0xFF) shr 5)
                assertTrue(length > AdtsHeader.HEADER_SIZE, "frame $frames of $length bytes")
                at += length
                frames++
            }
            assertEquals(aac.size, at)
            // One second at 22050 Hz is 22 frames of 1024 samples, plus the one that primes the decoder.
            assertTrue(frames in 20..24, "$frames frames")
        } finally {
            NSFileManager.defaultManager.removeItemAtPath(path, null)
        }
    }

    @Test
    fun `a file that is no video gives nothing`() = runBlocking {
        val path = NSTemporaryDirectory() + "post-audio-test.txt"
        assertTrue("not a video".encodeToByteArray().toNSData().writeToFile(path, atomically = true))
        try {
            assertNull(audioOfVideoFile(path))
        } finally {
            NSFileManager.defaultManager.removeItemAtPath(path, null)
        }
    }

    @Test
    fun `the config of the track is found inside its descriptors`() {
        val config = byteArrayOf(0x13, 0x88.toByte())
        val decoder = byteArrayOf(0x04, 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x14, 0x40, 0x15) + ByteArray(11) +
            byteArrayOf(0x05, 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x02) + config
        val whole = byteArrayOf(0x03, 0x80.toByte(), 0x80.toByte(), 0x80.toByte(), 0x22, 0, 0, 0) + decoder + byteArrayOf(0x06, 0x01, 0x02)
        assertContentEquals(config, audioSpecificConfig(whole))
        assertContentEquals(config, audioSpecificConfig(decoder))
        assertContentEquals(config, audioSpecificConfig(byteArrayOf(0x05, 0x02) + config))
        // Already the config alone.
        assertContentEquals(config, audioSpecificConfig(config))
        assertNull(audioSpecificConfig(byteArrayOf()))
        assertNull(audioSpecificConfig(byteArrayOf(0x05, 0x09, 0x13)))
    }
}

/** One second of a black square with a 440 Hz tone (H.264 and AAC-LC at 22050 Hz, mono), made with ffmpeg. */
private const val VIDEO =
    "AAAAIGZ0eXBpc29tAAACAGlzb21pc28yYXZjMW1wNDEAAAWXbW9vdgAAAGxtdmhkAAAAAAAAAAAAAAAAAAAD6AAAA+gAAQAAAQAAAAAAAAAAAA" +
    "AAAAEAAAAAAAAAAAAAAAAAAAABAAAAAAAAAAAAAAAAAABAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAwAAAkF0cmFrAAAAXHRraGQA" +
    "AAADAAAAAAAAAAAAAAABAAAAAAAAA+gAAAAAAAAAAAAAAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAABAAAAAAAAAAAAAAAAAABAAAAAABAAAAAQAA" +
    "AAAAAkZWR0cwAAABxlbHN0AAAAAAAAAAEAAAPoAAAAAAABAAAAAAG5bWRpYQAAACBtZGhkAAAAAAAAAAAAAAAAAABAAAAAQABVxAAAAAAALWhk" +
    "bHIAAAAAAAAAAHZpZGUAAAAAAAAAAAAAAABWaWRlb0hhbmRsZXIAAAABZG1pbmYAAAAUdm1oZAAAAAEAAAAAAAAAAAAAACRkaW5mAAAAHGRyZW" +
    "YAAAAAAAAAAQAAAAx1cmwgAAAAAQAAASRzdGJsAAAAwHN0c2QAAAAAAAAAAQAAALBhdmMxAAAAAAAAAAEAAAAAAAAAAAAAAAAAAAAAABAAEABI" +
    "AAAASAAAAAAAAAABDExhdmMgbGlieDI2NAAAAAAAAAAAAAAAAAAAAAAAAAAAGP//AAAANmF2Y0MBZAAK/+EAGWdkAAqscgRewEQAAAMABAAAAw" +
    "AIPEiWEYABAAZo6EOPLIv9+PgAAAAAEHBhc3AAAAABAAAAAQAAABRidHJ0AAAAAAAAFjAAABYwAAAAGHN0dHMAAAAAAAAAAQAAAAEAAEAAAAAA" +
    "HHN0c2MAAAAAAAAAAQAAAAEAAAABAAAAAQAAABRzdHN6AAAAAAAAAsYAAAABAAAAFHN0Y28AAAAAAAAAAQAABiEAAAKldHJhawAAAFx0a2hkAA" +
    "AAAwAAAAAAAAAAAAAAAgAAAAAAAAPoAAAAAAAAAAAAAAABAQAAAAABAAAAAAAAAAAAAAAAAAAAAQAAAAAAAAAAAAAAAAAAQAAAAAAAAAAAAAAA" +
    "AAAAJGVkdHMAAAAcZWxzdAAAAAAAAAABAAAD6AAABAAAAQAAAAACHW1kaWEAAAAgbWRoZAAAAAAAAAAAAAAAAAAAViIAAFoiVcQAAAAAAC1oZG" +
    "xyAAAAAAAAAABzb3VuAAAAAAAAAAAAAAAAU291bmRIYW5kbGVyAAAAAchtaW5mAAAAEHNtaGQAAAAAAAAAAAAAACRkaW5mAAAAHGRyZWYAAAAA" +
    "AAAAAQAAAAx1cmwgAAAAAQAAAYxzdGJsAAAAfnN0c2QAAAAAAAAAAQAAAG5tcDRhAAAAAAAAAAEAAAAAAAAAAAABABAAAAAAViIAAAAAADZlc2" +
    "RzAAAAAAOAgIAlAAIABICAgBdAFQAAAAAALtoAAC7aBYCAgAUTiFblAAaAgIABAgAAABRidHJ0AAAAAAAALtoAAC7aAAAAIHN0dHMAAAAAAAAA" +
    "AgAAABYAAAQAAAAAAQAAAiIAAAAoc3RzYwAAAAAAAAACAAAAAQAAAAEAAAABAAAAAgAAABYAAAABAAAAcHN0c3oAAAAAAAAAAAAAABcAAABaAA" +
    "AAcgAAAEYAAABCAAAAQgAAAEAAAABFAAAAQAAAAEQAAAA/AAAAPgAAAEAAAAA/AAAAPQAAADwAAAA/AAAAOwAAAD4AAAA/AAAARgAAADoAAABN" +
    "AAAASQAAABhzdGNvAAAAAAAAAAIAAAXHAAAI5wAAABpzZ3BkAQAAAHJvbGwAAAACAAAAAf//AAAAHHNiZ3AAAAAAcm9sbAAAAAEAAAAXAAAAAQ" +
    "AAAD11ZHRhAAAANW1ldGEAAAAAAAAAIWhkbHIAAAAAAAAAAG1kaXJhcHBsAAAAAAAAAAAAAAAACGlsc3QAAAAIZnJlZQAACO9tZGF0ATBPqMxU" +
    "olTH6czxPbVtSSSSSSSQT07PTs9O2awx07HWVnR2dn/9R9jr1zYMDIqAMbNmwZEiRAxs2bBkUqKWU2blRSyyyyyyyyyyyyyyyyyyyyyyyyyyyy" +
    "y8AAACrgYF//+q3EXpvebZSLeWLNgg2SPu73gyNjQgLSBjb3JlIDE2NCByMzEwOCAzMWUxOWY5IC0gSC4yNjQvTVBFRy00IEFWQyBjb2RlYyAt" +
    "IENvcHlsZWZ0IDIwMDMtMjAyMyAtIGh0dHA6Ly93d3cudmlkZW9sYW4ub3JnL3gyNjQuaHRtbCAtIG9wdGlvbnM6IGNhYmFjPTEgcmVmPTE2IG" +
    "RlYmxvY2s9MTowOjAgYW5hbHlzZT0weDM6MHgxMzMgbWU9dW1oIHN1Ym1lPTEwIHBzeT0xIHBzeV9yZD0xLjAwOjAuMDAgbWl4ZWRfcmVmPTEg" +
    "bWVfcmFuZ2U9MjQgY2hyb21hX21lPTEgdHJlbGxpcz0yIDh4OGRjdD0xIGNxbT0wIGRlYWR6b25lPTIxLDExIGZhc3RfcHNraXA9MSBjaHJvbW" +
    "FfcXBfb2Zmc2V0PS0yIHRocmVhZHM9MSBsb29rYWhlYWRfdGhyZWFkcz0xIHNsaWNlZF90aHJlYWRzPTAgbnI9MCBkZWNpbWF0ZT0xIGludGVy" +
    "bGFjZWQ9MCBibHVyYXlfY29tcGF0PTAgY29uc3RyYWluZWRfaW50cmE9MCBiZnJhbWVzPTggYl9weXJhbWlkPTIgYl9hZGFwdD0yIGJfYmlhcz" +
    "0wIGRpcmVjdD0zIHdlaWdodGI9MSBvcGVuX2dvcD0wIHdlaWdodHA9MiBrZXlpbnQ9MTAga2V5aW50X21pbj0xIHNjZW5lY3V0PTQwIGludHJh" +
    "X3JlZnJlc2g9MCByY19sb29rYWhlYWQ9MTAgcmM9Y3JmIG1idHJlZT0xIGNyZj0yMy4wIHFjb21wPTAuNjAgcXBtaW49MCBxcG1heD02OSBxcH" +
    "N0ZXA9NCBpcF9yYXRpbz0xLjQwIGFxPTE6MS4wMACAAAAAEGWIgQACv/73ye/Apuvb34EBGpDainFkuLJcWS4f/3f/v8XrV9//1v/f664u/f/+" +
    "r/8/fri9fn/+r/9vjrWoDO7MMgzLIMDPPX6mK9hOLYEZGMRqIqNcVH0io+kVH03cSoMc3Gp+SN6UwE2ojMijZFG9FG9EHoogHmQGuhMVPPPPPP" +
    "wBLO+L4GSeKd+P29f4+vp5cVxV2uRpYPkzJd94TvnV7jQB8Nge+gDJmAz+4B8zYT7kH/gwT7qD/wAFwh/4bA9yA+MwT2y8AOwvikbW8rdeN/P/" +
    "9r5/+f/zF9c671UlX+fjVA7ZJS8l5KWzAzz2LGXAYvOJsCnY0vdOa8ITuNzv79gKC5ehgJLcAT4vgDKxm//c3Xec/+PH/n/NyXvWaxLme/nVAl" +
    "aUwwzwz1H2z/6c/yWSC1tlsjRZZGzaioosN716FywRtERQmCLgAPQvh+BrdbzvfP/979v/f/9NW4ziqrju5nr4vBX+dZQrXV+dYxRQhWEEIISV" +
    "rW1Th1VSYU5J50pC40hCcDE18AE+L4AkixjN//HndeO6/b+v/l/jUrS96ZLzX6fGoAeiha17l1Yj6gG3YWAQWtGMVtkVtkVrLVULGxSxbJTIJ7" +
    "QvJoBopwD0L4fgLnvXPfr/+1+n/v/+nUjOM581OeHjzNisq+6tcWKmLRFF7dVaX06lat8CsMyB/p3QUriUAiNOpS6oqvwBPi+AJHsgzf/xzxnr" +
    "vP7+v9v+sqXWs4xJufb6lgFA95pSYzDpn6oibAAEJa00UprRSTmcO1DhV1nISsmLoSLSQLHWXADuL4fgc9fNb559//7Xz//D/3y1yYl1i/n6oJ" +
    "0wUpSlKUvoN9N++9771MjSutRXQvnpRcoLUoJ2uiN6lirjwADqL4fgZmd7578f/2/f/8f/0qquLmJLz59ljwyyynKUpSnE165tc0pvTNqT1zNw" +
    "140p84SeSUgiZyshJNmcAPYviibmszOd9+v/7fz/7//wqrila13xufPtoFrMdR8DnPCQKv1jaN0Yeq9pVUlVaUkkrWLKiYrYFq8qUi9q8ADqL4" +
    "fgV4Vzz34//tfp/7//ldW1TXKSPt9XsY6zrXPWss8Yoq11Z81WrPDVWSsIK5xCaEM8xrlITG49M7gU4ADuL4QgEeqet873//e/b/3//KcVKnnu" +
    "pZneuMFrdLWts2WhBBFHZsjFHZFPDslEiZaVoW11DsI2AhhsJXcA8C+H4FZO9545//ufp/5//lqb4vLyLU+fa7Eoaq1rWvoxRiirWGqCFX5q6S" +
    "qbnR6KyogqFKC4sVF7i3AA7C+KAvVW+d779f/2/n/3//K13SsvVVXH6fF0IzmeMl1KU3EIUvO/Ra9zDFhbCxXKRSRkVmz2gJ7IxCGQJVcA8i+H" +
    "4F9zfe/Hj/+37//j/9lWidbyzO+JYtivelKUpS8U2+6nPepv33Qe60J0tRkbVFblAIixUXgJcADuL4fgczec89+v/7Xz//D/2i1S3PRvj9PvKF" +
    "ZSnKUpSlPCu1k9bWkgqZyVat2XWnOQlnlMX2xgWQ8DOsm4APYvh+Bqt5vvv3//te//z/+Zrd23xmcTPXHAUyUp220pSmCCdL0vTeUWtaN19DsU" +
    "KWyNlvFeyQTFjTGDQUX4AT4vgCSLGM3/7m6349/48f7f9RedZrKSPnzoBiwnO6RJe47OEgj4oAjKtfBVqzwV66+sOuaCisKyE6T0q1BGiRjQil" +
    "KaLgD2L4fgee3h45z/+9+3/v/+66lllZLr3+IFZ2pbZa37WhBBs2IxtGiK2yNq2NhYRGQWoLixe66KinABSC+SoqS+vG8qvX6f97nV1fndXHGa" +
    "q4AAAMKtHh4eHxLU4eHn3W7gAAAADqtjDw8/oG3+n9ID5f4/xoD+n9P6QGf/H+P8RHz/p/SBwAFAL4vgbyql9fO+b+OF9VV9bl1qrSwnP7+/v7" +
    "wzP5s+gEBk+Pj4Bgn399GgB9/4+PgwCff39wAMnx8NgAe/v7gAP/HwYwCff34="
