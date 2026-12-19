package com.laylaopen.data.repository

import com.laylaopen.sd.SdEngine
import com.laylaopen.sd.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Coordinates stable-diffusion.cpp model loading with Kotlin coroutines. The actual native
 * inference runs synchronously on [Dispatchers.Default]; callers can poll [progress].
 */
class ImageGenerator(
    private val settingsRepository: SettingsRepository,
    private val imageStore: ImageStore
) {
    private val mutex = Mutex()

    private val _progress = MutableStateFlow(0)
    val progress: StateFlow<Int> = _progress.asStateFlow()

    private val _generating = MutableStateFlow(false)
    val generating: StateFlow<Boolean> = _generating.asStateFlow()

    @Volatile
    private var loadedPath: String? = null

    suspend fun generate(
        prompt: String,
        negativePrompt: String = "",
        width: Int = 512,
        height: Int = 512,
        steps: Int = 20,
        cfg: Float = 7f,
        seed: Int = -1
    ): String = mutex.withLock {
        _generating.value = true
        _progress.value = 0
        try {
            withContext(Dispatchers.Default) {
                val settings = settingsRepository.settings.first()
                val path = settings.sdModelPath
                if (path.isBlank() || !File(path).isFile) {
                    throw IllegalStateException(
                        "No image model installed. Download Stable Diffusion 1.5 in the Models tab."
                    )
                }
                if (loadedPath != path || !SdEngine.isLoaded()) {
                    if (!SdEngine.ensureLoaded()) {
                        throw IllegalStateException("Image generation is not available on this device")
                    }
                    SdEngine.unload()
                    val rc = SdEngine.loadModel(path, threads = settings.threads.takeIf { it > 0 } ?: 4)
                    if (rc != 0) {
                        throw IllegalStateException("Failed to load image model: ${SdEngine.lastError()}")
                    }
                    loadedPath = path
                }
                val result = SdEngine.generate(
                    prompt = prompt,
                    negativePrompt = negativePrompt,
                    width = width.coerceIn(256, 1024),
                    height = height.coerceIn(256, 1024),
                    steps = steps.coerceIn(1, 60),
                    cfg = cfg,
                    seed = seed
                ) ?: throw IllegalStateException(SdEngine.lastError())
                val bitmap = result.toBitmap()
                val saved = imageStore.saveBitmap(bitmap, "gen")
                _progress.value = 100
                saved
            }
        } finally {
            _generating.value = false
        }
    }

    fun cancel() {
        if (SdEngine.isAvailable) SdEngine.cancel()
    }

    /** Forgets the loaded model path so the next generation reloads from settings. */
    fun reset() {
        loadedPath = null
    }

    /** Releases native model memory. Safe to call when no generation is running. */
    suspend fun unload() = mutex.withLock {
        withContext(Dispatchers.Default) { runCatching { SdEngine.unload() } }
        loadedPath = null
        _generating.value = false
    }
}
