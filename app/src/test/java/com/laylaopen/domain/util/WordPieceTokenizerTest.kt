package com.laylaopen.domain.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WordPieceTokenizerTest {

    private val vocab = """
        [PAD]
        [UNK]
        [CLS]
        [SEP]
        hello
        world
        !
        ##ing
        ##s
        the
        a
        b
    """.trimIndent()

    @Test
    fun encodesClsAndSepWithPadding() {
        val tokenizer = WordPieceTokenizer.load(vocab)
        val encoding = tokenizer.encode("hello world!")
        assertEquals(256, encoding.inputIds.size)
        assertEquals(256, encoding.attentionMask.size)
        assertEquals(256, encoding.typeIds.size)

        // [CLS] hello world ! [SEP]
        assertEquals(2L, encoding.inputIds[0])
        assertEquals(4L, encoding.inputIds[1])
        assertEquals(5L, encoding.inputIds[2])
        assertEquals(6L, encoding.inputIds[3])
        assertEquals(3L, encoding.inputIds[4])
        assertEquals(0L, encoding.inputIds[5])

        assertEquals(1L, encoding.attentionMask[0])
        assertEquals(1L, encoding.attentionMask[4])
        assertEquals(0L, encoding.attentionMask[5])
    }

    @Test
    fun splitsUnknownWordsIntoWordPiecesAndMarksUnknown() {
        val tokenizer = WordPieceTokenizer.load(vocab)
        val encoding = tokenizer.encode("helloing unknown")
        // hello + ##ing + [UNK] + [SEP]
        assertEquals(4L, encoding.inputIds[1])
        assertEquals(7L, encoding.inputIds[2])
        assertEquals(1L, encoding.inputIds[3])
        assertEquals(3L, encoding.inputIds[4])
        assertEquals(0L, encoding.attentionMask[5])
    }

    @Test
    fun lowercasesAndStripsAccents() {
        val tokenizer = WordPieceTokenizer.load(vocab)
        val encoding = tokenizer.encode("HELLO")
        assertEquals(4L, encoding.inputIds[1])
        assertEquals(3L, encoding.inputIds[2])
    }

    @Test
    fun longTextIsTruncatedWithinLimit() {
        val tokenizer = WordPieceTokenizer.load(vocab, maxLength = 16)
        val text = (1..100).joinToString(" ") { "hello" }
        val encoding = tokenizer.encode(text)
        // 14 content tokens + [CLS] + [SEP] fill the whole length; no padding remains.
        assertEquals(16, encoding.inputIds.size)
        assertEquals(3L, encoding.inputIds[15])
        assertEquals(1L, encoding.attentionMask[15])
        assertEquals(16L, encoding.attentionMask.sum())
    }
}
