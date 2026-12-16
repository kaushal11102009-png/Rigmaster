package com.rigmaster.app

import android.os.Bundle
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
        setContent {
            RigMasterTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    RigMasterNavGraph()
                }
            }
        }
    }
}
