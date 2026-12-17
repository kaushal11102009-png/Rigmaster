package com.rigmaster.app.ui.screens.analysis

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.rigmaster.app.core.importer.ModelStore
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AnalysisScreen(onBack: () -> Unit) {
    val model = ModelStore.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Analysis Report") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (model == null) {
                Text("No model loaded.")
                return@Column
            }
            Item("File", model.name)
            Item("Meshes", "${model.meshes}")
            Item("Vertices", "${model.vertices}")
            Item("Triangles", "${model.triangles}")
            Item("Materials / images", "${model.materials} / ${model.textures}")
            Item("Existing bones", if (model.bones == 0) "None" else "${model.bones}")
            Item("Skin weights", if (model.hasSkinWeights) "Present" else "None")
            model.size?.let {
                Item("Size W × H × D", String.format(Locale.US, "%.2f × %.2f × %.2f m", it[0], it[1], it[2]))
            }
            Text("Automatic rigging and export are not available in this version yet.")
        }
    }
}

@Composable
private fun Item(label: String, value: String) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelLarge)
            Text(value, fontWeight = FontWeight.Bold)
        }
    }
}
