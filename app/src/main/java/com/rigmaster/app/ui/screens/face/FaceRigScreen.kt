package com.rigmaster.app.ui.screens.face

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.core.rigging.FaceSettings
import com.rigmaster.app.core.rigging.Joint
import com.rigmaster.app.core.rigging.RigSession
import com.rigmaster.app.core.rigging.Skinning
import com.rigmaster.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val icons: Map<String, ImageVector> = mapOf(
    "Eyes" to Icons.Filled.Visibility, "Ears" to Icons.Filled.Hearing, "Nose" to Icons.Filled.Air,
    "Mouth" to Icons.Filled.Mood, "Eyebrows" to Icons.Filled.Remove, "Jaw" to Icons.Filled.Face
)

private val labels = listOf(
    "Eye_L" to "Eye_L", "Ear_L" to "Ear_L", "BrowMid_R" to "Brow_R", "Nose" to "Nose",
    "UpperLip" to "Mouth", "Cheek_R" to "Cheek", "JawTip" to "Jaw"
)

@Composable
fun FaceRigScreen(onBack: () -> Unit, onDone: () -> Unit) {
    val geometry = RigSession.geometry
    var joints by remember { mutableStateOf(RigSession.joints) }
    val settings = remember { mutableStateMapOf<String, Int>().apply { FaceSettings.groups.forEach { put(it, FaceSettings.values[it] ?: 50) } } }
    val hidden = remember { mutableStateListOf<String>() }
    var showRig by remember { mutableStateOf(true) }
    var side by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf(-1) }
    var current by remember { mutableStateOf<Expression?>(null) }
    var weights by remember { mutableStateOf<Pair<ShortArray, FloatArray>?>(null) }
    var failed by remember { mutableStateOf<String?>(null) }
    var preview by remember { mutableStateOf<FacePreview?>(null) }
    val amount = remember { Animatable(0f) }
    var shown by remember { mutableStateOf<Expression?>(null) }
    val scope = rememberCoroutineScope()
    val measurer = rememberTextMeasurer()

    fun refresh() {
        FaceSettings.groups.forEach { FaceSettings.values[it] = settings[it] ?: 50 }
        val g = geometry ?: return
        val now = joints
        scope.launch {
            weights = withContext(Dispatchers.Default) { Skinning.facePreview(g.surface, now) }
        }
    }

    LaunchedEffect(geometry) {
        val g = geometry ?: return@LaunchedEffect
        try {
            preview = withContext(Dispatchers.Default) { FacePreview(g, RigSession.joints) }
            refresh()
        } catch (e: Exception) {
            failed = e.message ?: "The face could not be shown."
        } catch (e: OutOfMemoryError) {
            failed = "Not enough memory to show the face."
        }
    }

    Page {
        Header("Face Rig", onBack)
        if (geometry == null || failed != null) {
            Text(failed ?: "Analyse a model first.", Modifier.padding(16.dp))
            return@Page
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Face Rig", color = Navy, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Control eyes, ears, nose, mouth & more", color = Muted, fontSize = 13.sp)
                }
                Row(
                    Modifier.shadow(3.dp, RoundedCornerShape(20.dp)).background(Color.White, RoundedCornerShape(20.dp))
                        .clickable {
                            joints = RigSession.fitted
                            RigSession.joints = joints
                            refresh()
                        }.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.AutoFixHigh, null, tint = Blue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Auto Rig", color = Blue, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
            }

            Box(
                Modifier.fillMaxWidth().height(380.dp).shadow(3.dp, RoundedCornerShape(24.dp))
                    .clip(RoundedCornerShape(24.dp)).background(Color(0xFFEAF2FF))
                    .border(BorderStroke(1.dp, Color(0xFFBFD6FF)), RoundedCornerShape(24.dp))
            ) {
                val p = preview
                val w = weights
                if (p == null || w == null) {
                    CircularProgressIndicator(Modifier.align(Alignment.Center), color = Blue)
                } else {
                    val head = joints.indexOfFirst { it.name == "Head" }
                    val degrees = if (side) 90f else 0f
                    val pose = remember(current, joints, amount.value) {
                        (shown ?: current)?.deltas(joints, p.headHeight, amount.value)
                    }
                    var screenScale = 1f
                    val latestJoints by rememberUpdatedState(joints)
                    Canvas(
                        Modifier.fillMaxSize().pointerInput(p, side) {
                            var grabbed = -1
                            detectDragGestures(
                                onDragStart = { at ->
                                    var best = -1
                                    var distance = 56f
                                    latestJoints.forEachIndexed { i, j ->
                                        if (!j.face || FaceSettings.groupOf(j.name) in hidden) return@forEachIndexed
                                        val (x, y) = p.project(j.x, j.y, j.z, size.width.toFloat(), size.height.toFloat(), degrees, screenScale)
                                        val d = (Offset(x, y) - at).getDistance()
                                        if (d < distance) { distance = d; best = i }
                                    }
                                    grabbed = best
                                    selected = best
                                },
                                onDragEnd = { if (grabbed >= 0) { RigSession.joints = joints; refresh() } },
                                onDragCancel = { grabbed = -1 }
                            ) { change, amountMoved ->
                                if (grabbed < 0) return@detectDragGestures
                                change.consume()
                                val moved = joints[grabbed]
                                val mirror = when {
                                    moved.name.endsWith("_L") -> moved.name.dropLast(1) + "R"
                                    moved.name.endsWith("_R") -> moved.name.dropLast(1) + "L"
                                    else -> null
                                }
                                val across = -amountMoved.x / screenScale
                                val up = -amountMoved.y / screenScale
                                joints = joints.mapIndexed { i, j ->
                                    when {
                                        i == grabbed -> if (side) j.copy(z = j.z - across, y = j.y + up) else j.copy(x = j.x + across, y = j.y + up)
                                        j.name == mirror -> if (side) j.copy(z = j.z - across, y = j.y + up) else j.copy(x = j.x - across, y = j.y + up)
                                        else -> j
                                    }
                                }
                            }
                        }
                    ) {
                        val (ids, values) = w
                        val deltas = pose
                        screenScale = 1f
                        drawIntoCanvas { canvas ->
                            screenScale = p.draw(canvas.nativeCanvas, size.width, size.height, degrees, 1f) { point, out ->
                                if (deltas != null) for (k in 0..3) {
                                    val weight = values[point * 4 + k]
                                    if (weight <= 0f) continue
                                    val d = deltas[ids[point * 4 + k].toInt()]
                                    out[0] += d[0] * weight; out[1] += d[1] * weight; out[2] += d[2] * weight
                                }
                            }
                        }
                        if (showRig && head >= 0) {
                            fun at(i: Int): Offset {
                                val j = joints[i]
                                val d = deltas?.get(i)
                                val (x, y) = p.project(
                                    j.x + (d?.get(0) ?: 0f), j.y + (d?.get(1) ?: 0f), j.z + (d?.get(2) ?: 0f),
                                    size.width, size.height, degrees, screenScale
                                )
                                return Offset(x, y)
                            }
                            joints.forEachIndexed { i, j ->
                                if (!j.face || FaceSettings.groupOf(j.name) in hidden || j.parent < 0) return@forEachIndexed
                                if (j.name == "JawTip" || j.name == "LowerLip") drawLine(Color(0xFF2F7BFF), at(j.parent), at(i), 2.dp.toPx())
                            }
                            joints.forEachIndexed { i, j ->
                                if (!j.face || FaceSettings.groupOf(j.name) in hidden) return@forEachIndexed
                                val c = at(i)
                                val chosen = i == selected
                                drawCircle(Color.White, if (chosen) 9.dp.toPx() else 6.dp.toPx(), c)
                                drawCircle(if (chosen) Color(0xFFFFC107) else Blue, if (chosen) 7.dp.toPx() else 4.dp.toPx(), c)
                            }
                            for ((joint, text) in labels) {
                                val i = joints.indexOfFirst { it.name == joint }
                                if (i < 0 || FaceSettings.groupOf(joints[i].name) in hidden) continue
                                val c = at(i)
                                val layout = measurer.measure(text, TextStyle(color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium))
                                val pad = 6.dp.toPx()
                                val sideSign = if (c.x < size.width / 2) -1f else 1f
                                val x = (c.x + sideSign * 46.dp.toPx() - layout.size.width / 2).coerceIn(4f, size.width - layout.size.width - pad * 2 - 4f)
                                val y = (c.y - 30.dp.toPx()).coerceIn(4f, size.height - layout.size.height - pad - 4f)
                                drawLine(
                                    Color(0x994A78D8), c, Offset(x + layout.size.width / 2 + pad, y + layout.size.height + pad), 1.5.dp.toPx()
                                )
                                drawRoundRect(
                                    Color(0xCC4A78D8), Offset(x, y), Size(layout.size.width + pad * 2, layout.size.height + pad),
                                    androidx.compose.ui.geometry.CornerRadius(8.dp.toPx())
                                )
                                drawText(layout, topLeft = Offset(x + pad, y + pad / 2))
                            }
                        }
                    }
                }
                Row(Modifier.align(Alignment.TopEnd).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        Modifier.background(Blue, RoundedCornerShape(20.dp)).padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Show Rig", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Spacer(Modifier.width(8.dp))
                        Switch(
                            showRig, { showRig = it }, Modifier.height(24.dp),
                            colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF4F95FF), checkedThumbColor = Color.White)
                        )
                    }
                }
                Row(
                    Modifier.align(Alignment.BottomStart).padding(12.dp).background(Color.White, RoundedCornerShape(16.dp))
                        .clickable { side = !side }.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.CenterFocusStrong, null, tint = Blue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (side) "Side View" else "Front View", color = Navy, fontSize = 13.sp)
                }
                Row(
                    Modifier.align(Alignment.BottomEnd).padding(12.dp).background(Color.White, RoundedCornerShape(16.dp))
                        .clickable { side = false; current = null; shown = null; selected = -1 }
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Refresh, null, tint = Blue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Reset View", color = Blue, fontSize = 13.sp)
                }
            }

            Panel(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).background(Color(0xFFE3EEFF), RoundedCornerShape(12.dp)), Alignment.Center) {
                        Icon(Icons.Filled.Tune, null, tint = Blue)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Rig Controls", color = Navy, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("How far each part reaches (50 = fitted)", color = Muted, fontSize = 12.sp)
                    }
                    TextButton(onClick = {
                        FaceSettings.groups.forEach { settings[it] = 50 }
                        refresh()
                    }) { Text("Reset All", color = Blue, fontWeight = FontWeight.Bold) }
                }
                for (group in FaceSettings.groups) {
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(icons.getValue(group), null, tint = Blue, modifier = Modifier.size(24.dp))
                        Text(group, Modifier.width(78.dp).padding(start = 10.dp), color = Navy, fontSize = 15.sp)
                        Slider(
                            (settings[group] ?: 50).toFloat(), { settings[group] = it.toInt() },
                            Modifier.weight(1f), valueRange = 10f..100f,
                            onValueChangeFinished = { refresh() },
                            colors = SliderDefaults.colors(thumbColor = Blue, activeTrackColor = Blue, inactiveTrackColor = Color(0xFFD5E3FA))
                        )
                        Box(Modifier.width(44.dp).background(Color(0xFFE3EEFF), RoundedCornerShape(10.dp)).padding(vertical = 4.dp), Alignment.Center) {
                            Text("${settings[group] ?: 50}", color = Blue, fontWeight = FontWeight.Bold)
                        }
                        Icon(
                            if (group in hidden) Icons.Filled.VisibilityOff else Icons.Filled.Visibility, "Show or hide",
                            tint = Muted, modifier = Modifier.padding(start = 8.dp).size(22.dp).clickable {
                                if (group in hidden) hidden.remove(group) else hidden.add(group)
                            }
                        )
                    }
                }
            }

            Panel(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(44.dp).background(Color(0xFFE3EEFF), RoundedCornerShape(12.dp)), Alignment.Center) {
                        Icon(Icons.Filled.Mood, null, tint = Blue)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("All Expressions", color = Navy, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text("Tap to preview instantly", color = Muted, fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(10.dp))
                for (row in Expression.all.chunked(3)) {
                    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (e in row) {
                            val on = current === e
                            Column(
                                Modifier.weight(1f).height(64.dp).clip(RoundedCornerShape(14.dp))
                                    .background(if (on) Color(0xFFD6E6FF) else Color.White)
                                    .border(BorderStroke(if (on) 2.dp else 1.dp, if (on) Blue else Color(0xFFD5E3FA)), RoundedCornerShape(14.dp))
                                    .clickable {
                                        current = if (on) null else e
                                        if (current != null) shown = e
                                        scope.launch {
                                            if (current != null) { amount.snapTo(0f); amount.animateTo(1f) }
                                            else { amount.animateTo(0f); shown = null }
                                        }
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                            ) {
                                Text(e.emoji, fontSize = 22.sp)
                                Text(e.name, color = Navy, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
        Row(Modifier.fillMaxWidth().padding(14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.weight(1f).height(54.dp).clip(RoundedCornerShape(16.dp)).background(Color.White)
                    .border(BorderStroke(1.dp, Color(0xFFBFD6FF)), RoundedCornerShape(16.dp))
                    .clickable {
                        joints = RigSession.fitted
                        RigSession.joints = joints
                        FaceSettings.groups.forEach { settings[it] = 50 }
                        current = null; shown = null
                        refresh()
                    },
                contentAlignment = Alignment.Center
            ) { Text("Reset Rig", color = Blue, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
            Box(
                Modifier.weight(1.3f).height(54.dp).clip(RoundedCornerShape(16.dp)).background(ButtonBrush)
                    .clickable {
                        RigSession.joints = joints
                        FaceSettings.groups.forEach { FaceSettings.values[it] = settings[it] ?: 50 }
                        onDone()
                    },
                contentAlignment = Alignment.Center
            ) { Text("Apply Rig", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp) }
        }
    }
}
