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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.laylaopen.MainViewModel
import com.laylaopen.data.repository.DownloadProgressState
import com.laylaopen.data.repository.ModelInstallState
import com.laylaopen.domain.model.ModelCatalog
import com.laylaopen.domain.model.ModelKind
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelsScreen(vm: MainViewModel, navController: NavController) {
    val states by vm.modelStates.collectAsStateWithLifecycle()
    val progress by vm.downloadProgress.collectAsStateWithLifecycle()
    val importBusy by vm.importBusy.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) { vm.refreshModels() }

    val importLlmLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) vm.importLocalModel(uri, ModelKind.LLM) }

    val importSdLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) vm.importLocalModel(uri, ModelKind.SD) }

    val displayStates = remember(states) {
        if (states.isEmpty()) ModelCatalog.models.map { ModelInstallState(it, false, null, 0) } else states
    }
    val imported = remember(states, settings) { vm.importedModels() }
    val busy = progress.downloading || importBusy

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Models") },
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
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            "Everything runs locally on your phone",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Downloads go straight from the official Hugging Face / GitHub releases into this " +
                                "app's private storage. Nothing is uploaded anywhere. You only need a language " +
                                "model to start chatting; speech, memory, and image models are optional add-ons.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        SelectionText(
                            label = "Active language model",
                            value = File(settings.llmModelPath).name.ifBlank { "None selected" }
                        )
                        SelectionText(
                            label = "Active image model",
                            value = File(settings.sdModelPath).name.ifBlank { "None selected" }
                        )
                        SelectionText(
                            label = "Active memory embedding model",
                            value = File(settings.embeddingModelPath).name.ifBlank { "None selected (lexical recall)" }
                        )
                        SelectionText(
                            label = "Active speech recognition",
                            value = if (settings.sttDir.isBlank()) "Not installed" else File(settings.sttDir).name
                        )
                    }
                }
            }

            ModelKind.entries.forEach { kind ->
                item(key = "header-${kind.name}") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                kind.label,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                kindHint(kind),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (kind == ModelKind.LLM || kind == ModelKind.SD) {
                            TextButton(
                                onClick = {
                                    if (kind == ModelKind.LLM) importLlmLauncher.launch(arrayOf("*/*"))
                                    else importSdLauncher.launch(arrayOf("*/*"))
                                },
                                enabled = !busy
                            ) {
                                Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.padding(end = 4.dp))
                                Text("Import local")
                            }
                        }
                    }
                }
                items(displayStates.filter { it.model.kind == kind }, key = { it.model.id }) { state ->
                    ModelCard(
                        state = state,
                        progress = progress,
                        busy = busy,
                        onDownload = { vm.startDownload(state.model.id) },
                        onCancel = { vm.cancelDownload() },
                        onDelete = { vm.deleteModel(state.model.id) }
                    )
                }
            }

            if (imported.isNotEmpty()) {
                item(key = "imported-header") {
                    Text(
                        "Imported models",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 12.dp)
                    )
                }
                items(imported, key = { it.path }) { file ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    ModelCatalog.formatBytes(file.sizeBytes),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                onClick = { vm.deleteImportedModel(file.path) },
                                enabled = !busy
                            ) { Text("Delete") }
                        }
                    }
                }
            }

            item {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Storage: ${vm.container.modelRepository.modelsRoot.absolutePath}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

private fun kindHint(kind: ModelKind): String = when (kind) {
    ModelKind.LLM -> "GGUF chat models for llama.cpp. Pick one — smaller is faster."
    ModelKind.SD -> "GGUF Stable Diffusion checkpoint for on-device /imagine images."
    ModelKind.EMBEDDING -> "Optional ONNX sentence encoder for semantic long-term memory recall."
    ModelKind.STT -> "Sherpa-ONNX Whisper model used by the microphone button."
}

@Composable
private fun SelectionText(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(
            "$label: ",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun ModelCard(
    state: ModelInstallState,
    progress: DownloadProgressState,
    busy: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit
) {
    val model = state.model
    val isThisDownloading = progress.downloading && progress.modelId == model.id
    val otherDownloading = progress.downloading && progress.modelId != model.id
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    model.name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                if (state.installed) {
                    Icon(
                        Icons.Default.CheckCircle,
                        contentDescription = "Installed",
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.padding(start = 6.dp)
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                model.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Size ${ModelCatalog.formatBytes(model.approxSizeBytes)} · ${model.license} · ${model.minRamGb} GB+ RAM recommended",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.outline
            )

            if (state.installed && state.path != null) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "Installed (${ModelCatalog.formatBytes(state.sizeBytes)}): ${state.path}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }

            if (isThisDownloading) {
                Spacer(Modifier.height(10.dp))
                val fraction = if (progress.total > 0) (progress.processed.toFloat() / progress.total).coerceIn(0f, 1f) else 0f
                if (progress.total > 0) {
                    LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "${progress.phase.ifBlank { "Downloading" }} · ${ModelCatalog.formatBytes(progress.processed)}" +
                        if (progress.total > 0) " / ${ModelCatalog.formatBytes(progress.total)} (${(fraction * 100).toInt()}%)" else "",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                when {
                    isThisDownloading -> {
                        OutlinedButton(onClick = onCancel) { Text("Cancel download") }
                        Text(
                            "Partial files are kept so you can resume later.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    state.installed -> {
                        OutlinedButton(onClick = onDelete, enabled = !busy) { Text("Delete") }
                        if (otherDownloading) {
                            Text("Download in progress...", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    else -> {
                        Button(onClick = onDownload, enabled = !busy) { Text("Download") }
                        if (otherDownloading) {
                            Text("Another download is running", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
