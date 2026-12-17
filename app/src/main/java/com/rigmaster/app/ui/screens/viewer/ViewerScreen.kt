package com.rigmaster.app.ui.screens.viewer

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.rigmaster.app.core.importer.ModelStore

private val views = listOf(
    Triple("Front", 0f, 0f), Triple("Back", 180f, 0f), Triple("Left", -90f, 0f),
    Triple("Right", 90f, 0f), Triple("Top", 0f, 90f), Triple("Bottom", 0f, -90f)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(onBack: () -> Unit, onContinue: () -> Unit) {
    val model = ModelStore.current
    var selected by remember { mutableStateOf("Front") }
    val view = views.first { it.first == selected }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(model?.name ?: "3D Viewer", maxLines = 1) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).padding(12.dp)) {
            if (model == null) {
                Text("No model loaded. Go back and import a file.")
                return@Column
            }
            ModelView(model.bytes, view.second, view.third, Modifier.fillMaxWidth().weight(1f))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                views.forEach { (name, _, _) ->
                    FilterChip(selected = selected == name, onClick = { selected = name }, label = { Text(name) })
                }
            }
            Text("${model.vertices} vertices • ${model.triangles} triangles • ${model.bones} bones")
            Spacer(Modifier.height(8.dp))
            Button(onClick = onContinue, modifier = Modifier.fillMaxWidth().height(50.dp)) {
                Text("Select Model Type")
            }
        }
    }
}
