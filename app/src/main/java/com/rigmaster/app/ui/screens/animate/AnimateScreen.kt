package com.rigmaster.app.ui.screens.animate

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.core.animation.AnimClip
import com.rigmaster.app.core.animation.BodyClips
import com.rigmaster.app.core.animation.PreviewMesh
import com.rigmaster.app.core.animation.Skeleton
import com.rigmaster.app.core.rigging.RigEngine
import com.rigmaster.app.core.rigging.RigSession
import com.rigmaster.app.ui.components.*
import com.rigmaster.app.ui.screens.face.FaceClips
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Plays the body and face animations on the rigged model, so the rig is seen moving before it is exported. */
@Composable
fun AnimateScreen(onBack: () -> Unit, onDone: () -> Unit) {
    val geometry = RigSession.geometry
    val joints = RigSession.joints
    var mesh by remember { mutableStateOf<Previews?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val skeleton = remember(joints) { Skeleton(joints) }
    val body = remember(joints, geometry) { if (geometry == null) emptyList() else BodyClips.build(joints, geometry.hi[1] - geometry.lo[1]) }
    val face = remember(joints, geometry) {
        if (geometry == null) emptyList() else FaceClips.build(joints, FaceClips.headHeight(geometry.hi[1], joints))
    }
    var bodyPick by remember { mutableStateOf(if (body.isNotEmpty()) 0 else -1) }
    var facePick by remember { mutableStateOf(-1) }
    var playing by remember { mutableStateOf(true) }
    var faceView by remember { mutableStateOf(false) }
    var yaw by remember { mutableStateOf(0f) }
    var time by remember { mutableStateOf(0f) }
    var mouthOn by remember { mutableStateOf(com.rigmaster.app.core.rigging.MouthInterior.enabled) }

    LaunchedEffect(geometry, joints, mouthOn) {
        if (geometry == null) return@LaunchedEffect
        com.rigmaster.app.core.rigging.MouthInterior.enabled = mouthOn
        mesh = null
        try {
            mesh = withContext(Dispatchers.Default) {
                val (ids, w) = RigEngine.surfaceWeights(geometry, joints)
                val built = PreviewMesh.build(geometry, joints, ids, w)
                // Face view shows only the head, so it can afford a much finer copy of it (sharper painted detail).
                val faceBuilt = PreviewMesh.build(geometry, joints, ids, w, maxTriangles = 80_000, headDetail = 0.65f, headOnly = true)
                val pictures = decodeTextures(built)
                Previews(Renderer(built, pictures), Renderer(faceBuilt, pictures))
            }
        } catch (e: Exception) {
            error = e.message ?: "Could not prepare the preview."
        } catch (e: OutOfMemoryError) {
            error = "Not enough memory for the preview."
        }
    }
    LaunchedEffect(playing) {
        var last = 0L
        while (playing) {
            androidx.compose.runtime.withFrameNanos { now ->
                if (last != 0L) time += min((now - last) / 1e9f, 0.1f)
                last = now
            }
        }
    }

    Page {
        Header("Animate", onBack)
        Column(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(18.dp)).background(Color.White)
                    .pointerInput(Unit) { detectDragGestures { _, d -> yaw += d.x * 0.5f } },
                contentAlignment = Alignment.Center
            ) {
                val m = mesh
                if (geometry != null && m != null) {
                    Canvas(Modifier.fillMaxSize()) {
                        val clips = ArrayList<AnimClip>()
                        val times = ArrayList<Float>()
                        body.getOrNull(bodyPick)?.let { clips.add(it); times.add(time) }
                        face.getOrNull(facePick)?.let { clips.add(it); times.add(time) }
                        skeleton.pose(clips, times)
                        drawIntoCanvas { c ->
                            (if (faceView) m.face else m.body).draw(c.nativeCanvas, size.width, size.height, yaw, faceView, geometry.lo[1], geometry.hi[1], joints, skeleton)
                        }
                    }
                } else if (error != null) {
                    Text(error!!, color = Color(0xFFC62828), modifier = Modifier.padding(16.dp))
                } else {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator()
                        Spacer(Modifier.height(8.dp))
                        Text("Preparing preview…", color = Muted, fontSize = 13.sp)
                    }
                }
            }
            if (body.isNotEmpty()) {
                Label("Body")
                Chips(listOf("None") + body.map { it.name }, bodyPick + 1) { bodyPick = it - 1; time = 0f }
            }
            if (face.isNotEmpty()) {
                Label("Face")
                Chips(listOf("None") + face.map { it.name }, facePick + 1) { facePick = it - 1; time = 0f }
            }
            if (body.isEmpty() && face.isEmpty()) {
                Text("This rig has no animations to play yet.", color = Muted, fontSize = 13.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill(if (playing) "Pause" else "Play", true) { playing = !playing }
                Pill(if (faceView) "Face view" else "Full body", false) { faceView = !faceView }
                Pill(if (mouthOn) "Mouth: on" else "Mouth: off", false) { mouthOn = !mouthOn }
                            }
        }
        GradientButton("Continue to export", Modifier.padding(16.dp)) { onDone() }
    }
}

@Composable
private fun Label(text: String) = Text(text, color = Navy, fontWeight = FontWeight.Bold, fontSize = 13.sp)

@Composable
private fun Chips(items: List<String>, selected: Int, onPick: (Int) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items.forEachIndexed { i, name ->
            val on = i == selected
            Text(
                name, color = if (on) Color.White else Navy, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Blue else Color.White)
                    .clickable { onPick(i) }.padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }
}

@Composable
private fun Pill(text: String, play: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color.White).clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (play) Icon(if (text == "Pause") Icons.Filled.Pause else Icons.Filled.PlayArrow, null, tint = Blue, modifier = Modifier.size(18.dp))
        if (play) Spacer(Modifier.width(4.dp))
        Text(text, color = Navy, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
    }
}

private class Previews(val body: Renderer, val face: Renderer)

/** Skins the preview mesh and paints it far to near; textured layers use the model's own picture. */
private class Renderer(val mesh: PreviewMesh, bitmaps: Map<ByteArray, Bitmap?>) {
    private class Slot(val layer: PreviewMesh.Layer, val bitmap: Bitmap?) {
        val n = layer.count
        val sx = FloatArray(n)
        val sy = FloatArray(n)
        val depth = FloatArray(n)
        val tris = layer.triangles.size / 3
        val keys = LongArray(tris)
        val verts = FloatArray(tris * 6)
        val tex = FloatArray(if (bitmap != null && layer.uv != null) tris * 6 else 0)
        val colours = IntArray(if (tex.isEmpty()) tris * 3 else 0)
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
            if (bitmap != null) shader = BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
    }

    private val slots = mesh.layers.map { Slot(it, it.image?.let { img -> bitmaps[img] }) }
    private val shadow = android.graphics.Paint().apply { color = 0x22061542; isAntiAlias = true }
    private val light = floatArrayOf(0.35f, 0.55f, 0.75f).let { l -> val n = sqrt(l[0] * l[0] + l[1] * l[1] + l[2] * l[2]); floatArrayOf(l[0] / n, l[1] / n, l[2] / n) }

    fun draw(
        canvas: android.graphics.Canvas, w: Float, h: Float, yaw: Float, faceView: Boolean,
        floor: Float, top: Float, joints: List<com.rigmaster.app.core.rigging.Joint>, skeleton: Skeleton
    ) {
        mesh.skin(skeleton)
        val a = Math.toRadians(yaw.toDouble())
        val s = sin(a).toFloat()
        val c = cos(a).toFloat()
        val height = top - floor
        val centreX: Float
        val centreY: Float
        val scale: Float
        if (faceView) {
            val hh = FaceClips.headHeight(top, joints).takeIf { it > 0f } ?: height * 0.25f
            centreY = top - hh / 2
            centreX = joints.firstOrNull { it.name == "JawTip" }?.x ?: 0f
            scale = min(w / (hh * 1.2f), h / (hh * 1.3f))
        } else {
            centreY = floor + height * 0.65f
            centreX = joints.firstOrNull { it.name == "Hips" }?.x ?: 0f
            scale = min(w / (height * 0.9f), h / (height * 1.4f))
        }
        if (!faceView) {
            val gy = h / 2 - (floor - centreY) * scale
            canvas.drawOval(w / 2 - height * scale * 0.22f, gy - 8f, w / 2 + height * scale * 0.22f, gy + 8f, shadow)
        }
        for (slot in slots) {
            val posed = slot.layer.posed
            var minD = Float.MAX_VALUE
            var maxD = -Float.MAX_VALUE
            for (i in 0 until slot.n) {
                val x = posed[i * 3] - centreX
                val y = posed[i * 3 + 1]
                val z = posed[i * 3 + 2]
                // Seen from the front (+Z), the model's left (+X) is on the left of the screen.
                slot.sx[i] = w / 2 - (x * c - z * s) * scale
                slot.sy[i] = h / 2 - (y - centreY) * scale
                val d = x * s + z * c
                slot.depth[i] = d
                minD = min(minD, d); maxD = max(maxD, d)
            }
            val range = max(maxD - minD, 1e-6f)
            val t = slot.layer.triangles
            for (k in 0 until slot.tris) {
                val d = (slot.depth[t[k * 3]] + slot.depth[t[k * 3 + 1]] + slot.depth[t[k * 3 + 2]]) / 3f
                slot.keys[k] = (((d - minD) / range * 1_000_000f).toLong() shl 32) or k.toLong()
            }
            java.util.Arrays.sort(slot.keys)
            val textured = slot.tex.isNotEmpty()
            val bw = slot.bitmap?.width ?: 1
            val bh = slot.bitmap?.height ?: 1
            val uv = slot.layer.uv
            for (n in 0 until slot.tris) {
                val k = (slot.keys[n] and 0xFFFFFFFFL).toInt()
                for (m in 0..2) {
                    val v = t[k * 3 + m]
                    slot.verts[(n * 3 + m) * 2] = slot.sx[v]
                    slot.verts[(n * 3 + m) * 2 + 1] = slot.sy[v]
                    if (textured && uv != null) {
                        slot.tex[(n * 3 + m) * 2] = uv[v * 2] * bw
                        slot.tex[(n * 3 + m) * 2 + 1] = uv[v * 2 + 1] * bh
                    }
                }
                if (!textured) {
                    val a0 = t[k * 3]; val b0 = t[k * 3 + 1]; val c0 = t[k * 3 + 2]
                    val ux = posed[b0 * 3] - posed[a0 * 3]; val uy = posed[b0 * 3 + 1] - posed[a0 * 3 + 1]; val uz = posed[b0 * 3 + 2] - posed[a0 * 3 + 2]
                    val vx = posed[c0 * 3] - posed[a0 * 3]; val vy = posed[c0 * 3 + 1] - posed[a0 * 3 + 1]; val vz = posed[c0 * 3 + 2] - posed[a0 * 3 + 2]
                    var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
                    val len = sqrt(nx * nx + ny * ny + nz * nz)
                    val shade = if (len < 1e-12f) 0.8f else {
                        nx /= len; ny /= len; nz /= len
                        0.55f + 0.45f * kotlin.math.abs(nx * light[0] + ny * light[1] + nz * light[2])
                    }
                    for (m in 0..2) {
                        val v = t[k * 3 + m]
                        val col = slot.layer.colors?.get(v) ?: slot.layer.fill
                        slot.colours[n * 3 + m] = (255 shl 24) or (((col shr 16 and 255) * shade).toInt() shl 16) or
                            (((col shr 8 and 255) * shade).toInt() shl 8) or ((col and 255) * shade).toInt()
                    }
                }
            }
            canvas.drawVertices(
                android.graphics.Canvas.VertexMode.TRIANGLES, slot.tris * 6, slot.verts, 0,
                if (textured) slot.tex else null, 0, if (textured) null else slot.colours, 0, null, 0, 0, slot.paint
            )
        }
    }
}

/** Decodes each distinct texture once, at most 2048 pixels on the long side. */
private fun decodeTextures(mesh: PreviewMesh): Map<ByteArray, Bitmap?> {
    val out = HashMap<ByteArray, Bitmap?>()
    for (layer in mesh.layers) {
        val img = layer.image ?: continue
        if (out.containsKey(img)) continue
        out[img] = try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(img, 0, img.size, bounds)
            var step = 1
            while (max(bounds.outWidth, bounds.outHeight) / step > 2048) step *= 2
            BitmapFactory.decodeByteArray(img, 0, img.size, BitmapFactory.Options().apply { inSampleSize = step })
        } catch (e: Exception) { null }
    }
    return out
}
