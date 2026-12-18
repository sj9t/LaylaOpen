package com.laylaopen.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.laylaopen.BuildConfig
import com.laylaopen.MainViewModel
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: MainViewModel, navController: NavController) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var promptText by remember(settings.globalSystemPrompt) { mutableStateOf(settings.globalSystemPrompt) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SettingsCard(
                    title = "Reply sampling",
                    subtitle = "Controls how creative vs. focused the language model is."
                ) {
                    SettingSlider(
                        label = "Temperature",
                        value = settings.temperature,
                        display = { String.format(Locale.US, "%.2f", it) },
                        range = 0f..2f,
                        steps = 19
                    ) { scope.launch { vm.setTemperature(it) } }
                    SettingSlider(
                        label = "Top P",
                        value = settings.topP,
                        display = { String.format(Locale.US, "%.2f", it) },
                        range = 0.1f..1f,
                        steps = 8
                    ) { scope.launch { vm.setTopP(it) } }
                    SettingSlider(
                        label = "Top K",
                        value = settings.topK.toFloat(),
                        display = { it.roundToInt().toString() },
                        range = 0f..100f,
                        steps = 19
                    ) { scope.launch { vm.setTopK(it.roundToInt()) } }
                    SettingSlider(
                        label = "Min P",
                        value = settings.minP,
                        display = { String.format(Locale.US, "%.2f", it) },
                        range = 0f..0.5f,
                        steps = 9
                    ) { scope.launch { vm.setMinP(it) } }
                    SettingSlider(
                        label = "Repeat penalty",
                        value = settings.repeatPenalty,
                        display = { String.format(Locale.US, "%.2f", it) },
                        range = 1f..1.5f,
                        steps = 9
                    ) { scope.launch { vm.setRepeatPenalty(it) } }
                }
            }

            item {
                SettingsCard(
                    title = "Context & performance",
                    subtitle = "Larger context remembers more chat but uses more RAM."
                ) {
                    SettingSlider(
                        label = "Context size (tokens)",
                        value = settings.contextSize.toFloat(),
                        display = { it.roundToInt().toString() },
                        range = 1024f..8192f,
                        steps = 13
                    ) { scope.launch { vm.setContextSize(it.roundToInt()) } }
                    SettingSlider(
                        label = "Max reply tokens",
                        value = settings.maxTokens.toFloat(),
                        display = { it.roundToInt().toString() },
                        range = 64f..1024f,
                        steps = 14
                    ) { scope.launch { vm.setMaxTokens(it.roundToInt()) } }
                    SettingSlider(
                        label = "CPU threads",
                        value = settings.threads.toFloat(),
                        display = { if (it.roundToInt() == 0) "Auto" else it.roundToInt().toString() },
                        range = 0f..8f,
                        steps = 7
                    ) { scope.launch { vm.setThreads(it.roundToInt()) } }
                    Text(
                        "Context size changes apply the next time the language model loads.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                SettingsCard(
                    title = "Global system prompt",
                    subtitle = "Prepended to every conversation before character details. Supports {{char}} and {{user}}."
                ) {
                    OutlinedTextField(
                        value = promptText,
                        onValueChange = { promptText = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                        label = { Text("Instructions") }
                    )
                    Spacer(Modifier.height(8.dp))
                    Button(
                        onClick = {
                            scope.launch {
                                vm.setGlobalSystemPrompt(promptText.trim())
                                vm.showMessage("System prompt saved")
                            }
                        }
                    ) { Text("Save prompt") }
                }
            }

            item {
                SettingsCard(
                    title = "Long-term memory",
                    subtitle = "After enough new messages, the chat model writes a short memory note that is recalled in later conversations."
                ) {
                    SettingsSwitch(
                        title = "Enable long-term memory",
                        checked = settings.memoryEnabled,
                        onCheckedChange = { scope.launch { vm.setMemoryEnabled(it) } }
                    )
                    SettingSlider(
                        label = "Summarize every N messages",
                        value = settings.memoryEvery.toFloat(),
                        display = { "${it.roundToInt()} messages" },
                        range = 4f..40f,
                        steps = 8,
                        enabled = settings.memoryEnabled
                    ) { scope.launch { vm.setMemoryEvery(it.roundToInt()) } }
                    Text(
                        if (settings.embeddingModelPath.isBlank()) {
                            "No embedding model selected: memories are recalled by keyword overlap. " +
                                "Install BGE small in Models for semantic recall."
                        } else {
                            "Embedding model active: memories are ranked by semantic similarity plus keyword overlap."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { navController.navigate("personas") }) {
                        Text("Edit personas")
                    }
                }
            }

            item {
                SettingsCard(
                    title = "Voice",
                    subtitle = "Text-to-speech uses your device's built-in Android TTS engine with your current language."
                ) {
                    SettingsSwitch(
                        title = "Auto-speak new replies",
                        checked = settings.autoTts,
                        onCheckedChange = { scope.launch { vm.setAutoTts(it) } }
                    )
                    Text(
                        "You can also tap the speaker icon under any character message to read it aloud.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                SettingsCard(
                    title = "Image generation defaults",
                    subtitle = "Used by /imagine in chat. Stable Diffusion 1.5 works best at 512×512."
                ) {
                    SettingSlider(
                        label = "Steps",
                        value = settings.sdSteps.toFloat(),
                        display = { it.roundToInt().toString() },
                        range = 4f..40f,
                        steps = 8
                    ) { scope.launch { vm.setSdSteps(it.roundToInt()) } }
                    SettingSlider(
                        label = "CFG scale",
                        value = settings.sdCfg,
                        display = { String.format(Locale.US, "%.1f", it) },
                        range = 1f..12f,
                        steps = 21
                    ) { scope.launch { vm.setSdCfg(it) } }
                    SettingSlider(
                        label = "Width",
                        value = settings.sdWidth.toFloat(),
                        display = { "${it.roundToInt()} px" },
                        range = 256f..1024f,
                        steps = 11
                    ) { scope.launch { vm.setSdWidth(it.roundToInt()) } }
                    SettingSlider(
                        label = "Height",
                        value = settings.sdHeight.toFloat(),
                        display = { "${it.roundToInt()} px" },
                        range = 256f..1024f,
                        steps = 11
                    ) { scope.launch { vm.setSdHeight(it.roundToInt()) } }
                }
            }

            item {
                SettingsCard(title = "Models", subtitle = "Download or manage on-device models.") {
                    OutlinedButton(
                        onClick = { navController.navigate("models") },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Open model manager") }
                }
            }

            item {
                SettingsCard(title = "About") {
                    Text(
                        "Layla Open ${BuildConfig.VERSION_NAME}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "An independent, clean-room open-source Android app for local character chat with " +
                            "TavernAI-compatible cards, on-device language models, speech, memory, and image generation. " +
                            "Licensed under Apache-2.0. Not affiliated with or endorsed by Layla Network.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SettingSlider(
    label: String,
    value: Float,
    display: (Float) -> String,
    range: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    enabled: Boolean = true,
    onChange: (Float) -> Unit
) {
    var local by remember(value) { mutableStateOf(value) }
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                display(local),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
        Slider(
            value = local.coerceIn(range.start, range.endInclusive),
            onValueChange = { local = it },
            onValueChangeFinished = { onChange(local) },
            valueRange = range,
            steps = steps,
            enabled = enabled,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun SettingsSwitch(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
