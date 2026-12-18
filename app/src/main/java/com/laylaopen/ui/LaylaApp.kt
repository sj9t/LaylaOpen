package com.laylaopen.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.laylaopen.MainViewModel

@Composable
fun AppRoot(vm: MainViewModel) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val message by vm.snackbar.collectAsStateWithLifecycle()

    LaunchedEffect(message) {
        val text = message
        if (text != null) {
            snackbarHostState.showSnackbar(text)
            vm.clearMessage()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        NavHost(navController = navController, startDestination = "characters") {
            composable("characters") {
                CharactersScreen(vm, navController)
            }
            composable(
                route = "chat/{characterId}",
                arguments = listOf(navArgument("characterId") { type = NavType.LongType })
            ) { entry ->
                val id = entry.arguments?.getLong("characterId") ?: 0L
                ChatScreen(vm, id, navController)
            }
            composable(
                route = "edit/{characterId}",
                arguments = listOf(navArgument("characterId") { type = NavType.LongType })
            ) { entry ->
                val id = entry.arguments?.getLong("characterId") ?: -1L
                CharacterEditScreen(vm, id, navController)
            }
            composable("models") {
                ModelsScreen(vm, navController)
            }
            composable("settings") {
                SettingsScreen(vm, navController)
            }
            composable("personas") {
                PersonasScreen(vm, navController)
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = 92.dp)
        )
    }
}
