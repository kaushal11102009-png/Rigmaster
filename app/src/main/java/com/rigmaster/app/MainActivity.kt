package com.rigmaster.app

import android.net.Uri
import android.os.Bundle
import com.rigmaster.app.core.importer.ModelStore
import java.io.File
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import com.rigmaster.app.ui.navigation.RigMasterNavGraph
import com.rigmaster.app.ui.theme.RigMasterTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Used by the automated emulator test: opens a model from the app's own files folder.
        val testModel = intent.getStringExtra("testModel")
        if (testModel != null && savedInstanceState == null) {
            ModelStore.load(this, Uri.fromFile(File(filesDir, File(testModel).name)))
        }
        setContent {
            RigMasterTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    RigMasterNavGraph(startAtViewer = testModel != null)
                }
            }
        }
    }
}
