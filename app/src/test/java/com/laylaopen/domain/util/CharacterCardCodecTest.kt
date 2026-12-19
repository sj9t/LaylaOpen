package com.laylaopen.domain.util

import com.laylaopen.domain.model.CharacterCardV2
import com.laylaopen.domain.model.CharacterData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32

class CharacterCardCodecTest {

    private val sample = CharacterCardV2(
        data = CharacterData(
            name = "Test Character",
            description = "A {{char}} for {{user}}.",
            personality = "Bright and curious.",
            scenario = "A quiet cafe.",
            firstMes = "Hello there!",
            mesExample = "<START>\n{{user}}: Hi\n{{char}}: Hello!",
            tags = listOf("test", "sample"),
            creator = "unit-test"
        )
    )

    @Test
    fun jsonRoundTripPreservesFields() {
        val encoded = CharacterCardCodec.encode(sample)
        val decoded = CharacterCardCodec.decodeJsonString(encoded)
        assertEquals("chara_card_v2", decoded.spec)
        assertEquals("2.0", decoded.specVersion)
        assertEquals(sample.data, decoded.data)
    }

    @Test
    fun flatV1CardIsUpgradedToV2() {
        val v1 = """{"name":"Old Card","description":"Legacy format","first_mes":"Hi!"}"""
        val decoded = CharacterCardCodec.decodeJsonString(v1)
        assertEquals("chara_card_v2", decoded.spec)
        assertEquals("Old Card", decoded.data.name)
        assertEquals("Legacy format", decoded.data.description)
        assertEquals("Hi!", decoded.data.firstMes)
    }

    @Test
    fun unknownFieldsAreIgnored() {
        val json = """{"spec":"chara_card_v2","spec_version":"2.0","data":{"name":"N","lorebook":"ignored"}}"""
        val decoded = CharacterCardCodec.decodeJsonString(json)
        assertEquals("N", decoded.data.name)
    }

    @Test
    fun unsupportedSpecIsRejected() {
        val json = """{"spec":"something_else","data":{"name":"N"}}"""
        assertThrows(IllegalArgumentException::class.java) {
            CharacterCardCodec.decodeJsonString(json)
        }
    }

    @Test
    fun emptyCardIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            CharacterCardCodec.decodeJsonString("""{"spec":"chara_card_v2","data":{}}""")
        }
    }

    @Test
    fun invalidJsonIsRejected() {
        assertThrows(Exception::class.java) {
            CharacterCardCodec.decodeJsonString("not json at all")
        }
    }

    @Test
    fun embedIntoPngAndReadBack() {
        val png = fakePng()
        assertTrue(CharacterCardCodec.isPng(png))
        assertNull(CharacterCardCodec.readFromPng(png))

        val withCard = CharacterCardCodec.embedIntoPng(png, sample)
        val decoded = CharacterCardCodec.readFromPng(withCard)
        assertNotNull(decoded)
        assertEquals(sample.data.name, decoded!!.data.name)
        assertEquals(sample.data.firstMes, decoded.data.firstMes)

        // Embedding again replaces the previous chara chunk instead of duplicating it.
        val other = sample.copy(data = sample.data.copy(name = "Second"))
        val replaced = CharacterCardCodec.embedIntoPng(withCard, other)
        val replacedDecoded = CharacterCardCodec.readFromPng(replaced)
        assertEquals("Second", replacedDecoded?.data?.name)
        assertEquals(1, countChunks(replaced, "chara"))
    }

    @Test
    fun nonPngIsRejected() {
        assertThrows(IllegalArgumentException::class.java) {
            CharacterCardCodec.embedIntoPng("not a png".toByteArray(), sample)
        }
    }

    @Test
    fun malformedItxtChunkIsIgnoredSafely() {
        val brokenItxt = chunk("iTXt", "chara\u0000\u0000\u0000en\u0000".toByteArray(Charsets.ISO_8859_1))
        val png = fakePng().let { original ->
            val out = ByteArrayOutputStream()
            out.write(original, 0, original.size - 12)
            out.write(brokenItxt)
            out.write(original, original.size - 12, 12)
            out.toByteArray()
        }
        assertNull(CharacterCardCodec.readFromPng(png))
    }

    private fun fakePng(): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        val ihdr = ByteArrayOutputStream().apply {
            write(byteArrayOf(0, 0, 0, 1, 0, 0, 0, 1, 8, 6, 0, 0, 0))
        }.toByteArray()
        out.write(chunk("IHDR", ihdr))
        out.write(chunk("IEND", ByteArray(0)))
        return out.toByteArray()
    }

    private fun chunk(type: String, data: ByteArray): ByteArray {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        val crc = CRC32().apply {
            update(typeBytes)
            update(data)
        }
        val out = ByteArrayOutputStream()
        writeInt(out, data.size)
        out.write(typeBytes)
        out.write(data)
        writeInt(out, crc.value.toInt())
        return out.toByteArray()
    }

    private fun writeInt(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 24) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun countChunks(bytes: ByteArray, keyword: String): Int {
        val text = String(bytes, Charsets.ISO_8859_1)
        return Regex("$keyword\u0000").findAll(text).count()
    }
}
