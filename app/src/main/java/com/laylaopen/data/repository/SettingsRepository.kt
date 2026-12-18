package com.laylaopen.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.laylaopen.domain.util.PromptBuilder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "laylaopen_settings")

data class AppSettings(
    val llmModelPath: String = "",
    val sdModelPath: String = "",
    val embeddingModelPath: String = "",
    val embeddingVocabPath: String = "",
    val sttDir: String = "",
    val contextSize: Int = 4096,
    val threads: Int = 0,
    val maxTokens: Int = 320,
    val temperature: Float = 0.8f,
    val topP: Float = 0.95f,
    val topK: Int = 40,
    val minP: Float = 0.05f,
    val repeatPenalty: Float = 1.1f,
    val globalSystemPrompt: String = PromptBuilder.DEFAULT_GLOBAL_SYSTEM_PROMPT,
    val autoTts: Boolean = false,
    val memoryEnabled: Boolean = true,
    val memoryEvery: Int = 16,
    val sdSteps: Int = 20,
    val sdCfg: Float = 7f,
    val sdWidth: Int = 512,
    val sdHeight: Int = 512
)

class SettingsRepository(context: Context) {

    private val dataStore = context.applicationContext.settingsDataStore

    val settings: Flow<AppSettings> = dataStore.data
        .catch { e -> if (e is IOException) emit(androidx.datastore.preferences.core.emptyPreferences()) else throw e }
        .map { p ->
            AppSettings(
                llmModelPath = p[Keys.LLM_MODEL_PATH] ?: "",
                sdModelPath = p[Keys.SD_MODEL_PATH] ?: "",
                embeddingModelPath = p[Keys.EMBEDDING_MODEL_PATH] ?: "",
                embeddingVocabPath = p[Keys.EMBEDDING_VOCAB_PATH] ?: "",
                sttDir = p[Keys.STT_DIR] ?: "",
                contextSize = p[Keys.CONTEXT_SIZE] ?: 4096,
                threads = p[Keys.THREADS] ?: 0,
                maxTokens = p[Keys.MAX_TOKENS] ?: 320,
                temperature = p[Keys.TEMPERATURE] ?: 0.8f,
                topP = p[Keys.TOP_P] ?: 0.95f,
                topK = p[Keys.TOP_K] ?: 40,
                minP = p[Keys.MIN_P] ?: 0.05f,
                repeatPenalty = p[Keys.REPEAT_PENALTY] ?: 1.1f,
                globalSystemPrompt = p[Keys.GLOBAL_SYSTEM_PROMPT] ?: PromptBuilder.DEFAULT_GLOBAL_SYSTEM_PROMPT,
                autoTts = p[Keys.AUTO_TTS] ?: false,
                memoryEnabled = p[Keys.MEMORY_ENABLED] ?: true,
                memoryEvery = p[Keys.MEMORY_EVERY] ?: 16,
                sdSteps = p[Keys.SD_STEPS] ?: 20,
                sdCfg = p[Keys.SD_CFG] ?: 7f,
                sdWidth = p[Keys.SD_WIDTH] ?: 512,
                sdHeight = p[Keys.SD_HEIGHT] ?: 512
            )
        }

    suspend fun setLlmModelPath(path: String) = put(Keys.LLM_MODEL_PATH, path)
    suspend fun setSdModelPath(path: String) = put(Keys.SD_MODEL_PATH, path)
    suspend fun setEmbedding(modelPath: String, vocabPath: String) {
        dataStore.edit {
            it[Keys.EMBEDDING_MODEL_PATH] = modelPath
            it[Keys.EMBEDDING_VOCAB_PATH] = vocabPath
        }
    }
    suspend fun setSttDir(path: String) = put(Keys.STT_DIR, path)
    suspend fun setContextSize(value: Int) = put(Keys.CONTEXT_SIZE, value)
    suspend fun setThreads(value: Int) = put(Keys.THREADS, value)
    suspend fun setMaxTokens(value: Int) = put(Keys.MAX_TOKENS, value)
    suspend fun setTemperature(value: Float) = put(Keys.TEMPERATURE, value)
    suspend fun setTopP(value: Float) = put(Keys.TOP_P, value)
    suspend fun setTopK(value: Int) = put(Keys.TOP_K, value)
    suspend fun setMinP(value: Float) = put(Keys.MIN_P, value)
    suspend fun setRepeatPenalty(value: Float) = put(Keys.REPEAT_PENALTY, value)
    suspend fun setGlobalSystemPrompt(value: String) = put(Keys.GLOBAL_SYSTEM_PROMPT, value)
    suspend fun setAutoTts(value: Boolean) = put(Keys.AUTO_TTS, value)
    suspend fun setMemoryEnabled(value: Boolean) = put(Keys.MEMORY_ENABLED, value)
    suspend fun setMemoryEvery(value: Int) = put(Keys.MEMORY_EVERY, value)
    suspend fun setSdSteps(value: Int) = put(Keys.SD_STEPS, value)
    suspend fun setSdCfg(value: Float) = put(Keys.SD_CFG, value)
    suspend fun setSdWidth(value: Int) = put(Keys.SD_WIDTH, value)
    suspend fun setSdHeight(value: Int) = put(Keys.SD_HEIGHT, value)

    private suspend fun <T> put(key: Preferences.Key<T>, value: T) {
        dataStore.edit { it[key] = value }
    }

    private object Keys {
        val LLM_MODEL_PATH = stringPreferencesKey("llm_model_path")
        val SD_MODEL_PATH = stringPreferencesKey("sd_model_path")
        val EMBEDDING_MODEL_PATH = stringPreferencesKey("embedding_model_path")
        val EMBEDDING_VOCAB_PATH = stringPreferencesKey("embedding_vocab_path")
        val STT_DIR = stringPreferencesKey("stt_dir")
        val CONTEXT_SIZE = intPreferencesKey("context_size")
        val THREADS = intPreferencesKey("threads")
        val MAX_TOKENS = intPreferencesKey("max_tokens")
        val TEMPERATURE = floatPreferencesKey("temperature")
        val TOP_P = floatPreferencesKey("top_p")
        val TOP_K = intPreferencesKey("top_k")
        val MIN_P = floatPreferencesKey("min_p")
        val REPEAT_PENALTY = floatPreferencesKey("repeat_penalty")
        val GLOBAL_SYSTEM_PROMPT = stringPreferencesKey("global_system_prompt")
        val AUTO_TTS = booleanPreferencesKey("auto_tts")
        val MEMORY_ENABLED = booleanPreferencesKey("memory_enabled")
        val MEMORY_EVERY = intPreferencesKey("memory_every")
        val SD_STEPS = intPreferencesKey("sd_steps")
        val SD_CFG = floatPreferencesKey("sd_cfg")
        val SD_WIDTH = intPreferencesKey("sd_width")
        val SD_HEIGHT = intPreferencesKey("sd_height")
    }
}
