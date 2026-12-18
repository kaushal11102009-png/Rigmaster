package com.rigmaster.app.ui.screens.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.core.importer.ModelStore
import com.rigmaster.app.core.rigging.RigInfo
import com.rigmaster.app.core.rigging.RigInspector
import com.rigmaster.app.core.rigging.RigSession
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.rigmaster.app.ui.components.*
import java.util.Locale

private val views = listOf(
    Triple("Front", 0f, 0f), Triple("Back", 180f, 0f), Triple("Left", -90f, 0f),
    Triple("Right", 90f, 0f), Triple("Top", 0f, 90f), Triple("Bottom", 0f, -90f)
)

@Composable
fun ViewerScreen(onBack: () -> Unit, onContinue: () -> Unit) {
    val model = ModelStore.current
    val info by produceState<RigInfo?>(null, model) {
        value = model?.let { m -> withContext(Dispatchers.Default) { runCatching { RigInspector.inspect(m.bytes) }.getOrNull() } }
    }
    var selected by remember { mutableStateOf("Front") }
    val view = views.first { it.first == selected }

    Page {
        Header("3D Viewer", onBack)
        if (model == null) {
            Text("No model loaded. Go back and import a file.", Modifier.padding(16.dp))
            return@Page
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(model.name, color = Navy, fontWeight = FontWeight.Bold, fontSize = 17.sp, maxLines = 1)
            Text("${model.bones} Bones  •  ${model.vertices} Verts  •  ${model.triangles} Faces", color = Muted, fontSize = 12.sp)
            ModelView(model.geometry, model.drawMeshes, view.second, view.third, Modifier.fillMaxWidth().weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                views.forEach { (name, _, _) ->
                    val on = selected == name
                    Text(
                        name,
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                            .background(if (on) Blue else Color.White)
                            .clickable { selected = name }.padding(vertical = 10.dp),
                        color = if (on) Color.White else Navy, fontSize = 12.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
            model.size.let {
                Panel(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                        listOf("Width" to it[0], "Height" to it[1], "Depth" to it[2]).forEach { (label, v) ->
                            Column {
                                Text(label, color = Muted, fontSize = 11.sp)
                                Text(String.format(Locale.US, "%.1f cm", v * 100), color = Navy, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
            val rig = info
            if (rig != null && rig.rigged) {
                Panel(Modifier.fillMaxWidth()) {
                    Text("This model already has a rig", color = Navy, fontWeight = FontWeight.Bold)
                    Text(rig.summary(), color = if (rig.healthy) Muted else Color(0xFFC62828), fontSize = 12.sp)
                    Text(
                        "Your file is never changed. Re-rig reads the mesh again and writes a new file with a new skeleton.",
                        color = Muted, fontSize = 11.sp
                    )
                }
                GradientButton("Re-rig this model") { RigSession.reRig = true; onContinue() }
                Text(
                    "Keep existing rig", color = Blue, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                    modifier = Modifier.fillMaxWidth().clickable(onClick = onBack).padding(vertical = 8.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            } else GradientButton("Edit Rig") { RigSession.reRig = false; onContinue() }
            Spacer(Modifier.height(10.dp))
        }
    }
}
