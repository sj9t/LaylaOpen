package com.laylaopen.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.laylaopen.MainViewModel
import com.laylaopen.domain.model.CharacterCardV2
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CharacterEditScreen(vm: MainViewModel, characterId: Long, navController: NavController) {
    val isNew = characterId <= 0L
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var originalCard by remember { mutableStateOf<CharacterCardV2?>(null) }
    var loaded by remember { mutableStateOf(isNew) }

    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var personality by remember { mutableStateOf("") }
    var scenario by remember { mutableStateOf("") }
    var firstMes by remember { mutableStateOf("") }
    var mesExample by remember { mutableStateOf("") }
    var systemPrompt by remember { mutableStateOf("") }
    var postHistory by remember { mutableStateOf("") }
    var creatorNotes by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("") }
    var avatarPath by remember { mutableStateOf<String?>(null) }
    var voiceEnabled by remember { mutableStateOf(true) }
    var imageGenEnabled by remember { mutableStateOf(false) }
    var imagePromptPrefix by remember { mutableStateOf("") }

    LaunchedEffect(characterId) {
        if (!isNew) {
            val entity = vm.container.characterRepository.getCharacter(characterId)
            if (entity != null) {
                val card = vm.container.characterRepository.parseCard(entity)
                originalCard = card
                val d = card.data
                name = d.name
                description = d.description
                personality = d.personality
                scenario = d.scenario
                firstMes = d.firstMes
                mesExample = d.mesExample
                systemPrompt = d.systemPrompt
                postHistory = d.postHistoryInstructions
                creatorNotes = d.creatorNotes
                tags = d.tags.joinToString(", ")
                avatarPath = entity.avatarPath
                voiceEnabled = entity.voiceEnabled
                imageGenEnabled = entity.imageGenEnabled
                imagePromptPrefix = entity.imagePromptPrefix
            }
            loaded = true
        }
    }

    val avatarLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch { vm.importAvatar(uri)?.let { avatarPath = it } }
        }
    }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = runCatching { vm.exportCharacterCard(buildCard(), avatarPath, false) }
                bytes.onSuccess { data ->
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(data) }
                    }.onSuccess { vm.showMessage("Character card JSON exported") }
                        .onFailure { vm.showMessage("Export failed: ${it.message}") }
                }.onFailure { vm.showMessage("Export failed: ${it.message}") }
            }
        }
    }

    val exportPngLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/png")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val bytes = runCatching { vm.exportCharacterCard(buildCard(), avatarPath, true) }
                bytes.onSuccess { data ->
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(data) }
                    }.onSuccess { vm.showMessage("Character card PNG exported") }
                        .onFailure { vm.showMessage("Export failed: ${it.message}") }
                }.onFailure { vm.showMessage("Export failed: ${it.message}") }
            }
        }
    }

    fun buildCard(): CharacterCardV2 {
        val base = originalCard ?: CharacterCardV2()
        val tagList = tags.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        return base.copy(
            spec = "chara_card_v2",
            specVersion = "2.0",
            data = base.data.copy(
                name = name.trim().ifBlank { "Unnamed" },
                description = description.trim(),
                personality = personality.trim(),
                scenario = scenario.trim(),
                firstMes = firstMes.trim(),
                mesExample = mesExample.trim(),
                systemPrompt = systemPrompt.trim(),
                postHistoryInstructions = postHistory.trim(),
                creatorNotes = creatorNotes.trim(),
                tags = tagList
            )
        )
    }

    fun save() {
        if (!loaded) return
        if (name.isBlank()) {
            vm.showMessage("Please give the character a name")
            return
        }
        val card = buildCard()
        scope.launch {
            val result = runCatching {
                vm.saveCharacter(
                    id = if (isNew) null else characterId,
                    card = card,
                    avatarPath = avatarPath,
                    voiceEnabled = voiceEnabled,
                    imageGenEnabled = imageGenEnabled,
                    imagePromptPrefix = imagePromptPrefix.trim()
                )
            }
            if (result.isSuccess) {
                vm.showMessage("Character saved")
                navController.popBackStack()
            } else {
                vm.showMessage("Save failed: ${result.exceptionOrNull()?.message ?: "unknown error"}")
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (isNew) "New character" else "Edit character") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { save() }, enabled = loaded) {
                        Icon(Icons.Default.Check, contentDescription = "Save")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CharacterAvatar(avatarPath = avatarPath, name = name.ifBlank { "?" }, size = 72.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        OutlinedButton(onClick = { avatarLauncher.launch(arrayOf("image/*")) }) {
                            Text("Choose avatar")
                        }
                        if (avatarPath != null) {
                            TextButton(onClick = { avatarPath = null }) { Text("Remove avatar") }
                        }
                    }
                }
            }

            item {
                Text(
                    "Fields support {{char}}, {{user}}, {{time}}, {{date}} macros and are stored in TavernAI chara_card_v2 format.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            item { EditField("Name", name, { name = it }, singleLine = true) }
            item { EditField("Description", description, { description = it }, minLines = 3) }
            item { EditField("Personality", personality, { personality = it }, minLines = 2) }
            item { EditField("Scenario", scenario, { scenario = it }, minLines = 2) }
            item { EditField("First message", firstMes, { firstMes = it }, minLines = 3) }
            item { EditField("Example dialogue", mesExample, { mesExample = it }, minLines = 3) }
            item { EditField("Character system prompt (optional)", systemPrompt, { systemPrompt = it }, minLines = 2) }
            item { EditField("Post-history instructions", postHistory, { postHistory = it }, minLines = 2) }
            item { EditField("Creator notes", creatorNotes, { creatorNotes = it }, minLines = 2) }
            item { EditField("Tags (comma separated)", tags, { tags = it }, singleLine = true) }

            item {
                Text("Features", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            item {
                SwitchRow(
                    title = "Voice replies",
                    subtitle = "Allow text-to-speech playback for this character",
                    checked = voiceEnabled,
                    onCheckedChange = { voiceEnabled = it }
                )
            }
            item {
                SwitchRow(
                    title = "Image generation",
                    subtitle = "Enable /imagine prompts and an optional style prefix for this character",
                    checked = imageGenEnabled,
                    onCheckedChange = { imageGenEnabled = it }
                )
            }
            if (imageGenEnabled) {
                item {
                    EditField(
                        "Image prompt prefix (style tags)",
                        imagePromptPrefix,
                        { imagePromptPrefix = it },
                        minLines = 2
                    )
                }
            }

            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Export card", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton(
                            onClick = { exportJsonLauncher.launch("${safeFileName(name)}.json") },
                            modifier = Modifier.weight(1f)
                        ) { Text("Export JSON") }
                        OutlinedButton(
                            onClick = { exportPngLauncher.launch("${safeFileName(name)}.png") },
                            modifier = Modifier.weight(1f)
                        ) { Text("Export PNG") }
                    }
                    Text(
                        "PNG export embeds the card data in the image, ready for TavernAI / SillyTavern.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                Button(
                    onClick = { save() },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = loaded
                ) { Text("Save character") }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

private fun safeFileName(name: String): String {
    val cleaned = name.trim().replace(Regex("[^A-Za-z0-9._-]+"), "_").trim('_')
    return cleaned.ifBlank { "character" }.take(60)
}

@Composable
private fun EditField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    singleLine: Boolean = false,
    minLines: Int = 1
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = singleLine,
        minLines = if (singleLine) 1 else minLines,
        modifier = Modifier.fillMaxWidth()
    )
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
