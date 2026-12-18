package com.laylaopen.sd

import android.graphics.Bitmap

/**
 * JNI bridge to stable-diffusion.cpp (on-device Stable Diffusion, GGUF checkpoints).
 *
 * The native library is built in the `:sdengine` module and exports only JNI entry points.
 */
object SdEngine {

    private var libraryLoaded = false

    val isAvailable: Boolean
        get() = libraryLoaded

    @Volatile
    private var loadedModelPath: String? = null

    fun ensureLoaded(): Boolean {
        if (libraryLoaded) return true
        return try {
            System.loadLibrary("layla_sd")
            libraryLoaded = true
            true
        } catch (t: Throwable) {
            false
        }
    }

    /** Loads a GGUF Stable Diffusion checkpoint. Returns 0 on success. */
    fun loadModel(modelPath: String, threads: Int = 4): Int {
        if (!ensureLoaded()) return -1
        val rc = nativeLoadModel(modelPath, threads)
        if (rc == 0) loadedModelPath = modelPath
        return rc
    }

    fun unload() {
        if (!libraryLoaded) return
        nativeUnload()
        loadedModelPath = null
    }

    fun isLoaded(): Boolean = libraryLoaded && loadedModelPath != null

    fun loadedModelPath(): String? = loadedModelPath

    fun lastError(): String {
        if (!libraryLoaded) return "Native diffusion engine not available for this ABI"
        return nativeLastError() ?: "Unknown error"
    }

    fun progress(): Int = if (libraryLoaded) nativeProgress() else 0

    fun cancel() {
        if (libraryLoaded) nativeCancel()
    }

    /**
     * Runs txt2img synchronously. Must be called from a background thread.
     * Returns null on failure; otherwise [Result.width], [Result.height] and RGBA pixels.
     */
    fun generate(
        prompt: String,
        negativePrompt: String = "",
        width: Int = 512,
        height: Int = 512,
        steps: Int = 20,
        cfg: Float = 7f,
        seed: Int = -1
    ): Result? {
        if (!ensureLoaded() || loadedModelPath == null) return null
        val resolvedSeed = if (seed < 0) (System.currentTimeMillis() and 0x7fffffff).toInt() else seed
        val outSize = IntArray(2)
        val bytes = nativeGenerate(prompt, negativePrompt, width, height, steps, cfg, resolvedSeed, outSize) ?: return null
        return Result(outSize[0], outSize[1], bytes)
    }

    class Result(val width: Int, val height: Int, val rgba: ByteArray)

    private external fun nativeLoadModel(modelPath: String, nThreads: Int): Int
    private external fun nativeUnload()
    private external fun nativeGenerate(
        prompt: String,
        negative: String,
        width: Int,
        height: Int,
        steps: Int,
        cfg: Float,
        seed: Int,
        outSize: IntArray
    ): ByteArray?
    private external fun nativeProgress(): Int
    private external fun nativeCancel()
    private external fun nativeLastError(): String
}

/** Converts raw RGBA bytes returned by [SdEngine.generate] into an Android [Bitmap]. */
fun SdEngine.Result.toBitmap(): Bitmap {
    val ints = IntArray(width * height)
    var i = 0
    var p = 0
    while (i + 3 < rgba.size && p < ints.size) {
        val r = rgba[i].toInt() and 0xFF
        val g = rgba[i + 1].toInt() and 0xFF
        val b = rgba[i + 2].toInt() and 0xFF
        val a = rgba[i + 3].toInt() and 0xFF
        ints[p] = (a shl 24) or (r shl 16) or (g shl 8) or b
        i += 4
        p++
    }
    return Bitmap.createBitmap(ints, width, height, Bitmap.Config.ARGB_8888)
}
