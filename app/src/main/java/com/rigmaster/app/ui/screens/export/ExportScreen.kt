package com.rigmaster.app.ui.screens.export

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.core.importer.ModelStore
import com.rigmaster.app.core.rigging.RigEngine
import com.rigmaster.app.core.rigging.RigSession
import com.rigmaster.app.ui.components.*
import com.rigmaster.app.core.animation.BodyClips
import com.rigmaster.app.ui.screens.face.FaceClips
import com.rigmaster.app.ui.screens.rig.SkeletonCanvas
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

@Composable
fun ExportScreen(onBack: () -> Unit, onNewModel: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val geometry = RigSession.geometry
    val name = (ModelStore.current?.name ?: "model.glb").dropLast(4) + "_Rigged.glb"
    var file by remember { mutableStateOf<ByteArray?>(null) }
    var saved by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    val hasFace = RigSession.joints.any { it.face }
    var withFace by remember { mutableStateOf(true) }
    val hasBody = BodyClips.available(RigSession.joints)
    var withBody by remember { mutableStateOf(true) }
    var withMouth by remember { mutableStateOf(com.rigmaster.app.core.rigging.MouthInterior.enabled) }
    var clipCount by remember { mutableStateOf(0) }

    LaunchedEffect(geometry, withFace, withBody, withMouth) {
        com.rigmaster.app.core.rigging.MouthInterior.enabled = withMouth
        if (geometry == null) return@LaunchedEffect
        file = null
        try {
            file = withContext(Dispatchers.Default) {
                val clips = (if (withFace && hasFace) FaceClips.build(RigSession.joints, FaceClips.headHeight(geometry.hi[1], RigSession.joints)) else emptyList()) +
                    (if (withBody && hasBody) BodyClips.build(RigSession.joints, geometry.hi[1] - geometry.lo[1]) else emptyList())
                clipCount = clips.size
                RigEngine.export(geometry, RigSession.joints, clips)
            }
        } catch (e: Exception) {
            error = e.message ?: "Export failed."
        } catch (e: OutOfMemoryError) {
            error = "Not enough memory to export this model."
        }
    }

    // Success is shown only after the file has really been written.
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("model/gltf-binary")) { uri ->
        val bytes = file
        if (uri != null && bytes != null) scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(bytes) }
                }
                saved = true
                error = null
            } catch (e: Exception) {
                error = "Could not save the file."
            }
        }
    }

    Page {
        Header("3D Rigging Studio", onBack)
        Column(
            Modifier.weight(1f).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (saved) Icon(Icons.Default.CheckCircle, null, Modifier.size(64.dp), tint = Blue)
            Text(
                if (saved) "Export Successful!" else if (file == null) "Applying skin weights…" else "Rig Ready",
                color = Navy, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold
            )
            if (file == null && error == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(it, color = Color(0xFFC62828)) }
            if (geometry != null) SkeletonCanvas(geometry, RigSession.joints, false, -1, Modifier.fillMaxWidth().weight(1f))
            Panel(Modifier.fillMaxWidth()) {
                Text(name, color = Navy, fontWeight = FontWeight.Bold, maxLines = 1)
                val size = file?.let { String.format(Locale.US, "%.1f MB", it.size / 1048576.0) } ?: "…"
                Text(
                    "GLB • $size • ${RigSession.joints.size} bones" + (if (clipCount > 0) " • $clipCount animations" else "") + " • original file unchanged",
                    color = Muted, fontSize = 12.sp
                )
            }
            if (hasFace) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(withFace, { withFace = it })
                Text("Add face animations (smile, laugh, speak, blink, ...)", color = Navy, fontSize = 13.sp)
            }
            if (hasFace) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(withMouth, { withMouth = it })
                Text("Add mouth inside (lip slit, teeth, tongue)", color = Navy, fontSize = 13.sp)
            }
            if (hasBody) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(withBody, { withBody = it })
                Text("Add body animations (idle, walk, run, jump, flip, wave, cheer)", color = Navy, fontSize = 13.sp)
            }
            GradientButton("Download", enabled = file != null) { save.launch(name) }
            TextButton(onClick = onNewModel) { Text("New Model") }
        }
    }
}
