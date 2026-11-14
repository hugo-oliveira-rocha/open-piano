package com.openpiano.ui.nav

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.openpiano.AppContainer
import com.openpiano.ui.library.LibraryScreen
import com.openpiano.ui.library.LibraryViewModel

private const val ROUTE_LIBRARY = "library"

@Composable
fun AppNavHost(container: AppContainer) {
    val navController = rememberNavController()
    NavHost(navController = navController, startDestination = ROUTE_LIBRARY) {
        composable(ROUTE_LIBRARY) {
            val viewModel = viewModel {
                LibraryViewModel(
                    container.pieceDao,
                    container.importPipeline,
                    container.midiConnectionManager,
                    container.settingsStore,
                )
            }
            LibraryScreen(viewModel)
        }
    }
}
