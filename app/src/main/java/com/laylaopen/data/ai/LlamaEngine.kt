package com.laylaopen.data.ai

import android.content.Context
import com.laylaopen.domain.model.GenerationParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.coroutineContext

/**
 * Serialises access to the single on-device LLM instance and exposes streaming generation.
 */
class LlamaEngine(private val appContext: Context) {

    private val mutex = Mutex()

    private val _status = MutableStateFlow<EngineStatus>(EngineStatus.Unloaded)
    val status: StateFlow<EngineStatus> = _status.asStateFlow()

    @Volatile
    private var loadedPath: String? = null

    @Volatile
    private var loadedCtx = 0

    private val nativeLibDir: String = File(appContext.applicationInfo.nativeLibraryDir).absolutePath

    /** Loads [path] if it is not already the active model. Returns null on success, else an error. */
    suspend fun ensureModel(path: String, contextSize: Int, threads: Int): String? = mutex.withLock {
        if (path.isBlank()) return "No language model selected. Download one from the Models tab."
        val file = File(path)
        if (!file.exists()) return "Model file not found: $path"
        if (loadedPath == path && _status.value is EngineStatus.Ready) return null

        _status.value = EngineStatus.Loading(file.name)
        val rc = withContext(Dispatchers.Default) {
            // Load/initialise the native runtime on a background thread so a failed dlopen can
            // never crash app startup. ggml needs this before it can find its CPU backends.
            val nativeError = LlamaBridge.ensureInitialized(nativeLibDir)
            if (nativeError != null) return@withContext -1
            // Unload any previous model before loading the new one.
            if (loadedPath != null) LlamaBridge.unload()
            LlamaBridge.loadModel(path, contextSize, threads)
        }
        if (rc != 0) {
            val msg = LlamaBridge.lastError().ifBlank { "Failed to load model (code $rc)" }
            _status.value = EngineStatus.Error(msg)
            loadedPath = null
            return msg
        }
        loadedPath = path
        loadedCtx = LlamaBridge.contextSize()
        _status.value = EngineStatus.Ready(file.name, loadedCtx)
        null
    }

    suspend fun unload() = mutex.withLock {
        withContext(Dispatchers.Default) { LlamaBridge.unload() }
        loadedPath = null
        loadedCtx = 0
        if (LlamaBridge.ensureLoaded()) _status.value = EngineStatus.Unloaded
    }

    /**
     * Runs chat completion, streaming text deltas through [onDelta]. Must only be called while
     * the model is loaded. [PromptTurn] roles are "system", "user" or "assistant".
     */
    suspend fun generate(
        messages: List<PromptTurn>,
        params: GenerationParams,
        onDelta: (String) -> Unit
    ): String = mutex.withLock {
        withContext(Dispatchers.Default) {
            val rc = LlamaBridge.startGeneration(
                messages = messages,
                maxTokens = params.maxTokens,
                temperature = params.temperature,
                topP = params.topP,
                topK = params.topK,
                minP = params.minP,
                repeatPenalty = params.repeatPenalty,
                seed = params.seed
            )
            if (rc != 0) {
                val err = LlamaBridge.lastError().ifBlank { "Generation failed (code $rc)" }
                throw LlamaException(err)
            }

            val output = StringBuilder()
            while (true) {
                coroutineContext.ensureActive()
                val chunk = LlamaBridge.nextChunk() ?: break
                if (chunk.isNotEmpty()) {
                    output.append(chunk)
                    onDelta(chunk)
                }
            }
            output.toString()
        }
    }

    /** Convenience wrapper for internal prompts (memory summaries, etc.) returning plain text. */
    suspend fun complete(messages: List<PromptTurn>, params: GenerationParams): String =
        generate(messages, params) { }

    /** Requests cancellation of the in-flight generation (safe to call from any thread). */
    fun cancel() {
        if (LlamaBridge.ensureLoaded()) LlamaBridge.stop()
    }

    fun activeContextSize(): Int = loadedCtx
}

class LlamaException(message: String) : Exception(message)

sealed interface EngineStatus {
    data object Unloaded : EngineStatus
    data class Loading(val name: String) : EngineStatus
    data class Ready(val name: String, val contextSize: Int) : EngineStatus
    data class Error(val message: String) : EngineStatus
}
