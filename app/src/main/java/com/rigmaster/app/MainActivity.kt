package com.rigmaster.app

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import com.rigmaster.app.core.TestHooks
import com.rigmaster.app.core.history.HistoryStore
import com.rigmaster.app.core.importer.ModelStore
import com.rigmaster.app.core.relay.JobRunner
import com.rigmaster.app.core.rigging.RigEngine
import com.rigmaster.app.core.rigging.RigSession
import com.rigmaster.app.ui.navigation.OptimusNavGraph
import com.rigmaster.app.ui.theme.OptimusTheme
import java.io.File

class MainActivity : ComponentActivity() {
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleSignIn(intent)
    }

    /** The browser sign-in for an MCP server comes back here as optimusx://oauth?code=… */
    private fun handleSignIn(intent: android.content.Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "optimusx" || data.host != "oauth") return
        val app = applicationContext
        Thread {
            val msg = try { com.rigmaster.app.core.mcp.McpAuth.finish(app, data); "Signed in." } catch (e: Exception) { "Sign-in failed: ${e.message ?: e.javaClass.simpleName}" }
            runOnUiThread { com.rigmaster.app.core.mcp.McpAuth.result = msg }
        }.start()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(if (ModelStore.current == null) null else savedInstanceState)
        CrashReport.install(applicationContext)
        handleSignIn(intent)
        HistoryStore.init(File(filesDir, "history.json"))
        JobRunner.start(applicationContext)
        // Used by the automated emulator test: opens a screen with a model from the app's own files.
        val testModel = intent.getStringExtra("testModel")
        val testScreen = intent.getStringExtra("testScreen")
        if (testModel != null) ModelStore.load(this, Uri.fromFile(File(filesDir, File(testModel).name)))
        TestHooks.video = intent.getBooleanExtra("testVideo", false)
        val crash = CrashReport.take(this)
        if (testScreen == "fitting" || testScreen == "export" || testScreen == "face" || testScreen == "animate") {
            val geometry = RigEngine.read(ModelStore.current!!.bytes)
            RigSession.geometry = geometry
            RigSession.joints = RigEngine.fit(geometry, RigSession.type)
            RigSession.fitted = RigSession.joints
        }
        setContent {
            OptimusTheme {
                var report by remember { mutableStateOf(crash) }
                OptimusNavGraph(start = testScreen ?: "splash")
                report?.let { text ->
                    AlertDialog(
                        onDismissRequest = { report = null },
                        confirmButton = { TextButton(onClick = { report = null }) { Text("OK") } },
                        title = { Text("Last time the app closed. Please send a screenshot.") },
                        text = { Text(text, Modifier.verticalScroll(rememberScrollState())) }
                    )
                }
            }
        }
    }
}
