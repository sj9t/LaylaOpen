package com.laylaopen

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.laylaopen.data.ai.AudioRecorder
import com.laylaopen.data.ai.EngineStatus
import com.laylaopen.data.ai.PromptTurn
import com.laylaopen.data.local.MemoryEntity
import com.laylaopen.data.local.MessageEntity
import com.laylaopen.data.local.PersonaEntity
import com.laylaopen.data.repository.AppSettings
import com.laylaopen.data.repository.ImportOutcome
import com.laylaopen.data.repository.ModelInstallState
import com.laylaopen.data.repository.DownloadProgressState
import com.laylaopen.domain.model.CatalogModel
import com.laylaopen.domain.model.CharacterCardV2
import com.laylaopen.domain.model.CharacterData
import com.laylaopen.domain.model.GenerationParams
import com.laylaopen.domain.model.MessageRole
import com.laylaopen.domain.model.ModelCatalog
import com.laylaopen.domain.model.ModelKind
import com.laylaopen.domain.util.PromptBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChatUiState(
    val characterId: Long = 0,
    val characterName: String = "",
    val avatarPath: String? = null,
    val sessionId: Long? = null,
    val messages: List<MessageEntity> = emptyList(),
    val streamingText: String = "",
    val isGenerating: Boolean = false,
    val isRecording: Boolean = false,
    val isTranscribing: Boolean = false,
    val isGeneratingImage: Boolean = false,
    val imageProgress: Int = 0,
    val isUpdatingMemory: Boolean = false,
    val error: String? = null,
    val memoryCount: Int = 0,
    val voiceEnabled: Boolean = true,
    val imageGenEnabled: Boolean = false,
    val modelReady: Boolean = false,
    val modelLoading: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val container: AppContainer = (application as? LaylaApp)?.container ?: AppContainer(application)
    private val db = container.database
    private val repo = container.characterRepository
    private val settingsRepo = container.settingsRepository
    private val engine = container.llamaEngine

    val settings: StateFlow<AppSettings> = settingsRepo.settings
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    val characters = repo.observeCharacters()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val personas: StateFlow<List<PersonaEntity>> = db.personaDao().observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val modelStates: StateFlow<List<ModelInstallState>> = container.modelRepository.installStates
    val downloadProgress: StateFlow<DownloadProgressState> = container.modelRepository.progress
    val ttsSpeaking: StateFlow<Boolean> = container.ttsEngine.isSpeaking
    val ttsReady: StateFlow<Boolean> = container.ttsEngine.isReady

    private val _snackbar = MutableStateFlow<String?>(null)
    val snackbar: StateFlow<String?> = _snackbar.asStateFlow()

    private val _dictation = MutableStateFlow<String?>(null)
    val dictation: StateFlow<String?> = _dictation.asStateFlow()

    private val _importBusy = MutableStateFlow(false)
    val importBusy: StateFlow<Boolean> = _importBusy.asStateFlow()

    private val _chat = MutableStateFlow(ChatUiState())
    val chat: StateFlow<ChatUiState> = _chat.asStateFlow()

    private var chatSetupJob: Job? = null
    private var messagesJob: Job? = null
    private var memoryListJob: Job? = null
    private var generationJob: Job? = null
    private var imageJob: Job? = null
    private var downloadJob: Job? = null
    private var localImportJob: Job? = null
    private var memoryUpdateJob: Job? = null
    private var imageRequestInFlight = java.util.concurrent.atomic.AtomicBoolean(false)

    /** Launches app work with a last-resort handler so an unexpected error never kills the process. */
    private fun launchSafe(block: suspend CoroutineScope.() -> Unit): Job =
        viewModelScope.launch {
            try {
                block()
            } catch (c: CancellationException) {
                throw c
            } catch (t: Exception) {
                _snackbar.value = "Error: ${t.message ?: "unexpected error"}"
            }
        }

    init {
        launchSafe {
            repo.seedIfNeeded()
            container.modelRepository.refresh()
        }
    }

    // ------------------------------------------------------------------ messaging helpers

    fun showMessage(message: String) {
        _snackbar.value = message
    }

    fun clearMessage() {
        _snackbar.value = null
    }

    fun consumeDictation() {
        _dictation.value = null
    }

    // ------------------------------------------------------------------ characters

    suspend fun saveCharacter(
        id: Long?,
        card: CharacterCardV2,
        avatarPath: String?,
        voiceEnabled: Boolean,
        imageGenEnabled: Boolean,
        imagePromptPrefix: String
    ): Long = repo.saveCharacter(id, card, avatarPath, voiceEnabled, imageGenEnabled, imagePromptPrefix)

    suspend fun importCharacter(uri: Uri): ImportOutcome = repo.importCardFromUri(uri)

    suspend fun exportCharacterJson(id: Long): ByteArray? =
        repo.getCharacter(id)?.let { repo.exportCardJson(it) }

    suspend fun exportCharacterPng(id: Long): ByteArray? =
        repo.getCharacter(id)?.let { repo.exportCardPng(it) }

    /** Exports the card currently being edited (including unsaved changes). */
    suspend fun exportCharacterCard(card: CharacterCardV2, avatarPath: String?, asPng: Boolean): ByteArray =
        if (asPng) repo.exportCardPng(card, avatarPath) else repo.exportCardJson(card)

    suspend fun deleteCharacter(id: Long) = repo.deleteCharacter(id)

    suspend fun importAvatar(uri: Uri): String? = repo.importAvatarFromUri(uri)

    suspend fun getCharacterCard(id: Long): CharacterCardV2? =
        repo.getCharacter(id)?.let { repo.parseCard(it) }

    // ------------------------------------------------------------------ personas

    suspend fun savePersona(
        id: Long?,
        name: String,
        description: String,
        avatarPath: String?,
        isDefault: Boolean
    ) {
        val dao = db.personaDao()
        val existing = if (id != null) dao.getById(id) else null
        val all = dao.getAll()
        val keepDefault = existing?.isDefault == true || all.isEmpty()
        val finalDefault = isDefault || keepDefault
        if (finalDefault) dao.clearDefault()
        val cleanName = name.trim().ifBlank { "User" }
        if (existing != null) {
            dao.update(
                existing.copy(
                    name = cleanName,
                    description = description.trim(),
                    avatarPath = avatarPath,
                    isDefault = finalDefault
                )
            )
        } else {
            dao.insert(
                PersonaEntity(
                    name = cleanName,
                    description = description.trim(),
                    avatarPath = avatarPath,
                    isDefault = finalDefault
                )
            )
        }
    }

    suspend fun deletePersona(id: Long) {
        val dao = db.personaDao()
        val all = dao.getAll()
        if (all.size <= 1) return
        val wasDefault = all.firstOrNull { it.id == id }?.isDefault == true
        dao.deleteById(id)
        if (wasDefault) {
            dao.getAll().firstOrNull()?.let { dao.update(it.copy(isDefault = true)) }
        }
    }

    // ------------------------------------------------------------------ models

    fun refreshModels() {
        launchSafe { container.modelRepository.refresh() }
    }

    fun startDownload(modelId: String) {
        val model = ModelCatalog.models.firstOrNull { it.id == modelId } ?: return
        if (downloadJob?.isActive == true || localImportJob?.isActive == true) {
            _snackbar.value = "Another download is already running"
            return
        }
        downloadJob = launchSafe {
            try {
                container.modelRepository.download(model)
                onModelInstalled(model)
                _snackbar.value = "${model.name} installed"
            } catch (c: CancellationException) {
                _snackbar.value = "Download cancelled — partial file kept for resume"
            } catch (t: Throwable) {
                _snackbar.value = "Download failed: ${t.message ?: "unknown error"}"
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
    }

    fun importedModels() = container.modelRepository.importedModels()

    fun deleteImportedModel(path: String) {
        if (downloadJob?.isActive == true || localImportJob?.isActive == true) {
            _snackbar.value = "Wait for the current download/import to finish"
            return
        }
        launchSafe {
            container.modelRepository.deleteImported(path)
            container.modelRepository.refresh()
            _snackbar.value = "Imported model deleted"
        }
    }

    fun deleteModel(modelId: String) {
        val model = ModelCatalog.models.firstOrNull { it.id == modelId } ?: return
        if (downloadJob?.isActive == true || localImportJob?.isActive == true) {
            _snackbar.value = "Wait for the current download/import to finish or cancel it first"
            return
        }
        launchSafe {
            try {
                container.modelRepository.delete(model)
                onModelInstalled(model)
                _snackbar.value = "${model.name} deleted"
            } catch (t: Throwable) {
                _snackbar.value = "Delete failed: ${t.message ?: "unknown error"}"
            }
        }
    }

    fun importLocalModel(uri: Uri, kind: ModelKind) {
        if (downloadJob?.isActive == true || localImportJob?.isActive == true) {
            _snackbar.value = "Another download is already running"
            return
        }
        localImportJob = launchSafe {
            _importBusy.value = true
            try {
                container.modelRepository.importLocal(uri, kind) { _, _ -> }
                when (kind) {
                    ModelKind.LLM -> {
                        container.llamaEngine.unload()
                        _chat.update { it.copy(modelReady = false) }
                    }
                    ModelKind.SD -> container.imageGenerator.reset()
                    ModelKind.EMBEDDING -> container.embeddingEngine.release()
                    ModelKind.STT -> container.sttEngine.release()
                }
                container.modelRepository.refresh()
                _snackbar.value = "Model imported"
            } catch (c: CancellationException) {
                _snackbar.value = "Import cancelled"
            } catch (t: Throwable) {
                _snackbar.value = "Import failed: ${t.message ?: "unknown error"}"
            } finally {
                _importBusy.value = false
            }
        }
    }

    private fun onModelInstalled(model: CatalogModel) {
        when (model.kind) {
            ModelKind.LLM -> launchSafe {
                container.llamaEngine.unload()
                _chat.update { it.copy(modelReady = false) }
            }
            ModelKind.SD -> container.imageGenerator.reset()
            ModelKind.EMBEDDING -> launchSafe { container.embeddingEngine.release() }
            ModelKind.STT -> container.sttEngine.release()
        }
    }

    // ------------------------------------------------------------------ settings

    suspend fun setTemperature(value: Float) = settingsRepo.setTemperature(value)
    suspend fun setTopP(value: Float) = settingsRepo.setTopP(value)
    suspend fun setTopK(value: Int) = settingsRepo.setTopK(value)
    suspend fun setMinP(value: Float) = settingsRepo.setMinP(value)
    suspend fun setRepeatPenalty(value: Float) = settingsRepo.setRepeatPenalty(value)
    suspend fun setMaxTokens(value: Int) = settingsRepo.setMaxTokens(value)
    suspend fun setContextSize(value: Int) = settingsRepo.setContextSize(value)
    suspend fun setThreads(value: Int) = settingsRepo.setThreads(value)
    suspend fun setGlobalSystemPrompt(value: String) = settingsRepo.setGlobalSystemPrompt(value)
    suspend fun setAutoTts(value: Boolean) = settingsRepo.setAutoTts(value)
    suspend fun setMemoryEnabled(value: Boolean) = settingsRepo.setMemoryEnabled(value)
    suspend fun setMemoryEvery(value: Int) = settingsRepo.setMemoryEvery(value)
    suspend fun setSdSteps(value: Int) = settingsRepo.setSdSteps(value)
    suspend fun setSdCfg(value: Float) = settingsRepo.setSdCfg(value)
    suspend fun setSdWidth(value: Int) = settingsRepo.setSdWidth(value)
    suspend fun setSdHeight(value: Int) = settingsRepo.setSdHeight(value)

    // ------------------------------------------------------------------ chat lifecycle

    fun openChat(characterId: Long) {
        if (_chat.value.characterId == characterId && _chat.value.sessionId != null) return
        stopChatJobs()
        _chat.value = ChatUiState(characterId = characterId)
        chatSetupJob = launchSafe {
            val character = repo.getCharacter(characterId) ?: run {
                _chat.update { it.copy(error = "Character not found") }
                return@launchSafe
            }
            val persona = repo.ensureDefaultPersona()
            val sessionId = repo.ensureSession(character, persona.name)
            _chat.update {
                it.copy(
                    characterName = character.name,
                    avatarPath = character.avatarPath,
                    sessionId = sessionId,
                    voiceEnabled = character.voiceEnabled,
                    imageGenEnabled = character.imageGenEnabled,
                    memoryCount = 0,
                    error = null
                )
            }
            observeSession(sessionId)
            observeMemoryCount(characterId)
            preloadModel(characterId)
        }
    }

    fun closeChat(characterId: Long? = null) {
        if (characterId != null && characterId != _chat.value.characterId) return
        val state = _chat.value
        if (state.isGenerating) engine.cancel()
        if (state.isGeneratingImage) container.imageGenerator.cancel()
        if (state.isRecording) container.audioRecorder.cancel()
        container.ttsEngine.stop()
        stopChatJobs()
        _chat.value = ChatUiState()
    }

    private fun stopChatJobs() {
        chatSetupJob?.cancel()
        messagesJob?.cancel()
        memoryListJob?.cancel()
        generationJob?.cancel()
        memoryUpdateJob?.cancel()
        imageJob?.cancel()
    }

    private fun observeSession(sessionId: Long) {
        messagesJob?.cancel()
        messagesJob = launchSafe {
            db.messageDao().observeForSession(sessionId).collect { list ->
                _chat.update { if (it.sessionId == sessionId) it.copy(messages = list) else it }
            }
        }
    }

    private fun observeMemoryCount(characterId: Long) {
        memoryListJob?.cancel()
        memoryListJob = launchSafe {
            db.memoryDao().observeForCharacter(characterId).collect { list ->
                _chat.update { if (it.characterId == characterId) it.copy(memoryCount = list.size) else it }
            }
        }
    }

    private suspend fun preloadModel(characterId: Long) {
        val s = settingsRepo.settings.first()
        if (s.llmModelPath.isBlank()) {
            _chat.update { if (it.characterId == characterId) it.copy(modelReady = false) else it }
            return
        }
        _chat.update { if (it.characterId == characterId) it.copy(modelLoading = true) else it }
        val error = engine.ensureModel(s.llmModelPath, s.contextSize, s.threads)
        _chat.update {
            if (it.characterId != characterId) it
            else it.copy(modelLoading = false, modelReady = error == null)
        }
    }

    fun newChat() {
        val c = _chat.value
        val characterId = c.characterId
        if (characterId == 0L) return
        if (c.isGenerating) engine.cancel()
        if (c.isGeneratingImage) container.imageGenerator.cancel()
        if (c.isRecording) container.audioRecorder.cancel()
        messagesJob?.cancel()
        memoryListJob?.cancel()
        launchSafe {
            val character = repo.getCharacter(characterId) ?: return@launchSafe
            val persona = repo.ensureDefaultPersona()
            val sessionId = repo.createSession(character, persona.name)
            _chat.value = ChatUiState(
                characterId = characterId,
                characterName = character.name,
                avatarPath = character.avatarPath,
                sessionId = sessionId,
                voiceEnabled = character.voiceEnabled,
                imageGenEnabled = character.imageGenEnabled,
                modelReady = engine.status.value is EngineStatus.Ready
            )
            observeSession(sessionId)
            observeMemoryCount(characterId)
        }
    }

    // ------------------------------------------------------------------ chat actions

    fun sendMessage(rawText: String) {
        val current = _chat.value
        val sessionId = current.sessionId ?: return
        val text = rawText.trim()
        if (text.isEmpty() || current.isGenerating || current.isGeneratingImage) return

        if (text.startsWith("/imagine", ignoreCase = true) &&
            (text.length == 8 || text[8].isWhitespace())
        ) {
            val prompt = text.substring(8).trim()
            if (prompt.isEmpty()) {
                _snackbar.value = "Usage: /imagine a description of the image"
                return
            }
            submitImagine(sessionId, current.characterId, prompt)
            return
        }

        memoryUpdateJob?.cancel()
        _chat.update { it.copy(isGenerating = true, streamingText = "", error = null, modelLoading = true) }
        generationJob = launchSafe {
            try {
                db.messageDao().insert(
                    MessageEntity(sessionId = sessionId, role = MessageRole.USER, content = text)
                )
                repo.touchSession(sessionId)
                runAssistantReply(sessionId, current.characterId)
            } catch (c: CancellationException) {
                _chat.update { if (it.sessionId == sessionId) it.copy(isGenerating = false, modelLoading = false) else it }
                throw c
            } catch (t: Throwable) {
                _chat.update {
                    if (it.sessionId == sessionId) it.copy(
                        isGenerating = false,
                        modelLoading = false,
                        error = t.message ?: "Failed to send message"
                    ) else it
                }
            }
        }
    }

    fun stopGeneration() {
        engine.cancel()
    }

    fun clearChatError() {
        _chat.update { it.copy(error = null) }
    }

    fun regenerateLast() {
        val c = _chat.value
        val sessionId = c.sessionId ?: return
        if (c.isGenerating || c.isGeneratingImage || c.isTranscribing) return
        memoryUpdateJob?.cancel()
        _chat.update { it.copy(isGenerating = true, streamingText = "", error = null, modelLoading = true) }
        generationJob = launchSafe {
            try {
                val messages = db.messageDao().getForSession(sessionId)
                val lastUser = messages.lastOrNull { it.role == MessageRole.USER } ?: run {
                    _chat.update {
                        if (it.sessionId == sessionId) it.copy(isGenerating = false, modelLoading = false, error = "Send a message first.") else it
                    }
                    return@launchSafe
                }
                db.messageDao().deleteAfter(sessionId, lastUser.id)
                runAssistantReply(sessionId, c.characterId)
            } catch (ce: CancellationException) {
                _chat.update { if (it.sessionId == sessionId) it.copy(isGenerating = false, modelLoading = false) else it }
                throw ce
            } catch (t: Throwable) {
                _chat.update {
                    if (it.sessionId == sessionId) it.copy(
                        isGenerating = false,
                        modelLoading = false,
                        error = t.message ?: "Could not regenerate"
                    ) else it
                }
            }
        }
    }

    private fun launchReply(sessionId: Long, characterId: Long) {
        _chat.update { it.copy(isGenerating = true, streamingText = "", error = null, modelLoading = true) }
        generationJob = launchSafe {
            try {
                runAssistantReply(sessionId, characterId)
            } catch (ce: CancellationException) {
                _chat.update { if (it.sessionId == sessionId) it.copy(isGenerating = false, modelLoading = false) else it }
                throw ce
            } catch (t: Throwable) {
                _chat.update {
                    if (it.sessionId == sessionId) it.copy(
                        isGenerating = false,
                        modelLoading = false,
                        error = t.message ?: "Generation failed"
                    ) else it
                }
            }
        }
    }

    private suspend fun runAssistantReply(sessionId: Long, characterId: Long) {
        fun update(transform: (ChatUiState) -> ChatUiState) {
            _chat.update { if (it.sessionId == sessionId) transform(it) else it }
        }

        val s = settingsRepo.settings.first()
        if (s.llmModelPath.isBlank()) {
            update { it.copy(isGenerating = false, modelLoading = false, error = "No language model selected. Go to Models to download one.") }
            return
        }
        update { it.copy(modelLoading = true) }
        val loadErr = engine.ensureModel(s.llmModelPath, s.contextSize, s.threads)
        update { it.copy(modelLoading = false, modelReady = loadErr == null) }
        if (loadErr != null) {
            update { it.copy(isGenerating = false, error = loadErr) }
            return
        }

        val character = repo.getCharacter(characterId) ?: run {
            update { it.copy(isGenerating = false, error = "Character not found") }
            return
        }
        val persona = repo.ensureDefaultPersona()
        val allMessages = db.messageDao().getForSession(sessionId)
        val lastUserText = allMessages.lastOrNull { it.role == MessageRole.USER }?.content.orEmpty()
        val memories = if (s.memoryEnabled) {
            runCatching {
                container.memoryRepository.retrieveRelevant(characterId, lastUserText, s)
            }.getOrDefault(emptyList())
        } else emptyList()

        val card = repo.parseCard(character).data
        val ctx = PromptBuilder.Context(
            card = card,
            characterName = character.name,
            userName = persona.name,
            userDescription = persona.description,
            globalSystemPrompt = s.globalSystemPrompt,
            memories = memories
        )
        val entries = allMessages.map { m ->
            PromptBuilder.HistoryEntry(
                role = if (m.role == MessageRole.USER) MessageRole.USER else MessageRole.ASSISTANT,
                content = if (m.imagePath != null && m.content.isBlank()) "[Image shared]" else m.content
            )
        }
        val trimmed = trimHistory(ctx, entries, s)
        val promptTurns = PromptBuilder.buildMessages(ctx, trimmed)
            .map { PromptTurn(it.role, it.content) }
        val params = GenerationParams(
            maxTokens = s.maxTokens,
            temperature = s.temperature,
            topP = s.topP,
            topK = s.topK,
            minP = s.minP,
            repeatPenalty = s.repeatPenalty,
            seed = -1
        )

        update { it.copy(streamingText = "") }
        val result = engine.generate(promptTurns, params) { delta ->
            update { it.copy(streamingText = it.streamingText + delta) }
        }
        val finalText = result.trim()
        if (finalText.isEmpty()) {
            update { it.copy(isGenerating = false, modelLoading = false, streamingText = "", error = "The model returned an empty response.") }
            return
        }
        db.messageDao().insert(
            MessageEntity(sessionId = sessionId, role = MessageRole.ASSISTANT, content = finalText)
        )
        repo.touchSession(sessionId)
        update { it.copy(isGenerating = false, modelLoading = false, streamingText = "") }

        if (character.voiceEnabled && _chat.value.sessionId == sessionId) {
            if (s.autoTts) container.ttsEngine.speak(finalText)
        }
        if (s.memoryEnabled && _chat.value.sessionId == sessionId) {
            launchMemoryUpdate(characterId, sessionId, s)
        }
    }

    /** Keeps the newest history entries that fit into the context window (rough char budget). */
    private fun trimHistory(
        ctx: PromptBuilder.Context,
        entries: List<PromptBuilder.HistoryEntry>,
        s: AppSettings
    ): List<PromptBuilder.HistoryEntry> {
        val budgetChars = ((s.contextSize - s.maxTokens - 256).coerceAtLeast(512)) * 3
        val systemChars = PromptBuilder.buildSystemPrompt(ctx).length + 500

        // The opening greeting is folded into the system prompt by PromptBuilder; reserve room
        // for it first so trimming never mistakes it for an orphaned assistant reply.
        val greeting = entries.firstOrNull()?.takeIf { it.role == MessageRole.ASSISTANT }
        val rest = if (greeting != null) entries.drop(1) else entries
        var available = (budgetChars - systemChars).coerceAtLeast(800)
        if (greeting != null) available -= (greeting.content.length + 24)

        val kept = ArrayDeque<PromptBuilder.HistoryEntry>()
        for (entry in rest.asReversed()) {
            val cost = entry.content.length + 24
            if (kept.isNotEmpty() && cost > available) break
            kept.addFirst(entry)
            available -= cost
        }
        // A conversation slice should begin with a user turn; drop orphaned assistant replies.
        while (kept.size > 1 && kept.first().role != MessageRole.USER) {
            kept.removeFirst()
        }
        if (kept.size == 1 && kept.first().role != MessageRole.USER) {
            kept.clear()
        }
        val result = ArrayList<PromptBuilder.HistoryEntry>(kept.size + 1)
        if (greeting != null) result += greeting
        result += kept
        return result
    }

    private fun launchMemoryUpdate(characterId: Long, sessionId: Long, s: AppSettings) {
        memoryUpdateJob?.cancel()
        memoryUpdateJob = launchSafe {
            try {
                val character = repo.getCharacter(characterId) ?: return@launchSafe
                val all = db.messageDao().getForSession(sessionId)
                val existing = container.memoryRepository.getMemories(characterId)
                val lastCovered = existing.maxOfOrNull { it.coveredUpToTimestamp } ?: 0L
                val pending = all.filter { it.timestamp > lastCovered && it.content.isNotBlank() }
                if (pending.size < s.memoryEvery.coerceAtLeast(2)) return@launchSafe
                if (_chat.value.sessionId == sessionId) _chat.update { it.copy(isUpdatingMemory = true) }
                val saved = container.memoryRepository.summarizeAndStore(
                    characterId = character.id,
                    sessionId = sessionId,
                    history = pending,
                    existingMemories = existing,
                    engine = engine,
                    settings = s
                )
                if (saved != null && _chat.value.sessionId == sessionId) {
                    _snackbar.value = "Long-term memory updated"
                }
            } catch (_: Throwable) {
                // Memory updates are best-effort and must never disrupt chatting.
            } finally {
                if (_chat.value.sessionId == sessionId) _chat.update { it.copy(isUpdatingMemory = false) }
            }
        }
    }

    fun summarizeNow() {
        val c = _chat.value
        val sessionId = c.sessionId ?: return
        val characterId = c.characterId
        if (c.isUpdatingMemory || c.isGenerating) return
        launchSafe {
            _chat.update { if (it.sessionId == sessionId) it.copy(isUpdatingMemory = true) else it }
            try {
                val s = settingsRepo.settings.first()
                if (s.llmModelPath.isBlank()) {
                    _snackbar.value = "No language model selected"
                    return@launchSafe
                }
                val loadErr = engine.ensureModel(s.llmModelPath, s.contextSize, s.threads)
                if (loadErr != null) {
                    _snackbar.value = loadErr
                    return@launchSafe
                }
                val all = db.messageDao().getForSession(sessionId)
                if (all.size < 2) {
                    _snackbar.value = "Chat a little more before creating a memory"
                    return@launchSafe
                }
                val existing = container.memoryRepository.getMemories(characterId)
                val saved = container.memoryRepository.summarizeAndStore(
                    characterId = characterId,
                    sessionId = sessionId,
                    history = all.takeLast(24),
                    existingMemories = existing,
                    engine = engine,
                    settings = s
                )
                _snackbar.value = if (saved != null) "Memory saved" else "Could not create a memory right now"
            } catch (t: Throwable) {
                _snackbar.value = "Memory update failed: ${t.message ?: "error"}"
            } finally {
                _chat.update { if (it.sessionId == sessionId) it.copy(isUpdatingMemory = false) else it }
            }
        }
    }

    fun memoriesFor(characterId: Long): Flow<List<MemoryEntity>> =
        container.memoryRepository.observeMemories(characterId)

    fun deleteMemory(id: Long) {
        launchSafe { container.memoryRepository.deleteMemory(id) }
    }

    fun clearMemories(characterId: Long) {
        launchSafe {
            container.memoryRepository.clearMemories(characterId)
            _snackbar.value = "Memories cleared"
        }
    }

    suspend fun editMessage(messageId: Long, newText: String) {
        val c = _chat.value
        val sessionId = c.sessionId ?: return
        if (c.isGenerating) {
            _snackbar.value = "Wait for the current reply to finish"
            return
        }
        val message = db.messageDao().getById(messageId) ?: return
        if (message.sessionId != sessionId) return
        val trimmed = newText.trim()
        if (trimmed.isEmpty()) {
            _snackbar.value = "Message cannot be empty"
            return
        }
        db.messageDao().update(message.copy(content = trimmed))
        if (message.role == MessageRole.USER) {
            if (_chat.value.isGenerating) return
            db.messageDao().deleteAfter(sessionId, messageId)
            launchReply(sessionId, c.characterId)
        }
    }

    suspend fun deleteMessage(messageId: Long) {
        val c = _chat.value
        val sessionId = c.sessionId ?: return
        if (c.isGenerating) {
            _snackbar.value = "Wait for the current reply to finish"
            return
        }
        val message = db.messageDao().getById(messageId) ?: return
        if (message.sessionId != sessionId) return
        db.messageDao().deleteById(messageId)
    }

    // ------------------------------------------------------------------ speech

    fun speakMessage(text: String) {
        container.ttsEngine.speak(text)
    }

    fun stopSpeaking() {
        container.ttsEngine.stop()
    }

    fun startRecording() {
        val c = _chat.value
        if (c.isRecording || c.isTranscribing) return
        if (settings.value.sttDir.isBlank()) {
            _snackbar.value = "Speech recognition model not installed. Download Whisper tiny.en in the Models tab."
            return
        }
        if (!container.audioRecorder.start()) {
            _snackbar.value = container.audioRecorder.lastError ?: "Unable to open microphone"
            return
        }
        _chat.update { it.copy(isRecording = true) }
    }

    fun stopRecording() {
        val c = _chat.value
        if (!c.isRecording) return
        _chat.update { it.copy(isRecording = false, isTranscribing = true) }
        launchSafe {
            try {
                val samples = withContext(Dispatchers.Default) { container.audioRecorder.stop() }
                if (samples.size < 1600) {
                    _snackbar.value = "Recording too short"
                    return@launchSafe
                }
                val s = settingsRepo.settings.first()
                if (s.sttDir.isBlank()) {
                    _snackbar.value = "Speech recognition model not installed"
                    return@launchSafe
                }
                val text = container.sttEngine.transcribe(samples, AudioRecorder.SAMPLE_RATE, s.sttDir)
                if (text.isBlank()) _snackbar.value = "Couldn't make out any speech"
                else _dictation.value = text
            } catch (t: Throwable) {
                _snackbar.value = "Transcription failed: ${t.message ?: "error"}"
            } finally {
                _chat.update { it.copy(isTranscribing = false) }
            }
        }
    }

    // ------------------------------------------------------------------ image generation

    private fun submitImagine(sessionId: Long, characterId: Long, prompt: String) {
        if (!imageRequestInFlight.compareAndSet(false, true)) {
            _snackbar.value = "An image is already being generated"
            return
        }
        _chat.update {
            if (it.sessionId == sessionId) it.copy(isGeneratingImage = true, imageProgress = 0, error = null) else it
        }
        imageJob = launchSafe {
            try {
                val s = settingsRepo.settings.first()
                if (s.sdModelPath.isBlank()) {
                    _snackbar.value = "No image model installed. Download Stable Diffusion 1.5 in the Models tab."
                    return@launchSafe
                }
                val character = repo.getCharacter(characterId) ?: return@launchSafe
                val fullPrompt = if (character.imageGenEnabled && character.imagePromptPrefix.isNotBlank()) {
                    "${character.imagePromptPrefix.trim()}, $prompt"
                } else prompt
                db.messageDao().insert(
                    MessageEntity(sessionId = sessionId, role = MessageRole.USER, content = "/imagine $prompt")
                )
                repo.touchSession(sessionId)

                val poller = launch {
                    while (isActive) {
                        val p = container.imageGenerator.progress.value
                        _chat.update { if (it.sessionId == sessionId) it.copy(imageProgress = p) else it }
                        delay(250)
                    }
                }
                try {
                    val outPath = container.imageGenerator.generate(
                        prompt = fullPrompt,
                        negativePrompt = DEFAULT_NEGATIVE_PROMPT,
                        width = s.sdWidth,
                        height = s.sdHeight,
                        steps = s.sdSteps,
                        cfg = s.sdCfg,
                        seed = -1
                    )
                    db.messageDao().insert(
                        MessageEntity(
                            sessionId = sessionId,
                            role = MessageRole.ASSISTANT,
                            content = "*Generated image for: $prompt*",
                            imagePath = outPath
                        )
                    )
                    repo.touchSession(sessionId)
                } catch (t: Throwable) {
                    val message = t.message ?: "Image generation failed"
                    if (t is CancellationException || message.contains("cancel", ignoreCase = true)) {
                        _snackbar.value = "Image generation cancelled"
                    } else {
                        _chat.update {
                            if (it.sessionId == sessionId) it.copy(error = message) else it
                        }
                    }
                } finally {
                    poller.cancel()
                }
            } finally {
                imageRequestInFlight.set(false)
                _chat.update {
                    if (it.sessionId == sessionId) it.copy(isGeneratingImage = false, imageProgress = 0) else it
                }
            }
        }
    }

    fun stopImageGeneration() {
        container.imageGenerator.cancel()
    }

    override fun onCleared() {
        super.onCleared()
        runCatching { container.ttsEngine.shutdown() }
        container.sttEngine.release()
        container.audioRecorder.cancel()
        engine.cancel()
        container.imageGenerator.cancel()
        // Release native model memory off the main thread; the container itself is a process
        // singleton so subsequent ViewModels can safely reload whatever they need.
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Default +
            kotlinx.coroutines.SupervisorJob()).launch {
            runCatching { engine.unload() }
            runCatching { container.embeddingEngine.release() }
            runCatching { container.imageGenerator.unload() }
        }
    }

    companion object {
        const val DEFAULT_NEGATIVE_PROMPT =
            "lowres, blurry, bad anatomy, deformed, extra fingers, watermark, text, signature, jpeg artifacts"
    }
}
