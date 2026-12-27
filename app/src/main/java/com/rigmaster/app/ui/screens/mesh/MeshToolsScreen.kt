package com.rigmaster.app.ui.screens.mesh

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.core.rigging.RigSession
import com.rigmaster.app.core.settings.VideoPrefs
import com.rigmaster.app.ui.components.*

@Composable
fun MeshToolsScreen(onBack: () -> Unit, onNav: (String) -> Unit) {
    val context = LocalContext.current
    var mouth by remember { mutableStateOf(VideoPrefs.mouthInVideo(context)) }
    val g = RigSession.geometry
    Page {
        Header("Mesh Tools", onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Title("Mesh", "Tools")
            Text("Model ko saaf karo, mesh errors fix karo.", color = Muted, fontSize = 12.sp)
            Panel(Modifier.fillMaxWidth()) {
                Text("Open model", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Text(if (g == null) "No model is open. Open one on the Home page first." else "${RigSession.joints.size} joints in the current rig.", color = Muted, fontSize = 12.sp)
            }
            Panel(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Mouth interior in videos", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        Text("Teeth, tongue and the dark mouth cavity inside a rigged face. Off by default for videos made by Claude. Exporting a GLB has its own choice.", color = Muted, fontSize = 12.sp)
                    }
                    Switch(mouth, { mouth = it; VideoPrefs.setMouthInVideo(context, it) })
                }
            }
            listOf(
                "Separate mesh" to "Split overlapping parts into their own meshes",
                "Seam fix" to "Close seam gaps and join them smoothly",
                "Hole fix" to "Find small holes and fill them",
                "Separate teeth" to "Teeth as their own mesh"
            ).forEach { (t, s) ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.7f)).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(t, color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                        Text(s, color = Muted, fontSize = 12.sp)
                    }
                    Text("Soon", color = Muted, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.background(Color(0xFFEEF3FC), RoundedCornerShape(50)).padding(horizontal = 12.dp, vertical = 5.dp))
                }
            }
            Text("“Soon” means it is not built yet. Nothing here pretends to work.", color = Muted, fontSize = 11.sp)
            Spacer(Modifier.height(8.dp))
        }
        OxNavBar("", onNav)
    }
}
