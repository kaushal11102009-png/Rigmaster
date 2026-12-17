package com.rigmaster.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.rigmaster.app.ui.screens.analysis.AnalysisScreen
import com.rigmaster.app.ui.screens.export.ExportScreen
import com.rigmaster.app.ui.screens.home.HomeScreen
import com.rigmaster.app.ui.screens.modeltype.ModelTypeScreen
import com.rigmaster.app.ui.screens.splash.SplashScreen
import com.rigmaster.app.ui.screens.viewer.ViewerScreen

object Routes {
    const val SPLASH = "splash"
    const val HOME = "home"
    const val MODEL_TYPE = "model_type"
    const val VIEWER = "viewer"
    const val ANALYSIS = "analysis"
    const val EXPORT = "export"
}

@Composable
fun RigMasterNavGraph() {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = Routes.SPLASH
    ) {
        composable(Routes.SPLASH) {
            SplashScreen(
                onGetStarted = {
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.SPLASH) { inclusive = true }
                    }
                }
            )
        }

        composable(Routes.HOME) {
            HomeScreen(
                onImportClick = {
                    navController.navigate(Routes.MODEL_TYPE)
                }
            )
        }

        composable(Routes.MODEL_TYPE) {
            ModelTypeScreen(
                onBack = { navController.popBackStack() },
                onContinue = { typeId, customText ->
                    navController.navigate(Routes.VIEWER)
                }
            )
        }

        composable(Routes.VIEWER) {
            ViewerScreen(
                onBack = { navController.popBackStack() },
                onEditRig = { /* future Rig Fitting */ },
                onContinue = {
                    navController.navigate(Routes.ANALYSIS)
                }
            )
        }

        composable(Routes.ANALYSIS) {
            AnalysisScreen(
                onBack = { navController.popBackStack() },
                onProcess = {
                    navController.navigate(Routes.EXPORT)
                }
            )
        }

        composable(Routes.EXPORT) {
            ExportScreen(
                onBack = { navController.popBackStack() },
                onDownload = { format ->
                    // TODO: real export / share
                },
                onNewExport = {
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.HOME) { inclusive = true }
                    }
                }
            )
        }
    }
}
