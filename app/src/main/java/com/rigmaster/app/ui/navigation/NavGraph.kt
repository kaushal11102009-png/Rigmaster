package com.rigmaster.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.rigmaster.app.core.rigging.RigSession
import com.rigmaster.app.ui.screens.analysis.AnalysisScreen
import com.rigmaster.app.ui.screens.animate.AnimateScreen
import com.rigmaster.app.ui.screens.export.ExportScreen
import com.rigmaster.app.ui.screens.connect.ConnectScreen
import com.rigmaster.app.ui.screens.downloads.DownloadsScreen
import com.rigmaster.app.ui.screens.history.HistoryScreen
import com.rigmaster.app.ui.screens.keys.KeysScreen
import com.rigmaster.app.ui.screens.settings.SettingsScreen
import com.rigmaster.app.ui.screens.voice.VoiceScreen
import com.rigmaster.app.ui.screens.audio.AudioScreen
import com.rigmaster.app.ui.screens.aitools.AiToolsScreen
import com.rigmaster.app.ui.screens.mesh.MeshToolsScreen
import com.rigmaster.app.ui.screens.mcpservers.McpServersScreen
import com.rigmaster.app.ui.screens.video.VideoScreen
import com.rigmaster.app.ui.screens.jobs.JobsScreen
import com.rigmaster.app.ui.screens.home.HomeScreen
import com.rigmaster.app.ui.screens.library.LibraryScreen
import com.rigmaster.app.ui.screens.modeltype.ModelTypeScreen
import com.rigmaster.app.ui.screens.rig.RigFittingScreen
import com.rigmaster.app.ui.screens.face.FaceRigScreen
import com.rigmaster.app.ui.screens.splash.SplashScreen
import com.rigmaster.app.ui.screens.viewer.ViewerScreen

@Composable
fun OptimusNavGraph(start: String = "splash") {
    val nav = rememberNavController()
    val go: (String) -> Unit = { r ->
        if (r == "home") { if (!nav.popBackStack("home", false)) nav.navigate("home") }
        else nav.navigate(r) { popUpTo("home"); launchSingleTop = true }
    }
    NavHost(navController = nav, startDestination = start) {
        composable("splash") {
            SplashScreen(onGetStarted = { nav.navigate("home") { popUpTo("splash") { inclusive = true } } })
        }
        composable("home") {
            HomeScreen(onModelLoaded = { nav.navigate("viewer") }, onOpenLibrary = { nav.navigate("library") },
                onOpenHistory = { nav.navigate("history") }, onOpenDownloads = { nav.navigate("downloads") }, onOpenConnect = { nav.navigate("connect") }, onNav = go)
        }
        composable("downloads") { DownloadsScreen(onBack = { nav.popBackStack() }, onLoaded = { nav.navigate("viewer") }) }
        composable("history") { HistoryScreen(onBack = { nav.popBackStack() }) }
        composable("connect") { ConnectScreen(onNav = go) }
        composable("keys") { KeysScreen(onNav = go) }
        composable("voice") { VoiceScreen(onBack = { nav.popBackStack() }, onMcp = { nav.navigate("mcpservers") }) }
        composable("audio") { AudioScreen(onBack = { nav.popBackStack() }, onVoices = { nav.navigate("voice") }) }
        composable("aitools") { AiToolsScreen(onBack = { nav.popBackStack() }, onNav = go) }
        composable("mesh") { MeshToolsScreen(onBack = { nav.popBackStack() }, onNav = go) }
        composable("mcpservers") { McpServersScreen(onBack = { nav.popBackStack() }) }
        composable("settings") { SettingsScreen(onBack = { nav.popBackStack() }, onNav = go) }
        composable("video") { VideoScreen(onNav = go) }
        composable("jobs") { JobsScreen(onNav = go, onHistory = { nav.navigate("history") }) }
        composable("library") {
            LibraryScreen(onBack = { nav.popBackStack() }, onLoaded = { nav.navigate("viewer") })
        }
        composable("viewer") {
            ViewerScreen(onBack = { nav.popBackStack() }, onContinue = { nav.navigate("type") })
        }
        composable("type") {
            ModelTypeScreen(
                onBack = { nav.popBackStack() },
                onContinue = { type ->
                    RigSession.type = type
                    nav.navigate("analysis")
                }
            )
        }
        composable("analysis") {
            AnalysisScreen(onBack = { nav.popBackStack() }, onProcess = { nav.navigate("fitting") })
        }
        composable("fitting") {
            RigFittingScreen(onBack = { nav.popBackStack() }, onDone = {
                nav.navigate(if (RigSession.joints.any { it.face }) "face" else "animate")
            })
        }
        composable("face") {
            FaceRigScreen(onBack = { nav.popBackStack() }, onDone = { nav.navigate("animate") })
        }
        composable("animate") {
            AnimateScreen(onBack = { nav.popBackStack() }, onDone = { nav.navigate("export") })
        }
        composable("export") {
            ExportScreen(
                onBack = { nav.popBackStack() },
                onNewModel = {
                    RigSession.clear()
                    nav.navigate("home") { popUpTo(0) }
                }
            )
        }
    }
}
