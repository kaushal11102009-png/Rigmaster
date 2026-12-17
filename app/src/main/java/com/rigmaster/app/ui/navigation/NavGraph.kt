package com.rigmaster.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.rigmaster.app.ui.screens.analysis.AnalysisScreen
import com.rigmaster.app.ui.screens.home.HomeScreen
import com.rigmaster.app.ui.screens.modeltype.ModelTypeScreen
import com.rigmaster.app.ui.screens.splash.SplashScreen
import com.rigmaster.app.ui.screens.viewer.ViewerScreen

object Routes {
    const val SPLASH = "splash"
    const val HOME = "home"
    const val VIEWER = "viewer"
    const val MODEL_TYPE = "model_type"
    const val ANALYSIS = "analysis"
}

@Composable
fun RigMasterNavGraph(startAtViewer: Boolean = false) {
    val nav = rememberNavController()
    NavHost(navController = nav, startDestination = if (startAtViewer) Routes.VIEWER else Routes.SPLASH) {
        composable(Routes.SPLASH) {
            SplashScreen(onGetStarted = {
                nav.navigate(Routes.HOME) { popUpTo(Routes.SPLASH) { inclusive = true } }
            })
        }
        composable(Routes.HOME) {
            HomeScreen(onModelLoaded = { nav.navigate(Routes.VIEWER) })
        }
        composable(Routes.VIEWER) {
            ViewerScreen(
                onBack = { nav.popBackStack() },
                onContinue = { nav.navigate(Routes.MODEL_TYPE) }
            )
        }
        composable(Routes.MODEL_TYPE) {
            ModelTypeScreen(
                onBack = { nav.popBackStack() },
                onContinue = { _, _ -> nav.navigate(Routes.ANALYSIS) }
            )
        }
        composable(Routes.ANALYSIS) {
            AnalysisScreen(onBack = { nav.popBackStack() })
        }
    }
}
