package com.laylaopen.data.ai

import java.util.concurrent.atomic.AtomicBoolean

/**
 * JNI surface of the bundled llama.cpp build (`liblayla_llama.so`).
 *
 * All generation happens inside llama.cpp with the GGUF model's own chat template, so any
 * instruction-tuned GGUF that embeds a Jinja template works out of the box.
 */
object LlamaBridge {

    private val loaded = AtomicBoolean(false)
    private val initialized = AtomicBoolean(false)

    @Volatile
    var loadError: String? = null
        private set

    fun ensureLoaded(): Boolean {
        if (loaded.get()) return true
        synchronized(this) {
            if (loaded.get()) return true
            return try {
                System.loadLibrary("layla_llama")
                loaded.set(true)
                true
            } catch (t: Throwable) {
                loadError = t.message ?: "Unable to load native library layla_llama"
                false
            }
        }
    }

    /**
     * Loads ggml's dynamically loaded CPU backends from the app's native library directory.
     * Safe to call repeatedly; only the first call touches native code.
     */
    fun init(nativeLibDir: String) {
        if (!ensureLoaded() || initialized.get()) return
        synchronized(this) {
            if (initialized.get()) return
            runCatching { nativeInit(nativeLibDir) }
                .onFailure { loadError = it.message ?: "Native runtime initialization failed" }
            initialized.set(true)
        }
    }

    /** Loads the native runtime and initialises backends, returning null on success. */
    fun ensureInitialized(nativeLibDir: String): String? {
        if (!ensureLoaded()) return loadError ?: "Native library unavailable"
        init(nativeLibDir)
        return null
    }

    /** Loads a GGUF model and returns 0 on success. Replaces any previously loaded model. */
    fun loadModel(modelPath: String, contextSize: Int, threads: Int): Int {
        if (!ensureLoaded()) return -1
        return nativeLoadModel(modelPath, contextSize, threads)
    }

    fun unload() {
        if (ensureLoaded()) nativeUnload()
    }

    fun contextSize(): Int = if (ensureLoaded()) nativeContextSize() else 0

    fun lastError(): String =
        if (ensureLoaded()) nativeLastError() ?: "" else loadError ?: "Native runtime unavailable"

    /** Formats [messages] (alternating "system"/"user"/"assistant" roles) with the model template. */
    fun formatPrompt(messages: List<PromptTurn>): String {
        if (!ensureLoaded()) return ""
        return nativeFormatPrompt(messages.roles(), messages.contents()) ?: ""
    }

    fun countTokens(messages: List<PromptTurn>): Int {
        if (!ensureLoaded()) return 0
        return nativeCountTokens(messages.roles(), messages.contents())
    }

    fun startGeneration(
        messages: List<PromptTurn>,
        maxTokens: Int,
        temperature: Float,
        topP: Float,
        topK: Int,
        minP: Float,
        repeatPenalty: Float,
        seed: Int
    ): Int {
        if (!ensureLoaded()) return -1
        return nativeStart(
            messages.roles(),
            messages.contents(),
            maxTokens,
            temperature,
            topP,
            topK,
            minP,
            repeatPenalty,
            seed
        )
    }

    /** Returns the next generated text chunk, or null when finished/cancelled/failed. */
    fun nextChunk(): String? = if (ensureLoaded()) nativeNext() else null

    fun stop() {
        if (ensureLoaded()) nativeStop()
    }

    private fun List<PromptTurn>.roles() = Array(size) { this[it].role }
    private fun List<PromptTurn>.contents() = Array(size) { this[it].content }

    private external fun nativeInit(nativeLibDir: String)
    private external fun nativeLoadModel(modelPath: String, nCtx: Int, nThreads: Int): Int
    private external fun nativeUnload()
    private external fun nativeContextSize(): Int
    private external fun nativeLastError(): String
    private external fun nativeFormatPrompt(roles: Array<String>, contents: Array<String>): String
    private external fun nativeCountTokens(roles: Array<String>, contents: Array<String>): Int
    private external fun nativeStart(
        roles: Array<String>,
        contents: Array<String>,
        maxTokens: Int,
        temperature: Float,
        topP: Float,
        topK: Int,
        minP: Float,
        repeatPenalty: Float,
        seed: Int
    ): Int
    private external fun nativeNext(): String?
    private external fun nativeStop()
}

data class PromptTurn(val role: String, val content: String)
