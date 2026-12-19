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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.laylaopen.MainViewModel
import com.laylaopen.data.local.PersonaEntity
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PersonasScreen(vm: MainViewModel, navController: NavController) {
    val personas by vm.personas.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var showDialog by remember { mutableStateOf(false) }
    var editId by remember { mutableStateOf<Long?>(null) }
    var editWasDefault by remember { mutableStateOf(false) }
    var dName by remember { mutableStateOf("") }
    var dDesc by remember { mutableStateOf("") }
    var dAvatar by remember { mutableStateOf<String?>(null) }
    var dDefault by remember { mutableStateOf(false) }
    var deleteTarget by remember { mutableStateOf<PersonaEntity?>(null) }

    val avatarLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch { vm.importAvatar(uri)?.let { dAvatar = it } }
        }
    }

    fun openNew() {
        editId = null
        editWasDefault = false
        dName = ""
        dDesc = ""
        dAvatar = null
        dDefault = personas.isEmpty()
        showDialog = true
    }

    fun openEdit(persona: PersonaEntity) {
        editId = persona.id
        editWasDefault = persona.isDefault
        dName = persona.name
        dDesc = persona.description
        dAvatar = persona.avatarPath
        dDefault = persona.isDefault
        showDialog = true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Personas") },
                navigationIcon = {
                    IconButton(onClick = { navController.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { openNew() }) {
                        Icon(Icons.Default.Add, contentDescription = "Add persona")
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
                Text(
                    "Your persona is how characters see you. The default persona's name and description are " +
                        "included in every prompt as {{user}}.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(personas, key = { it.id }) { persona ->
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CharacterAvatar(avatarPath = persona.avatarPath, name = persona.name, size = 48.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    persona.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (persona.isDefault) {
                                    Spacer(Modifier.width(6.dp))
                                    Icon(
                                        Icons.Default.Star,
                                        contentDescription = "Default persona",
                                        tint = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                            }
                            if (persona.description.isNotBlank()) {
                                Text(
                                    persona.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        IconButton(onClick = { openEdit(persona) }) {
                            Icon(Icons.Default.Edit, contentDescription = "Edit persona")
                        }
                        if (!persona.isDefault) {
                            IconButton(onClick = {
                                scope.launch {
                                    runCatching {
                                        vm.savePersona(
                                            id = persona.id,
                                            name = persona.name,
                                            description = persona.description,
                                            avatarPath = persona.avatarPath,
                                            isDefault = true
                                        )
                                    }.onSuccess { vm.showMessage("${persona.name} is now the default persona") }
                                        .onFailure { vm.showMessage("Could not update persona: ${it.message}") }
                                }
                            }) {
                                Icon(Icons.Default.Star, contentDescription = "Make default")
                            }
                        }
                        if (personas.size > 1) {
                            IconButton(onClick = { deleteTarget = persona }) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete persona")
                            }
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(if (editId == null) "New persona" else "Edit persona") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CharacterAvatar(avatarPath = dAvatar, name = dName.ifBlank { "?" }, size = 56.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            OutlinedButton(onClick = { avatarLauncher.launch(arrayOf("image/*")) }) {
                                Text("Choose avatar")
                            }
                            if (dAvatar != null) {
                                TextButton(onClick = { dAvatar = null }) { Text("Remove") }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = dName,
                        onValueChange = { dName = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = dDesc,
                        onValueChange = { dDesc = it },
                        label = { Text("About you (optional)") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (editWasDefault) "Default persona" else "Use as default persona",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        Switch(
                            checked = dDefault || editWasDefault,
                            onCheckedChange = { dDefault = it },
                            enabled = !editWasDefault
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val name = dName
                    val desc = dDesc
                    val avatar = dAvatar
                    val makeDefault = dDefault || editWasDefault
                    val id = editId
                    showDialog = false
                    scope.launch {
                        runCatching { vm.savePersona(id, name, desc, avatar, makeDefault) }
                            .onSuccess { vm.showMessage("Persona saved") }
                            .onFailure { vm.showMessage("Could not save persona: ${it.message}") }
                    }
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("Cancel") }
            }
        )
    }

    val target = deleteTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete persona?") },
            text = { Text("\"${target.name}\" will be removed.") },
            confirmButton = {
                TextButton(onClick = {
                    deleteTarget = null
                    scope.launch {
                        runCatching { vm.deletePersona(target.id) }
                            .onFailure { vm.showMessage("Could not delete persona: ${it.message}") }
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }
}
