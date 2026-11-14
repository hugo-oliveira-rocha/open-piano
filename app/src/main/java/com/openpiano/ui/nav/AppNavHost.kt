package com.openpiano.ui.nav

import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.openpiano.AppContainer
import com.openpiano.domain.learn.PathPosition
import com.openpiano.domain.model.HandSelection
import com.openpiano.domain.model.LearnStep
import com.openpiano.ui.learn.LearnPathScreen
import com.openpiano.ui.learn.LearnViewModel
import com.openpiano.ui.library.LibraryScreen
import com.openpiano.ui.library.LibraryViewModel
import com.openpiano.ui.session.LearnTarget
import com.openpiano.ui.session.SessionScreen
import com.openpiano.ui.session.SessionViewModel
import com.openpiano.ui.slicer.SlicerScreen
import com.openpiano.ui.slicer.SlicerViewModel

private const val ROUTE_LIBRARY = "library"
private const val ARG_PIECE_ID = "pieceId"
private const val ARG_SECTION_ID = "sectionId"
private const val ARG_HANDS = "hands"
private const val ARG_SPEED = "speed"
private const val NO_SECTION = -1L
private const val ROUTE_SESSION = "session/{$ARG_PIECE_ID}?$ARG_SECTION_ID={$ARG_SECTION_ID}&$ARG_HANDS={$ARG_HANDS}&$ARG_SPEED={$ARG_SPEED}"
private const val ROUTE_LEARN = "learn/{$ARG_PIECE_ID}"
private const val ROUTE_SLICER = "slicer/{$ARG_PIECE_ID}"

private fun learnRoute(pieceId: Long, position: PathPosition) =
    "session/$pieceId?$ARG_SECTION_ID=${position.section.id}&$ARG_HANDS=${position.step.hands.name}&$ARG_SPEED=${position.step.speedPercent}"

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
            LibraryScreen(
                viewModel,
                onPieceClick = { navController.navigate("session/${it.id}") },
                onLearnClick = { navController.navigate("learn/${it.id}") },
                onSectionsClick = { navController.navigate("slicer/$it") },
            )
        }
        composable(ROUTE_LEARN, arguments = listOf(navArgument(ARG_PIECE_ID) { type = NavType.LongType })) { entry ->
            val pieceId = checkNotNull(entry.arguments?.getLong(ARG_PIECE_ID))
            val viewModel = viewModel {
                LearnViewModel(pieceId, container.pieceDao, container.sectionDao, container.stepProgressDao)
            }
            LearnPathScreen(
                viewModel,
                onStepClick = { navController.navigate(learnRoute(pieceId, it)) },
                onEditSections = { navController.navigate("slicer/$pieceId") },
                onBack = navController::popBackStack,
            )
        }
        composable(ROUTE_SLICER, arguments = listOf(navArgument(ARG_PIECE_ID) { type = NavType.LongType })) { entry ->
            val pieceId = checkNotNull(entry.arguments?.getLong(ARG_PIECE_ID))
            val viewModel = viewModel {
                SlicerViewModel(pieceId, container.pieceDao, container.sectionDao, container.stepProgressDao)
            }
            SlicerScreen(viewModel, onBack = navController::popBackStack)
        }
        composable(
            ROUTE_SESSION,
            arguments = listOf(
                navArgument(ARG_PIECE_ID) { type = NavType.LongType },
                navArgument(ARG_SECTION_ID) {
                    type = NavType.LongType
                    defaultValue = NO_SECTION
                },
                navArgument(ARG_HANDS) {
                    type = NavType.StringType
                    nullable = true
                },
                navArgument(ARG_SPEED) {
                    type = NavType.IntType
                    defaultValue = 0
                },
            ),
        ) { entry ->
            val arguments = checkNotNull(entry.arguments)
            val pieceId = arguments.getLong(ARG_PIECE_ID)
            val learnTarget = arguments.getLong(ARG_SECTION_ID).takeIf { it != NO_SECTION }?.let { sectionId ->
                val hands = HandSelection.valueOf(checkNotNull(arguments.getString(ARG_HANDS)))
                LearnTarget(sectionId, LearnStep(hands, arguments.getInt(ARG_SPEED)))
            }
            val viewModel = viewModel {
                SessionViewModel(
                    pieceId,
                    learnTarget,
                    container.pieceDao,
                    container.sectionDao,
                    container.stepProgressDao,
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
