package com.laylaopen.domain.util

import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

/** Small helpers for 16 kHz mono PCM audio and WAV files. */
object AudioUtils {

    const val SAMPLE_RATE = 16000

    fun pcm16ToWavFile(file: File, pcm16: ByteArray, sampleRate: Int = SAMPLE_RATE) {
        file.parentFile?.mkdirs()
        file.writeBytes(pcm16ToWav(pcm16, sampleRate))
    }

    fun pcm16ToWav(pcm16: ByteArray, sampleRate: Int = SAMPLE_RATE): ByteArray {
        val out = ByteArrayOutputStream(44 + pcm16.size)
        val dataSize = pcm16.size
        val byteRate = sampleRate * 2
        out.write("RIFF".toByteArray(Charsets.US_ASCII))
        out.write(intLe(36 + dataSize))
        out.write("WAVE".toByteArray(Charsets.US_ASCII))
        out.write("fmt ".toByteArray(Charsets.US_ASCII))
        out.write(intLe(16))
        out.write(shortLe(1)) // PCM
        out.write(shortLe(1)) // mono
        out.write(intLe(sampleRate))
        out.write(intLe(byteRate))
        out.write(shortLe(2)) // block align
        out.write(shortLe(16)) // bits per sample
        out.write("data".toByteArray(Charsets.US_ASCII))
        out.write(intLe(dataSize))
        out.write(pcm16)
        return out.toByteArray()
    }

    fun pcm16ToFloat(pcm16: ByteArray, length: Int = pcm16.size / 2): FloatArray {
        val floats = FloatArray(length)
        val buffer = ByteBuffer.wrap(pcm16, 0, length * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until length) {
            floats[i] = buffer.short.toFloat() / 32768f
        }
        return floats
    }

    fun floatToWavFile(file: File, samples: FloatArray, sampleRate: Int) {
        val pcm = ByteArray(samples.size * 2)
        val buffer = ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) {
            val v = (s.coerceIn(-1f, 1f) * 32767f).roundToInt().coerceIn(-32768, 32767)
            buffer.putShort(v.toShort())
        }
        pcm16ToWavFile(file, pcm, sampleRate)
    }

    private fun intLe(v: Int): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte(),
        ((v shr 16) and 0xFF).toByte(), ((v shr 24) and 0xFF).toByte()
    )

    private fun shortLe(v: Int): ByteArray = byteArrayOf(
        (v and 0xFF).toByte(), ((v shr 8) and 0xFF).toByte()
    )
}
