package com.laylaopen.domain.model

import java.util.Locale

enum class ModelKind(val label: String) {
    LLM("Language models"),
    SD("Image generation"),
    EMBEDDING("Memory embeddings"),
    STT("Speech recognition")
}

enum class ArchiveType { NONE, TAR_BZ2, ZIP }

data class ExtraFile(
    val url: String,
    val targetPath: String
)

data class CatalogModel(
    val id: String,
    val name: String,
    val kind: ModelKind,
    val description: String,
    val url: String,
    /** Path relative to the app's models directory. */
    val targetPath: String,
    val approxSizeBytes: Long,
    val license: String,
    val archive: ArchiveType = ArchiveType.NONE,
    /** Directory (relative to models directory) inside which an archive is extracted. */
    val extractDir: String? = null,
    /** Directory (relative to models directory) containing the unpacked model files. */
    val installedDir: String? = null,
    val extraFiles: List<ExtraFile> = emptyList(),
    val minRamGb: Int = 4
)

/** Recommended open models. Everything runs fully on-device once downloaded. */
object ModelCatalog {

    val models: List<CatalogModel> = listOf(
        CatalogModel(
            id = "qwen2.5-0.5b-instruct-q4",
            name = "Qwen2.5 0.5B Instruct (Q4_K_M)",
            kind = ModelKind.LLM,
            description = "Smallest recommended chat model (~398 MB). Fast on any recent phone; great for quick roleplay and testing.",
            url = "https://huggingface.co/bartowski/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/Qwen2.5-0.5B-Instruct-Q4_K_M.gguf",
            targetPath = "llm/Qwen2.5-0.5B-Instruct-Q4_K_M.gguf",
            approxSizeBytes = 397_808_192,
            license = "Apache-2.0",
            minRamGb = 4
        ),
        CatalogModel(
            id = "llama-3.2-1b-instruct-q4",
            name = "Llama 3.2 1B Instruct (Q4_K_M)",
            kind = ModelKind.LLM,
            description = "Compact Llama model (~808 MB) with strong instruction following.",
            url = "https://huggingface.co/bartowski/Llama-3.2-1B-Instruct-GGUF/resolve/main/Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            targetPath = "llm/Llama-3.2-1B-Instruct-Q4_K_M.gguf",
            approxSizeBytes = 807_694_464,
            license = "Llama 3.2 Community License",
            minRamGb = 6
        ),
        CatalogModel(
            id = "qwen2.5-1.5b-instruct-q4",
            name = "Qwen2.5 1.5B Instruct (Q4_K_M)",
            kind = ModelKind.LLM,
            description = "Best quality/size balance (~986 MB) for rich character chat and memory summaries.",
            url = "https://huggingface.co/bartowski/Qwen2.5-1.5B-Instruct-GGUF/resolve/main/Qwen2.5-1.5B-Instruct-Q4_K_M.gguf",
            targetPath = "llm/Qwen2.5-1.5B-Instruct-Q4_K_M.gguf",
            approxSizeBytes = 986_048_768,
            license = "Apache-2.0",
            minRamGb = 6
        ),
        CatalogModel(
            id = "bge-small-en-v1.5",
            name = "BGE small en v1.5 (quantized ONNX)",
            kind = ModelKind.EMBEDDING,
            description = "Sentence embedding model (~34 MB) that powers semantic long-term memory recall.",
            url = "https://huggingface.co/Xenova/bge-small-en-v1.5/resolve/main/onnx/model_quantized.onnx",
            targetPath = "embedding/model_quantized.onnx",
            approxSizeBytes = 34_014_426,
            license = "MIT",
            extraFiles = listOf(
                ExtraFile(
                    url = "https://huggingface.co/Xenova/bge-small-en-v1.5/resolve/main/vocab.txt",
                    targetPath = "embedding/vocab.txt"
                )
            ),
            minRamGb = 4
        ),
        CatalogModel(
            id = "whisper-tiny-en",
            name = "Whisper tiny.en (Sherpa-ONNX)",
            kind = ModelKind.STT,
            description = "On-device English speech-to-text (~118 MB archive). Used by the chat microphone button.",
            url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-tiny.en.tar.bz2",
            targetPath = "stt/sherpa-onnx-whisper-tiny.en.tar.bz2",
            approxSizeBytes = 118_071_777,
            license = "MIT",
            archive = ArchiveType.TAR_BZ2,
            extractDir = "stt",
            installedDir = "stt/sherpa-onnx-whisper-tiny.en",
            minRamGb = 4
        ),
        CatalogModel(
            id = "sd15-q4",
            name = "Stable Diffusion 1.5 (GGUF Q4_0)",
            kind = ModelKind.SD,
            description = "On-device image generation (~1.75 GB). Needs a device with 8 GB+ RAM; generation takes a few minutes per image.",
            url = "https://huggingface.co/gpustack/stable-diffusion-v1-5-GGUF/resolve/main/stable-diffusion-v1-5-Q4_0.gguf",
            targetPath = "sd/stable-diffusion-v1-5-Q4_0.gguf",
            approxSizeBytes = 1_747_190_784,
            license = "CreativeML OpenRAIL-M",
            minRamGb = 8
        )
    )

    fun formatBytes(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024) return String.format(Locale.US, "%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024) return String.format(Locale.US, "%.0f MB", mb)
        return String.format(Locale.US, "%.2f GB", mb / 1024.0)
    }
}
