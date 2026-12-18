package com.laylaopen.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioUtilsTest {

    @Test
    fun wavHeaderMatchesPcmParameters() {
        val pcm = ByteArray(3200) // 0.1 s of 16 kHz 16-bit mono
        val wav = AudioUtils.pcm16ToWav(pcm, 16000)
        assertEquals(44 + pcm.size, wav.size)
        assertEquals("RIFF", String(wav, 0, 4, Charsets.US_ASCII))
        assertEquals("WAVE", String(wav, 8, 4, Charsets.US_ASCII))
        assertEquals("fmt ", String(wav, 12, 4, Charsets.US_ASCII))
        assertEquals("data", String(wav, 36, 4, Charsets.US_ASCII))

        val sampleRate = leInt(wav, 24)
        val byteRate = leInt(wav, 28)
        val channels = leShort(wav, 22)
        val bits = leShort(wav, 34)
        val dataSize = leInt(wav, 40)

        assertEquals(16000, sampleRate)
        assertEquals(32000, byteRate)
        assertEquals(1, channels)
        assertEquals(16, bits)
        assertEquals(pcm.size, dataSize)
        assertEquals(36 + pcm.size, leInt(wav, 4))
    }

    @Test
    fun pcmFloatConversionRoundTrips() {
        val pcm = byteArrayOf(0x00, 0x00, 0xFF.toByte(), 0x7F, 0x00, 0x80.toByte())
        val floats = AudioUtils.pcm16ToFloat(pcm)
        assertEquals(3, floats.size)
        assertEquals(0f, floats[0], 1e-6f)
        assertTrue(floats[1] > 0.999f)
        assertEquals(-1f, floats[2], 1e-6f)
    }

    private fun leInt(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)

    private fun leShort(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)
}
