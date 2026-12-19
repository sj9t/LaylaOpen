package com.laylaopen.data.ai

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

/** On-device speech-to-text with Sherpa-ONNX Whisper (tiny.en). */
class SherpaSttEngine {

    private var recognizer: OfflineRecognizer? = null
    private var loadedDir: String? = null

    @Synchronized
    private fun getRecognizer(sttDir: String): OfflineRecognizer? {
        if (recognizer != null && loadedDir == sttDir) return recognizer
        release()
        val dir = File(sttDir)
        if (!dir.isDirectory) return null
        val encoder = File(dir, "tiny.en-encoder.int8.onnx").takeIf { it.isFile }
            ?: File(dir, "tiny.en-encoder.onnx").takeIf { it.isFile }
            ?: return null
        val decoder = File(dir, "tiny.en-decoder.int8.onnx").takeIf { it.isFile }
            ?: File(dir, "tiny.en-decoder.onnx").takeIf { it.isFile }
            ?: return null
        val tokens = File(dir, "tiny.en-tokens.txt").takeIf { it.isFile } ?: return null
        return runCatching {
            val config = OfflineRecognizerConfig(
                modelConfig = OfflineModelConfig(
                    whisper = OfflineWhisperModelConfig(
                        encoder = encoder.absolutePath,
                        decoder = decoder.absolutePath,
                        language = "en",
                        task = "transcribe",
                        tailPaddings = 1000
                    ),
                    tokens = tokens.absolutePath,
                    numThreads = 2,
                    provider = "cpu",
                    modelType = "whisper"
                )
            )
            OfflineRecognizer(assetManager = null, config = config).also {
                recognizer = it
                loadedDir = sttDir
            }
        }.getOrNull()
    }

    fun isAvailable(sttDir: String): Boolean {
        if (sttDir.isBlank()) return false
        return getRecognizer(sttDir) != null
    }

    suspend fun transcribe(samples: FloatArray, sampleRate: Int, sttDir: String): String =
        withContext(Dispatchers.Default) {
            if (samples.isEmpty() || sttDir.isBlank()) return@withContext ""
            val rec = getRecognizer(sttDir) ?: return@withContext ""
            val stream = rec.createStream()
            try {
                stream.acceptWaveform(samples, sampleRate)
                rec.decode(stream)
                rec.getResult(stream).text.trim()
            } finally {
                runCatching { stream.release() }
            }
        }

    @Synchronized
    fun release() {
        runCatching { recognizer?.release() }
        recognizer = null
        loadedDir = null
    }
}

/** Records mono 16 kHz PCM from the microphone. */
class AudioRecorder {

    private var thread: Thread? = null

    @Volatile
    private var recording = false

    private val chunks = mutableListOf<ByteArray>()
    private val lock = Any()

    @Volatile
    var lastError: String? = null
        private set

    val isRecording: Boolean get() = recording

    /** Opens the microphone synchronously so callers know immediately whether it failed. */
    fun start(): Boolean {
        if (recording) return true
        lastError = null
        val minBuffer = AudioRecord.getMinBufferSize(
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(2048)
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuffer * 2
            )
        } catch (t: Throwable) {
            lastError = t.message ?: "Unable to open microphone"
            return false
        }
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { recorder.release() }
            lastError = "Microphone unavailable"
            return false
        }
        try {
            recorder.startRecording()
        } catch (t: Throwable) {
            runCatching { recorder.release() }
            lastError = t.message ?: "Unable to start recording"
            return false
        }
        synchronized(lock) { chunks.clear() }
        recording = true
        thread = Thread {
            try {
                val buffer = ShortArray(minBuffer / 2)
                while (recording) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read > 0) {
                        val bytes = ByteArray(read * 2)
                        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
                        for (i in 0 until read) bb.putShort(buffer[i])
                        synchronized(lock) { chunks += bytes }
                    }
                }
                runCatching { recorder.stop() }
            } catch (t: Throwable) {
                lastError = t.message ?: "Recording failed"
            } finally {
                runCatching { recorder.release() }
                recording = false
            }
        }.apply {
            name = "layla-audio-recorder"
            start()
        }
        return true
    }

    /** Stops recording and returns mono 16 kHz float samples in [-1, 1]. */
    fun stop(): FloatArray {
        recording = false
        runCatching { thread?.join(1500) }
        thread = null
        val bytes = synchronized(lock) {
            val total = chunks.sumOf { it.size }
            val out = ByteArray(total)
            var offset = 0
            for (c in chunks) {
                System.arraycopy(c, 0, out, offset, c.size)
                offset += c.size
            }
            chunks.clear()
            out
        }
        val count = bytes.size / 2
        val samples = FloatArray(count)
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until count) {
            samples[i] = bb.short.toFloat() / 32768f
        }
        return samples
    }

    fun cancel() {
        recording = false
        runCatching { thread?.join(500) }
        thread = null
        synchronized(lock) { chunks.clear() }
    }

    companion object {
        const val SAMPLE_RATE = 16000
    }
}

/** Lightweight wrapper around the platform TextToSpeech engine. */
class AndroidTtsEngine(context: Context) {

    private val appContext = context.applicationContext

    private val ready = MutableStateFlow(false)
    val isReady: StateFlow<Boolean> = ready.asStateFlow()

    private val speaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = speaking.asStateFlow()

    private var tts: TextToSpeech? = null

    /** Binds to the platform TTS engine only when speech is actually requested. */
    @Synchronized
    private fun ensureTts(): TextToSpeech? {
        tts?.let { return it }
        val engine = runCatching {
            TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) ready.value = true
            }
        }.getOrNull() ?: return null
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                speaking.value = true
            }

            override fun onDone(utteranceId: String?) {
                speaking.value = false
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                speaking.value = false
            }
        })
        tts = engine
        return engine
    }

    fun speak(text: String, locale: Locale = Locale.getDefault()) {
        val clean = sanitizeForSpeech(text)
        if (clean.isBlank()) return
        if (!ready.value) return
        val engine = ensureTts() ?: return
        runCatching {
            val result = engine.setLanguage(locale)
            if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.language = Locale.US
            }
            engine.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "layla-${System.nanoTime()}")
        }
    }

    fun stop() {
        runCatching { tts?.stop() }
        speaking.value = false
    }

    fun shutdown() {
        runCatching { tts?.shutdown() }
        tts = null
        ready.value = false
        speaking.value = false
    }

    private fun sanitizeForSpeech(text: String): String {
        var s = text
        s = s.replace(Regex("```[\\s\\S]*?```"), " code block ")
        s = s.replace(Regex("!\\[[^]]*]\\([^)]*\\)"), " ")
        s = s.replace(Regex("[*_`>#~]"), "")
        s = s.replace(Regex("\\s+"), " ")
        return s.trim()
    }
}
