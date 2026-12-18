package com.rigmaster.app.ui.screens.analysis

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.core.importer.ModelStore
import com.rigmaster.app.core.rigging.RigEngine
import com.rigmaster.app.core.importer.TextureColors
import com.rigmaster.app.core.rigging.RigSession
import com.rigmaster.app.ui.components.*
import com.rigmaster.app.ui.screens.rig.SkeletonCanvas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun AnalysisScreen(onBack: () -> Unit, onProcess: () -> Unit) {
    val model = ModelStore.current
    var stage by remember { mutableStateOf("Reading geometry…") }
    var error by remember { mutableStateOf<String?>(null) }
    var done by remember { mutableStateOf(false) }

    LaunchedEffect(model, RigSession.type) {
        if (model == null) return@LaunchedEffect
        val reRig = RigSession.reRig
        RigSession.clear()
        RigSession.reRig = reRig
        try {
            val geometry = withContext(Dispatchers.Default) { RigEngine.read(model.bytes, reRig) }
            stage = "Fitting skeleton…"
            withContext(Dispatchers.Default) { geometry.vertexColors = TextureColors.sample(geometry) }
            val joints = withContext(Dispatchers.Default) { RigEngine.fit(geometry, RigSession.type) }
            RigSession.geometry = geometry
            RigSession.joints = joints
            RigSession.fitted = joints
            done = true
        } catch (e: Exception) {
            error = e.message ?: "This model could not be analysed."
        } catch (e: OutOfMemoryError) {
            error = "Not enough memory for this model."
        }
    }

    Page {
        Header("Deep Analysis", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (model == null) {
                Text("No model loaded.")
                return@Column
            }
            Panel(Modifier.fillMaxWidth()) {
                Text(model.name, color = Navy, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(error ?: if (done) "Skeleton ready" else stage, color = if (error != null) Color(0xFFC62828) else Blue)
                if (!done && error == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            Text("Analysis Report", color = Navy, fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Card("Meshes", "${model.meshes}", "${model.vertices} vertices", Modifier.weight(1f))
                Card("Materials", "${model.materials}", "${model.textures} images", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Card("Existing bones", "${model.bones}", if (model.bones == 0) "Not rigged" else "Rig found", Modifier.weight(1f))
                Card("Skin weights", if (model.hasSkinWeights) "Yes" else "No", "in the file", Modifier.weight(1f))
            }
            val geometry = RigSession.geometry
            if (done && geometry != null) {
                Text("${RigSession.type.displayName} • ${RigSession.joints.size} joints", color = Navy, fontWeight = FontWeight.Bold)
                SkeletonCanvas(geometry, RigSession.joints, false, -1, Modifier.fillMaxWidth().height(300.dp))
            }
            Spacer(Modifier.height(4.dp))
        }
        GradientButton("PROCESS", Modifier.padding(16.dp, 8.dp), enabled = done, onClick = onProcess)
    }
}

@Composable
private fun Card(title: String, value: String, note: String, modifier: Modifier) {
    Panel(modifier) {
        Text(title, color = Muted, fontSize = 12.sp)
        Text(value, color = Navy, fontWeight = FontWeight.Bold, fontSize = 20.sp)
        Text(note, color = Muted, fontSize = 11.sp)
    }
}
