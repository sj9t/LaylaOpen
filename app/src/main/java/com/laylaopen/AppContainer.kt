package com.laylaopen

import android.content.Context
import com.laylaopen.data.ai.AndroidTtsEngine
import com.laylaopen.data.ai.AudioRecorder
import com.laylaopen.data.ai.EmbeddingEngine
import com.laylaopen.data.ai.LlamaEngine
import com.laylaopen.data.ai.SherpaSttEngine
import com.laylaopen.data.local.AppDatabase
import com.laylaopen.data.repository.CharacterRepository
import com.laylaopen.data.repository.ImageGenerator
import com.laylaopen.data.repository.ImageStore
import com.laylaopen.data.repository.MemoryRepository
import com.laylaopen.data.repository.ModelRepository
import com.laylaopen.data.repository.SettingsRepository

/** Manual dependency container shared by the whole app. */
class AppContainer(context: Context) {

    val appContext: Context = context.applicationContext

    val database: AppDatabase = AppDatabase.create(appContext)
    val settingsRepository = SettingsRepository(appContext)
    val imageStore = ImageStore(appContext)

    val characterRepository = CharacterRepository(
        context = appContext,
        database = database,
        characterDao = database.characterDao(),
        sessionDao = database.sessionDao(),
        messageDao = database.messageDao(),
        memoryDao = database.memoryDao(),
        personaDao = database.personaDao(),
        imageStore = imageStore
    )

    val modelRepository = ModelRepository(appContext, settingsRepository)
    val llamaEngine = LlamaEngine(appContext)
    val embeddingEngine = EmbeddingEngine(appContext)
    val memoryRepository = MemoryRepository(database.memoryDao(), embeddingEngine)

    val sttEngine = SherpaSttEngine()
    val audioRecorder = AudioRecorder()
    val ttsEngine = AndroidTtsEngine(appContext)

    val imageGenerator = ImageGenerator(settingsRepository, imageStore)
}
