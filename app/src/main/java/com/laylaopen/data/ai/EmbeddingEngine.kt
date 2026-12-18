package com.laylaopen.data.ai

import android.content.Context
import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import com.laylaopen.domain.util.WordPieceTokenizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer
import kotlin.math.sqrt

/**
 * Sentence embeddings from a BERT-style ONNX model (tested with BGE-small-en-v1.5),
 * executed through ONNX Runtime on the CPU. Disabled gracefully when model files are absent.
 */
class EmbeddingEngine(private val appContext: Context) {

    private val mutex = Mutex()
    private var session: OrtSession? = null
    private var tokenizer: WordPieceTokenizer? = null
    private var inputNames: Set<String> = emptySet()
    private var loadedModelPath: String? = null
    private var loadedVocabPath: String? = null

    suspend fun isConfigured(modelPath: String, vocabPath: String): Boolean =
        modelPath.isNotBlank() && vocabPath.isNotBlank() &&
            File(modelPath).isFile && File(vocabPath).isFile

    /** Lazily builds the ONNX session; returns false if files are missing or loading failed. */
    suspend fun ensureLoaded(modelPath: String, vocabPath: String): Boolean = mutex.withLock {
        if (session != null && loadedModelPath == modelPath && loadedVocabPath == vocabPath) return true
        releaseLocked()
        if (modelPath.isBlank() || vocabPath.isBlank()) return false
        val modelFile = File(modelPath)
        val vocabFile = File(vocabPath)
        if (!modelFile.isFile || !vocabFile.isFile) return false
        return withContext(Dispatchers.Default) {
            runCatching {
                val tok = WordPieceTokenizer.load(vocabFile.readText())
                val env = OrtEnvironment.getEnvironment()
                val opts = OrtSession.SessionOptions().apply {
                    setIntraOpNumThreads(2)
                    setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
                }
                val s = env.createSession(modelFile.absolutePath, opts)
                session = s
                tokenizer = tok
                inputNames = s.inputNames
                loadedModelPath = modelPath
                loadedVocabPath = vocabPath
                true
            }.getOrElse {
                releaseLocked()
                false
            }
        }
    }

    /** Returns an L2-normalised embedding, or null when the model is unavailable. */
    suspend fun embed(text: String, modelPath: String, vocabPath: String): FloatArray? {
        if (!ensureLoaded(modelPath, vocabPath)) return null
        return mutex.withLock {
            val s = session ?: return null
            val tok = tokenizer ?: return null
            withContext(Dispatchers.Default) {
                runCatching {
                    val encoding = tok.encode(text)
                    val env = OrtEnvironment.getEnvironment()
                    val inputs = HashMap<String, OnnxTensor>()
                    try {
                        fun putLong(name: String, values: LongArray) {
                            if (name !in inputNames) return
                            val buf = LongBuffer.wrap(values)
                            inputs[name] = OnnxTensor.createTensor(env, buf, longArrayOf(1, values.size.toLong()))
                        }
                        putLong("input_ids", encoding.inputIds)
                        putLong("attention_mask", encoding.attentionMask)
                        putLong("token_type_ids", encoding.typeIds)

                        val result = s.run(inputs)
                        try {
                            val tensor = result[0] as OnnxTensor
                            @Suppress("UNCHECKED_CAST")
                            val data = tensor.value as Array<Array<FloatArray>>
                            // CLS pooling, as recommended for BGE models.
                            val cls = data[0][0]
                            val out = FloatArray(cls.size)
                            var norm = 0f
                            for (i in cls.indices) {
                                out[i] = cls[i]
                                norm += cls[i] * cls[i]
                            }
                            norm = sqrt(norm)
                            if (norm > 0f) for (i in out.indices) out[i] /= norm
                            out
                        } finally {
                            result.close()
                        }
                    } finally {
                        inputs.values.forEach { runCatching { it.close() } }
                    }
                }.getOrNull()
            }
        }
    }

    suspend fun release() = mutex.withLock { releaseLocked() }

    private fun releaseLocked() {
        runCatching { session?.close() }
        session = null
        tokenizer = null
        inputNames = emptySet()
        loadedModelPath = null
        loadedVocabPath = null
    }
}
