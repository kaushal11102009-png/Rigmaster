package com.rigmaster.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.rigmaster.app.ui.screens.home.HomeScreen
import com.rigmaster.app.ui.screens.splash.SplashScreen

object Routes {
    const val SPLASH = "splash"
    const val HOME = "home"
    const val MODEL_TYPE = "model_type"
    const val VIEWER = "viewer"
    const val ANALYSIS = "analysis"
    const val RIG_FITTING = "rig_fitting"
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
                    // TODO: Open file picker then navigate to viewer
                    navController.navigate(Routes.VIEWER)
                }
            )
        }
        // More screens will be added in next stages
    }
}
