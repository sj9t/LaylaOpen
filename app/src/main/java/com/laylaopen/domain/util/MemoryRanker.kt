package com.laylaopen.domain.util

import kotlin.math.sqrt

/** Ranks long-term memories against a query using embeddings, with a lexical fallback. */
object MemoryRanker {

    fun cosine(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || a.size != b.size) return 0f
        var dot = 0f
        var na = 0f
        var nb = 0f
        for (i in a.indices) {
            dot += a[i] * b[i]
            na += a[i] * a[i]
            nb += b[i] * b[i]
        }
        if (na <= 0f || nb <= 0f) return 0f
        return dot / (sqrt(na) * sqrt(nb))
    }

    fun lexicalScore(query: String, memory: String): Float {
        val q = tokens(query)
        val m = tokens(memory)
        if (q.isEmpty() || m.isEmpty()) return 0f
        var overlap = 0
        for (t in q) if (t in m) overlap++
        return overlap.toFloat() / sqrt(q.size.toFloat() * m.size.toFloat())
    }

    private fun tokens(text: String): Set<String> =
        text.lowercase()
            .split(Regex("[^\\p{L}\\p{N}]+"))
            .asSequence()
            .filter { it.length >= 3 }
            .toSet()

    fun packEmbedding(values: FloatArray): ByteArray {
        val buffer = java.nio.ByteBuffer.allocate(values.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buffer.asFloatBuffer().put(values)
        return buffer.array()
    }

    fun unpackEmbedding(bytes: ByteArray?): FloatArray? {
        if (bytes == null || bytes.isEmpty() || bytes.size % 4 != 0) return null
        val buffer = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val floats = FloatArray(bytes.size / 4)
        buffer.asFloatBuffer().get(floats)
        return floats
    }
}
