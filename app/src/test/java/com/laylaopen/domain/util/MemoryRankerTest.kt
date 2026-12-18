package com.laylaopen.domain.util

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryRankerTest {

    @Test
    fun cosineHandlesIdenticalAndOppositeVectors() {
        val a = floatArrayOf(1f, 0f, 0f)
        assertEquals(1f, MemoryRanker.cosine(a, a), 1e-5f)
        assertEquals(-1f, MemoryRanker.cosine(a, floatArrayOf(-2f, 0f, 0f)), 1e-5f)
        assertEquals(0f, MemoryRanker.cosine(a, floatArrayOf(0f, 1f, 0f)), 1e-5f)
    }

    @Test
    fun cosineRejectsMismatchedOrEmptyVectors() {
        assertEquals(0f, MemoryRanker.cosine(floatArrayOf(1f), floatArrayOf(1f, 2f)), 0f)
        assertEquals(0f, MemoryRanker.cosine(FloatArray(0), FloatArray(0)), 0f)
        assertEquals(0f, MemoryRanker.cosine(floatArrayOf(0f, 0f), floatArrayOf(1f, 1f)), 0f)
    }

    @Test
    fun lexicalScoreRewardsSharedKeywords() {
        val relevant = MemoryRanker.lexicalScore("Do I like green tea?", "Alex loves green tea in the morning.")
        val irrelevant = MemoryRanker.lexicalScore("Do I like green tea?", "The castle stands on a hill.")
        assertTrue(relevant > irrelevant)
        assertEquals(0f, irrelevant, 0f)
    }

    @Test
    fun embeddingPackingRoundTrips() {
        val values = floatArrayOf(0.5f, -0.25f, 3.14159f, 0f)
        val packed = MemoryRanker.packEmbedding(values)
        assertEquals(values.size * 4, packed.size)
        assertArrayEquals(values, MemoryRanker.unpackEmbedding(packed)!!, 1e-6f)
    }

    @Test
    fun unpackRejectsInvalidInput() {
        assertNull(MemoryRanker.unpackEmbedding(null))
        assertNull(MemoryRanker.unpackEmbedding(ByteArray(0)))
        assertNull(MemoryRanker.unpackEmbedding(ByteArray(3)))
    }
}
