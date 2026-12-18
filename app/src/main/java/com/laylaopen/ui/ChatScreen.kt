package com.laylaopen.ui

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import coil.compose.AsyncImage
import com.laylaopen.MainViewModel
import com.laylaopen.data.local.MemoryEntity
import com.laylaopen.data.local.MessageEntity
import com.laylaopen.domain.model.MessageRole
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(vm: MainViewModel, characterId: Long, navController: NavController) {
    val chat by vm.chat.collectAsStateWithLifecycle()
    val dictation by vm.dictation.collectAsStateWithLifecycle()
    val ttsSpeaking by vm.ttsSpeaking.collectAsStateWithLifecycle()
    val clipboard = LocalClipboardManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var input by rememberSaveable { mutableStateOf("") }
    var showMemories by remember { mutableStateOf(false) }
    var editingMessage by remember { mutableStateOf<MessageEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<MessageEntity?>(null) }

    LaunchedEffect(characterId) { vm.openChat(characterId) }
    DisposableEffect(characterId) {
        onDispose { vm.closeChat() }
    }
    LaunchedEffect(dictation) {
        val d = dictation
        if (d != null) {
            input = if (input.isBlank()) d else input.trimEnd() + " " + d
            vm.consumeDictation()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) vm.startRecording()
        else vm.showMessage("Microphone permission is required for speech-to-text")
    }

    val showStreaming = chat.isGenerating || chat.streamingText.isNotEmpty()
    val messageCount = chat.messages.size
    LaunchedEffect(messageCount, chat.streamingText.length, chat.isGenerating, chat.isGeneratingImage) {
        val total = messageCount + if (showStreaming) 1 else 0
        if (total > 0) listState.scrollToItem(total - 1)
    }

    fun onMicClick() {
        when {
            chat.isRecording -> vm.stopRecording()
            chat.isTranscribing -> Unit
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED -> vm.startRecording()
            else -> micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CharacterAvatar(avatarPath = chat.avatarPath, name = chat.characterName.ifBlank { "?" }, size = 34.dp)
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = chat.characterName.ifBlank { "Chat" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val status = when {
                                chat.modelLoading -> "Loading model..."
                                chat.isGenerating -> "Writing..."
                                chat.isGeneratingImage -> "Generating image..."
                                chat.isTranscribing -> "Transcribing..."
                                chat.isUpdatingMemory -> "Updating memory..."
                                chat.modelReady -> "On-device · ready"
                                else -> "Model not loaded"
                            }
                            Text(
                                text = status,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { showMemories = true }) {
                        BadgedBox(badge = {
                            if (chat.memoryCount > 0) {
                                Badge { Text(chat.memoryCount.toString()) }
                            }
                        }) {
                            Icon(Icons.Default.Memory, contentDescription = "Memories")
                        }
                    }
                    IconButton(
                        onClick = { vm.regenerateLast() },
                        enabled = !chat.isGenerating && !chat.isGeneratingImage && !chat.isTranscribing && messageCount > 0
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Regenerate last reply")
                    }
                    IconButton(
                        onClick = { vm.newChat() },
                        enabled = !chat.isGenerating && !chat.isGeneratingImage
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "New chat")
                    }
                }
            )
        },
        bottomBar = {
            Surface(tonalElevation = 3.dp, color = MaterialTheme.colorScheme.surface) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .imePadding()
                ) {
                    val error = chat.error
                    if (error != null) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.errorContainer)
                                .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = error,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { vm.clearChatError() }, modifier = Modifier.size(32.dp)) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Dismiss error",
                                    tint = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    if (chat.isGeneratingImage) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 6.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "Generating image... ${chat.imageProgress}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = { vm.stopImageGeneration() }) { Text("Cancel") }
                            }
                            LinearProgressIndicator(
                                progress = { (chat.imageProgress.coerceIn(0, 100)) / 100f },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = {
                                if (!chat.isGeneratingImage) {
                                    input = if (input.isBlank()) "/imagine " else input.trimEnd() + " /imagine "
                                }
                            },
                            enabled = !chat.isGeneratingImage
                        ) {
                            Icon(Icons.Default.Image, contentDescription = "Generate image prompt")
                        }
                        IconButton(
                            onClick = { onMicClick() },
                            enabled = !chat.isTranscribing && !chat.isGeneratingImage
                        ) {
                            when {
                                chat.isTranscribing -> CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    strokeWidth = 2.dp
                                )
                                chat.isRecording -> Icon(
                                    Icons.Default.Stop,
                                    contentDescription = "Stop recording",
                                    tint = MaterialTheme.colorScheme.error
                                )
                                else -> Icon(Icons.Default.Mic, contentDescription = "Dictate")
                            }
                        }
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it },
                            modifier = Modifier.weight(1f),
                            placeholder = {
                                Text(if (chat.isRecording) "Listening..." else "Message ${chat.characterName.ifBlank { "" }}...")
                            },
                            maxLines = 5,
                            shape = RoundedCornerShape(22.dp)
                        )
                        Spacer(Modifier.width(4.dp))
                        if (chat.isGenerating) {
                            IconButton(onClick = { vm.stopGeneration() }) {
                                Icon(Icons.Default.Stop, contentDescription = "Stop generating")
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    val text = input
                                    if (text.isNotBlank() && !chat.isGeneratingImage) {
                                        input = ""
                                        vm.sendMessage(text)
                                    }
                                },
                                enabled = input.isNotBlank() && !chat.isGeneratingImage
                            ) {
                                Icon(Icons.Default.Send, contentDescription = "Send")
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (messageCount == 0 && !showStreaming && !chat.isGeneratingImage) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 64.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (chat.modelLoading) "Waking up ${chat.characterName}..." else "Start the conversation with ${chat.characterName}.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            items(chat.messages, key = { it.id }) { message ->
                MessageBubble(
                    message = message,
                    characterName = chat.characterName,
                    avatarPath = chat.avatarPath,
                    onCopy = {
                        clipboard.setText(AnnotatedString(message.content))
                        vm.showMessage("Copied to clipboard")
                    },
                    onEdit = { editingMessage = message },
                    onDelete = { deleteTarget = message },
                    onSpeak = { vm.speakMessage(message.content) }
                )
            }

            if (showStreaming) {
                item(key = "streaming") {
                    StreamingBubble(
                        characterName = chat.characterName,
                        avatarPath = chat.avatarPath,
                        text = chat.streamingText,
                        loadingModel = chat.modelLoading && chat.streamingText.isEmpty()
                    )
                }
            }
        }
    }

    val editing = editingMessage
    if (editing != null) {
        var editText by remember(editing.id) { mutableStateOf(editing.content) }
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            title = { Text("Edit message") },
            text = {
                OutlinedTextField(
                    value = editText,
                    onValueChange = { editText = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp),
                    minLines = 4,
                    label = { Text("Message") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val target = editing
                    editingMessage = null
                    if (target.role == MessageRole.USER) {
                        vm.showMessage("Replies after this message will be regenerated")
                    }
                    scope.launch { vm.editMessage(target.id, editText) }
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingMessage = null }) { Text("Cancel") }
            }
        )
    }

    val deleting = deleteTarget
    if (deleting != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete message?") },
            text = { Text("This message will be removed from the conversation.") },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    scope.launch { vm.deleteMessage(deleting.id) }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }

    if (showMemories) {
        val memories by remember(characterId) { vm.memoriesFor(characterId) }
            .collectAsStateWithLifecycle(initialValue = emptyList<MemoryEntity>())
        AlertDialog(
            onDismissRequest = { showMemories = false },
            title = { Text("Long-term memories") },
            text = {
                Column(
                    modifier = Modifier
                        .heightIn(max = 380.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        OutlinedButton(
                            onClick = { vm.summarizeNow() },
                            enabled = !chat.isUpdatingMemory && !chat.isGenerating
                        ) {
                            if (chat.isUpdatingMemory) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Summarizing...")
                            } else {
                                Text("Summarize now")
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (memories.isEmpty()) {
                        Text(
                            "No memories yet. Once a few messages accumulate (or you tap Summarize now), " +
                                "key facts about you and your story are stored here and recalled automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    memories.forEach { memory ->
                        Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                            Row(verticalAlignment = Alignment.Top) {
                                Text(
                                    text = memory.summary,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.weight(1f)
                                )
                                MiniIconButton(Icons.Default.Delete, "Delete memory") { vm.deleteMemory(memory.id) }
                            }
                            Spacer(
                                Modifier
                                    .fillMaxWidth()
                                    .height(1.dp)
                                    .background(MaterialTheme.colorScheme.outlineVariant)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { vm.clearMemories(characterId) },
                    enabled = memories.isNotEmpty()
                ) { Text("Clear all") }
            },
            dismissButton = {
                TextButton(onClick = { showMemories = false }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun MessageBubble(
    message: MessageEntity,
    characterName: String,
    avatarPath: String?,
    onCopy: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onSpeak: () -> Unit
) {
    val isUser = message.role == MessageRole.USER
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.Top
        ) {
            if (!isUser) {
                CharacterAvatar(avatarPath = avatarPath, name = characterName.ifBlank { "?" }, size = 30.dp)
                Spacer(Modifier.width(8.dp))
            }
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clip(
                        RoundedCornerShape(
                            topStart = 16.dp,
                            topEnd = 16.dp,
                            bottomStart = if (isUser) 16.dp else 4.dp,
                            bottomEnd = if (isUser) 4.dp else 16.dp
                        )
                    )
                    .background(
                        if (isUser) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                    .padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                val imagePath = message.imagePath
                if (imagePath != null) {
                    AsyncImage(
                        model = File(imagePath),
                        contentDescription = "Shared image",
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                    )
                    if (message.content.isNotBlank()) Spacer(Modifier.height(6.dp))
                }
                if (message.content.isNotBlank()) {
                    SelectionContainer {
                        Text(
                            text = message.content,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (isUser) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface,
                            fontStyle = if (message.isGreeting) FontStyle.Italic else FontStyle.Normal
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 1.dp),
            horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (!isUser) Spacer(Modifier.width(38.dp))
            MiniIconButton(Icons.Default.ContentCopy, "Copy message", onCopy)
            if (!isUser) MiniIconButton(Icons.Default.VolumeUp, "Read aloud", onSpeak)
            if (isUser) MiniIconButton(Icons.Default.Edit, "Edit message", onEdit)
            MiniIconButton(Icons.Default.Delete, "Delete message", onDelete)
        }
    }
}

@Composable
private fun StreamingBubble(
    characterName: String,
    avatarPath: String?,
    text: String,
    loadingModel: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.Top
    ) {
        CharacterAvatar(avatarPath = avatarPath, name = characterName.ifBlank { "?" }, size = 30.dp)
        Spacer(Modifier.width(8.dp))
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp, bottomStart = 4.dp, bottomEnd = 16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            if (text.isEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (loadingModel) "Loading model..." else "$characterName is thinking...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                SelectionContainer {
                    Text(text = text, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun MiniIconButton(icon: ImageVector, description: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(30.dp)) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            modifier = Modifier.size(17.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
