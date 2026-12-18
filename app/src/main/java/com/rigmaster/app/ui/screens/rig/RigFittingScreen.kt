package com.rigmaster.app.ui.screens.rig

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.core.rigging.Joint
import com.rigmaster.app.core.rigging.RigEngine
import com.rigmaster.app.core.rigging.RigSession
import com.rigmaster.app.ui.components.*

/** Name of the same joint on the other side of the body, if there is one. */
private fun mirrorName(name: String) = when {
    "Left" in name -> name.replace("Left", "Right")
    "Right" in name -> name.replace("Right", "Left")
    else -> null
}

@Composable
fun RigFittingScreen(onBack: () -> Unit, onDone: () -> Unit) {
    val geometry = RigSession.geometry
    var joints by remember { mutableStateOf(RigSession.joints) }
    var selected by remember { mutableStateOf(-1) }
    var side by remember { mutableStateOf(false) }
    var mirror by remember { mutableStateOf(true) }

    Page {
        Header("Rig Fitting", onBack)
        if (geometry == null) {
            Text("Analyse a model first.", Modifier.padding(16.dp))
            return@Page
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                joints.getOrNull(selected)?.name ?: "Drag a joint to move it",
                color = Navy, fontWeight = FontWeight.Bold, fontSize = 18.sp
            )
            SkeletonCanvas(
                geometry, joints, side, selected, Modifier.fillMaxWidth().weight(1f),
                onSelect = { selected = it },
                onDrag = { dx, dy ->
                    val moved = joints.getOrNull(selected) ?: return@SkeletonCanvas
                    val other = if (mirror && !side) mirrorName(moved.name) else null
                    fun shift(j: Joint, x: Float) =
                        if (side) j.copy(z = j.z + x, y = j.y + dy) else j.copy(x = j.x + x, y = j.y + dy)
                    joints = joints.mapIndexed { i, j ->
                        when {
                            i == selected -> shift(j, dx)
                            j.name == other -> shift(j, -dx)
                            else -> j
                        }
                    }
                    RigSession.joints = joints
                }
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!side, { side = false }, { Text("Front") })
                FilterChip(side, { side = true }, { Text("Side") })
                FilterChip(mirror, { mirror = !mirror }, { Text("Mirror") })
                TextButton(onClick = {
                    joints = RigSession.fitted
                    RigSession.joints = joints
                }) { Text("Reset") }
            }
            GradientButton(if (joints.any { it.face }) "Next: Face Rig" else "Apply Rig", onClick = onDone)
            Spacer(Modifier.height(10.dp))
        }
    }
}
