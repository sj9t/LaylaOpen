package com.laylaopen.domain.util

import com.laylaopen.domain.model.CharacterCardV2
import com.laylaopen.domain.model.CharacterData
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Base64
import java.util.zip.CRC32

/**
 * Reads and writes TavernAI v2 character cards:
 *  - `.json` files containing a chara_card_v2 document (or a v1/plain object), and
 *  - `.png` files with the card JSON stored (base64) in a `chara` tEXt/iTXt chunk.
 */
object CharacterCardCodec {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
        explicitNulls = false
        encodeDefaults = true
    }

    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A
    )

    fun encode(card: CharacterCardV2): String = json.encodeToString(card)

    fun decodeJsonString(text: String): CharacterCardV2 {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) throw IllegalArgumentException("Empty character card")
        val element = json.parseToJsonElement(trimmed)
        val obj = element.jsonObject
        val payload: JsonObject = if (obj.containsKey("data") && obj["data"] is JsonObject) {
            obj
        } else {
            // v1 / flat card: wrap in a v2 envelope.
            JsonObject(
                buildMap {
                    put("spec", JsonPrimitive("chara_card_v2"))
                    put("spec_version", JsonPrimitive("2.0"))
                    put("data", obj)
                }
            )
        }
        val v2 = json.decodeFromJsonElement(CharacterCardV2.serializer(), payload)
        if (v2.spec.isNotBlank() && !v2.spec.startsWith("chara_card")) {
            throw IllegalArgumentException("Unsupported character card spec: ${v2.spec}")
        }
        val data = v2.data
        if (data.name.isBlank() && data.description.isBlank() && data.firstMes.isBlank()) {
            throw IllegalArgumentException("Character card has no name or content")
        }
        return v2.copy(spec = "chara_card_v2", specVersion = "2.0", data = normalize(data))
    }

    private fun normalize(data: CharacterData): CharacterData = data.copy(
        name = data.name.trim().ifBlank { "Unnamed" }
    )

    fun decodeJsonBytes(bytes: ByteArray): CharacterCardV2 =
        decodeJsonString(bytes.toString(StandardCharsets.UTF_8))

    /** True when [bytes] starts with the PNG signature. */
    fun isPng(bytes: ByteArray): Boolean =
        bytes.size >= 8 && PNG_SIGNATURE.indices.all { bytes[it] == PNG_SIGNATURE[it] }

    /** Extracts and decodes a character card from PNG metadata, if present. */
    fun readFromPng(png: ByteArray): CharacterCardV2? {
        if (!isPng(png)) return null
        var offset = 8
        while (offset + 12 <= png.size) {
            val length = readIntBe(png, offset)
            if (length < 0 || offset + 12L + length > png.size) break
            val type = String(png, offset + 4, 4, StandardCharsets.US_ASCII)
            val dataStart = offset + 8
            val card = when (type) {
                "tEXt" -> {
                    val raw = String(png, dataStart, length, StandardCharsets.ISO_8859_1)
                    val nul = raw.indexOf('\u0000')
                    if (nul > 0) {
                        val keyword = raw.substring(0, nul)
                        val value = raw.substring(nul + 1)
                        if (keyword.equals("chara", ignoreCase = true)) decodeCardPayload(value)
                        else if (keyword.equals("ccv3", ignoreCase = true)) decodeCardPayload(value)
                        else null
                    } else null
                }
                "iTXt" -> {
                    val keywordEnd = indexOfByte(png, dataStart, dataStart + length, 0)
                    if (keywordEnd > 0) {
                        val keyword = String(png, dataStart, keywordEnd - dataStart, StandardCharsets.ISO_8859_1)
                        if (keyword.equals("chara", ignoreCase = true) || keyword.equals("ccv3", ignoreCase = true)) {
                            // iTXt: keyword \0 compFlag compMethod languageTag \0 translatedKeyword \0 text
                            var p = keywordEnd + 1
                            if (p + 2 <= dataStart + length) {
                                p += 2
                                val langEnd = indexOfByte(png, p, dataStart + length, 0)
                                if (langEnd > 0) {
                                    p = langEnd + 1
                                    val transEnd = indexOfByte(png, p, dataStart + length, 0)
                                    if (transEnd > 0) {
                                        p = transEnd + 1
                                        val textEnd = dataStart + length
                                        if (p >= textEnd) null
                                        else decodeCardPayload(
                                            String(png, p, textEnd - p, StandardCharsets.UTF_8)
                                        )
                                    } else null
                                } else null
                            } else null
                        } else null
                    } else null
                }
                "IEND" -> break
                else -> null
            }
            if (card != null) return card
            offset += 12 + length
        }
        return null
    }

    private fun decodeCardPayload(value: String): CharacterCardV2? {
        val candidates = listOf(value.trim(), runCatching {
            String(Base64.getDecoder().decode(value.trim()), StandardCharsets.UTF_8)
        }.getOrNull(), runCatching {
            String(Base64.getMimeDecoder().decode(value.trim()), StandardCharsets.UTF_8)
        }.getOrNull())
        for (candidate in candidates) {
            if (candidate.isNullOrBlank()) continue
            if (!candidate.trimStart().startsWith("{")) continue
            runCatching { return decodeJsonString(candidate) }
        }
        return null
    }

    /** Inserts (or replaces) a base64 `chara` tEXt chunk in [pngBytes] and returns a new PNG. */
    fun embedIntoPng(pngBytes: ByteArray, card: CharacterCardV2): ByteArray {
        require(isPng(pngBytes)) { "Not a PNG image" }
        val payload = Base64.getEncoder().encodeToString(encode(card).toByteArray(StandardCharsets.UTF_8))
        val chunk = buildTextChunk("chara", payload)

        val out = ByteArrayOutputStream(pngBytes.size + chunk.size)
        out.write(pngBytes, 0, 8) // signature

        var offset = 8
        var inserted = false
        while (offset + 12 <= pngBytes.size) {
            val length = readIntBe(pngBytes, offset)
            if (length < 0 || offset + 12L + length > pngBytes.size) {
                // Malformed tail: append the rest untouched.
                out.write(pngBytes, offset, pngBytes.size - offset)
                offset = pngBytes.size
                break
            }
            val type = String(pngBytes, offset + 4, 4, StandardCharsets.US_ASCII)
            val total = 12 + length
            val isExistingChara = type == "tEXt" && run {
                val raw = String(pngBytes, offset + 8, length, StandardCharsets.ISO_8859_1)
                raw.startsWith("chara\u0000") || raw.startsWith("Chara\u0000")
            }
            if (type == "IEND") {
                if (!inserted) {
                    out.write(chunk)
                    inserted = true
                }
                out.write(pngBytes, offset, total)
            } else if (isExistingChara) {
                if (!inserted) {
                    out.write(chunk)
                    inserted = true
                }
                // Skips the old chunk.
            } else {
                out.write(pngBytes, offset, total)
            }
            offset += total
        }
        if (!inserted) out.write(chunk)
        return out.toByteArray()
    }

    private fun buildTextChunk(keyword: String, text: String): ByteArray {
        val data = ByteArrayOutputStream()
        data.write(keyword.toByteArray(StandardCharsets.ISO_8859_1))
        data.write(0)
        data.write(text.toByteArray(StandardCharsets.ISO_8859_1))
        val dataBytes = data.toByteArray()
        val typeBytes = "tEXt".toByteArray(StandardCharsets.US_ASCII)

        val crc = CRC32()
        crc.update(typeBytes)
        crc.update(dataBytes)

        val chunk = ByteArrayOutputStream()
        writeIntBe(chunk, dataBytes.size)
        chunk.write(typeBytes)
        chunk.write(dataBytes)
        writeIntBe(chunk, crc.value.toInt())
        return chunk.toByteArray()
    }

    private fun writeIntBe(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 24) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun readIntBe(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 24) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 8) or
            (bytes[offset + 3].toInt() and 0xFF)

    private fun indexOfByte(bytes: ByteArray, from: Int, until: Int, value: Int): Int {
        var i = from
        while (i < until && i < bytes.size) {
            if ((bytes[i].toInt() and 0xFF) == value) return i
            i++
        }
        return -1
    }
}
