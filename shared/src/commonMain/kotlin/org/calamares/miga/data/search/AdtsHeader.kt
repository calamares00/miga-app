package org.calamares.miga.data.search

/**
 * The 7-byte ADTS header that goes before each raw AAC frame so the stream can be read on its own
 * (an ".aac" file), built from the track's AudioSpecificConfig.
 */
internal class AdtsHeader(private val objectType: Int, private val frequencyIndex: Int, private val channels: Int) {

    fun forFrame(payloadSize: Int): ByteArray {
        val length = payloadSize + HEADER_SIZE
        return byteArrayOf(
            0xFF.toByte(),
            0xF1.toByte(), // MPEG-4, layer 0, no CRC
            (((objectType - 1) shl 6) or (frequencyIndex shl 2) or (channels shr 2)).toByte(),
            (((channels and 3) shl 6) or (length shr 11)).toByte(),
            ((length shr 3) and 0xFF).toByte(),
            (((length and 7) shl 5) or 0x1F).toByte(),
            0xFC.toByte() // buffer fullness (variable) and one frame
        )
    }

    companion object {
        const val HEADER_SIZE = 7

        private const val AAC_LC = 2
        private const val SBR = 5
        private const val PARAMETRIC_STEREO = 29

        /**
         * From the AudioSpecificConfig (5 bits object type, 4 bits frequency index, 4 bits channels).
         * HE-AAC (SBR, and parametric stereo), which Instagram uses, goes as its AAC-LC core:
         * decoders find the extension in the frames themselves. Null for what ADTS cannot carry
         * (explicit frequencies, other object types, odd channel setups).
         */
        fun from(config: ByteArray?): AdtsHeader? {
            if (config == null || config.size < 2) return null
            val first = config[0].toInt() and 0xFF
            val second = config[1].toInt() and 0xFF
            val objectType = (first shr 3).let { if (it == SBR || it == PARAMETRIC_STEREO) AAC_LC else it }
            val frequencyIndex = ((first and 0x07) shl 1) or (second shr 7)
            val channels = (second shr 3) and 0x0F
            if (objectType !in 1..4 || frequencyIndex > 12 || channels !in 1..7) return null
            return AdtsHeader(objectType, frequencyIndex, channels)
        }
    }
}
