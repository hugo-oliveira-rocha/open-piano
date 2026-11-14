package com.openpiano.ui.nav

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.openpiano.AppContainer
import com.openpiano.ui.library.LibraryScreen
import com.openpiano.ui.library.LibraryViewModel
import com.openpiano.ui.session.SessionScreen
import com.openpiano.ui.session.SessionViewModel

private const val ROUTE_LIBRARY = "library"
private const val ARG_PIECE_ID = "pieceId"
private const val ROUTE_SESSION = "session/{$ARG_PIECE_ID}"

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
                    container.deviceConnector,
                )
            }
            LibraryScreen(viewModel, onPieceClick = { navController.navigate("session/${it.id}") })
        }
        composable(ROUTE_SESSION, arguments = listOf(navArgument(ARG_PIECE_ID) { type = NavType.LongType })) { entry ->
            val pieceId = checkNotNull(entry.arguments?.getLong(ARG_PIECE_ID))
            val viewModel = viewModel {
                SessionViewModel(
                    pieceId,
                    container.pieceDao,
                    container.settingsStore,
                    container.midiConnectionManager,
                    container.deviceConnector,
                    container.audioEngine,
                )
            }
            SessionScreen(viewModel, onBack = navController::popBackStack)
        }
    }
}
