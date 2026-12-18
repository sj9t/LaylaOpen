package com.laylaopen.domain.util

import java.text.Normalizer
import java.util.Locale

/**
 * Minimal BERT WordPiece tokenizer used for BGE-small sentence embeddings.
 * Produces `input_ids` and `attention_mask` for the ONNX model.
 */
class WordPieceTokenizer(vocab: Map<String, Int>, private val maxLength: Int = 256) {

    private val vocab = vocab
    private val clsId = vocab["[CLS]"] ?: 101
    private val sepId = vocab["[SEP]"] ?: 102
    private val unkId = vocab["[UNK]"] ?: 100
    private val padId = vocab["[PAD]"] ?: 0

    data class Encoding(val inputIds: LongArray, val attentionMask: LongArray, val typeIds: LongArray)

    fun encode(text: String): Encoding {
        val contentBudget = maxLength - 2
        val pieces = mutableListOf<Int>()
        for (token in basicTokenize(text)) {
            val subIds = wordPiece(token)
            for (id in subIds) {
                if (pieces.size >= contentBudget) break
                pieces += id
            }
            if (pieces.size >= contentBudget) break
        }
        val length = pieces.size + 2
        val ids = LongArray(maxLength) { padId.toLong() }
        val mask = LongArray(maxLength)
        val types = LongArray(maxLength)
        ids[0] = clsId.toLong()
        mask[0] = 1
        for (i in pieces.indices) {
            ids[i + 1] = pieces[i].toLong()
            mask[i + 1] = 1
        }
        ids[length - 1] = sepId.toLong()
        mask[length - 1] = 1
        return Encoding(ids, mask, types)
    }

    private fun basicTokenize(text: String): List<String> {
        val cleaned = cleanText(text)
        val out = mutableListOf<String>()
        val current = StringBuilder()
        for (ch in cleaned) {
            when {
                ch.isWhitespace() -> {
                    if (current.isNotEmpty()) {
                        out += current.toString()
                        current.clear()
                    }
                }
                isPunctuation(ch) -> {
                    if (current.isNotEmpty()) {
                        out += current.toString()
                        current.clear()
                    }
                    out += ch.toString()
                }
                isCjk(ch) -> {
                    if (current.isNotEmpty()) {
                        out += current.toString()
                        current.clear()
                    }
                    out += ch.toString()
                }
                else -> current.append(ch)
            }
        }
        if (current.isNotEmpty()) out += current.toString()
        return out
    }

    private fun wordPiece(token: String): List<Int> {
        if (token.isEmpty()) return emptyList()
        if (token.length > 100) return listOf(unkId)
        val subIds = mutableListOf<Int>()
        var start = 0
        while (start < token.length) {
            var end = token.length
            var foundId: Int? = null
            while (start < end) {
                var substr = token.substring(start, end)
                if (start > 0) substr = "##$substr"
                val id = vocab[substr]
                if (id != null) {
                    foundId = id
                    break
                }
                end--
            }
            if (foundId == null) {
                return listOf(unkId)
            }
            subIds += foundId
            start = end
        }
        return subIds
    }

    private fun cleanText(text: String): String {
        val normalized = Normalizer.normalize(text, Normalizer.Form.NFD)
        val sb = StringBuilder()
        for (ch in normalized) {
            when {
                Character.getType(ch) == Character.NON_SPACING_MARK.toInt() -> Unit
                ch == '\u0000' || ch == '\uFFFD' -> Unit
                else -> sb.append(ch)
            }
        }
        return sb.toString().lowercase(Locale.ROOT)
    }

    private fun isPunctuation(ch: Char): Boolean {
        val type = Character.getType(ch)
        return type == Character.CONNECTOR_PUNCTUATION.toInt() ||
            type == Character.DASH_PUNCTUATION.toInt() ||
            type == Character.START_PUNCTUATION.toInt() ||
            type == Character.END_PUNCTUATION.toInt() ||
            type == Character.INITIAL_QUOTE_PUNCTUATION.toInt() ||
            type == Character.FINAL_QUOTE_PUNCTUATION.toInt() ||
            type == Character.OTHER_PUNCTUATION.toInt()
    }

    private fun isCjk(ch: Char): Boolean {
        val block = Character.UnicodeBlock.of(ch)
        return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS ||
            block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A ||
            block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS ||
            block == Character.UnicodeBlock.HIRAGANA ||
            block == Character.UnicodeBlock.KATAKANA ||
            block == Character.UnicodeBlock.HANGUL_SYLLABLES
    }

    companion object {
        fun load(vocabText: String, maxLength: Int = 256): WordPieceTokenizer {
            val map = HashMap<String, Int>(32000)
            vocabText.lineSequence().forEachIndexed { index, line ->
                val token = line.trimEnd('\r', '\n').substringBefore(' ')
                if (token.isNotEmpty()) map[token] = index
            }
            return WordPieceTokenizer(map, maxLength)
        }
    }
}
