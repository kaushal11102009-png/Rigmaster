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
import com.rigmaster.app.core.animation.Skeleton
import com.rigmaster.app.core.history.HistoryLog
import com.rigmaster.app.core.history.HistoryStore
import com.rigmaster.app.core.history.ModelNote
import com.rigmaster.app.core.history.OutputNote
import com.rigmaster.app.core.importer.ModelStore
import com.rigmaster.app.core.relay.JobRequest
import com.rigmaster.app.core.video.PreviewBuilder
import com.rigmaster.app.core.video.PreviewSet
import com.rigmaster.app.core.video.Segment
import com.rigmaster.app.core.video.VideoMaker
import com.rigmaster.app.core.video.VideoSpec
import com.rigmaster.app.core.TestHooks
import com.rigmaster.app.core.rigging.RigSession
import com.rigmaster.app.ui.components.*
import com.rigmaster.app.ui.screens.face.FaceClips
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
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
    var mesh by remember { mutableStateOf<PreviewSet?>(null) }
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
    var videoDialog by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var videoProgress by remember { mutableStateOf(0f) }
    var videoMessage by remember { mutableStateOf<String?>(null) }
    var videoUri by remember { mutableStateOf<android.net.Uri?>(null) }
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    var mouthOn by remember { mutableStateOf(com.rigmaster.app.core.rigging.MouthInterior.enabled) }

    LaunchedEffect(geometry, joints, mouthOn) {
        if (geometry == null) return@LaunchedEffect
        com.rigmaster.app.core.rigging.MouthInterior.enabled = mouthOn
        mesh = null
        try {
            mesh = withContext(Dispatchers.Default) { PreviewBuilder.build(geometry, joints) }
        } catch (e: Exception) {
            error = e.message ?: "Could not prepare the preview."
        } catch (e: OutOfMemoryError) {
            error = "Not enough memory for the preview."
        }
    }

    fun startVideo(width: Int, height: Int, seconds: Int, background: String) {
        val g = geometry ?: return
        val m = mesh ?: return
        if (exporting) return
        val bodyName = body.getOrNull(bodyPick)?.name
        val faceName = face.getOrNull(facePick)?.name
        val spec = VideoSpec(
            width, height, seconds, JobRequest.colour(background) ?: 0xFFFFFFFF.toInt(), faceView,
            listOf(Segment(bodyName, faceName)), turntable = false
        )
        exporting = true
        videoProgress = 0f
        videoMessage = null
        videoUri = null
        val hid = HistoryStore.newId("v-")
        val modelName = ModelStore.current?.name ?: "Model"
        HistoryLog.start(hid, "you", "video", "Video of $modelName", listOfNotNull(bodyName, faceName).joinToString(" + ").ifBlank { "still pose" } +
            " • $seconds s • ${width}x$height • background $background" + if (faceView) " • face view" else "")
        scope.launch {
            try {
                val r = withContext(Dispatchers.Default) { VideoMaker.render(context, g, joints, m, spec) { videoProgress = it } }
                videoUri = r.uri
                videoMessage = "Saved: ${r.description}"
                HistoryLog.output(hid, OutputNote("video", r.description, r.uri?.toString(), r.bytes))
                HistoryLog.finish(hid, "done")
                android.util.Log.i("RigMaster", "VIDEO_OK ${r.description} ${r.bytes}")
            } catch (e: Exception) {
                videoMessage = "Video failed: ${e.message ?: e.javaClass.simpleName}"
                HistoryLog.finish(hid, "failed", e.message ?: e.javaClass.simpleName)
                android.util.Log.e("RigMaster", "VIDEO_FAIL ${e.message}", e)
            } catch (e: OutOfMemoryError) {
                videoMessage = "Video failed: not enough memory. Try 720p or a shorter video."
                HistoryLog.finish(hid, "failed", "out of memory")
                android.util.Log.e("RigMaster", "VIDEO_FAIL out of memory")
            } finally {
                exporting = false
            }
        }
    }
    LaunchedEffect(mesh) {
        if (TestHooks.video && mesh != null) {
            TestHooks.video = false
            startVideo(360, 640, 1, "white")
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
                        if (exporting) return@Canvas
                        val clips = ArrayList<AnimClip>()
                        val times = ArrayList<Float>()
                        body.getOrNull(bodyPick)?.let { clips.add(it); times.add(time) }
                        face.getOrNull(facePick)?.let { clips.add(it); times.add(time) }
                        skeleton.pose(clips, times)
                        drawIntoCanvas { c ->
                            (if (faceView) m.face else m.body)?.draw(c.nativeCanvas, size.width, size.height, yaw, faceView, geometry.lo[1], geometry.hi[1], joints, skeleton)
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
                Pill("Make video", false) { if (!exporting && mesh != null) videoDialog = true }
            }
            if (exporting) {
                LinearProgressIndicator(progress = { videoProgress }, modifier = Modifier.fillMaxWidth())
                Text("Recording video… ${(videoProgress * 100).toInt()}%", color = Muted, fontSize = 12.sp)
            }
            videoMessage?.let { msg ->
                Text(msg, color = if (msg.startsWith("Saved")) Color(0xFF2E7D32) else Color(0xFFC62828), fontSize = 13.sp)
                videoUri?.let { u ->
                    Pill("Share video", false) {
                        runCatching {
                            context.startActivity(
                                android.content.Intent.createChooser(
                                    android.content.Intent(android.content.Intent.ACTION_SEND).setType("video/mp4")
                                        .putExtra(android.content.Intent.EXTRA_STREAM, u).addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION),
                                    "Share video"
                                )
                            )
                        }
                    }
                }
            }
        }
        GradientButton("Continue to export", Modifier.padding(16.dp), enabled = !exporting) { onDone() }
    }
    if (videoDialog) VideoDialog(
        onDismiss = { videoDialog = false },
        onStart = { vertical, hd, seconds, bg ->
            videoDialog = false
            val (w, h) = VideoSpec.size(vertical, hd)
            startVideo(w, h, seconds, bg)
        }
    )
}

@Composable
private fun VideoDialog(onDismiss: () -> Unit, onStart: (Boolean, Boolean, Int, String) -> Unit) {
    var vertical by remember { mutableStateOf(true) }
    var hd by remember { mutableStateOf(false) }
    var seconds by remember { mutableStateOf(10) }
    var bg by remember { mutableStateOf("white") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Make a video") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Records what you see now (the chosen body and face animation, full body or face view).", fontSize = 13.sp)
                Label("Shape")
                Chips(listOf("Vertical 9:16", "Wide 16:9"), if (vertical) 0 else 1) { vertical = it == 0 }
                Label("Quality")
                Chips(listOf("720p", "1080p"), if (hd) 1 else 0) { hd = it == 1 }
                Label("Length")
                Chips(listOf("5 s", "10 s", "15 s", "30 s"), listOf(5, 10, 15, 30).indexOf(seconds).coerceAtLeast(0)) { seconds = listOf(5, 10, 15, 30)[it] }
                Label("Background")
                Chips(listOf("White", "Green screen"), if (bg == "white") 0 else 1) { bg = if (it == 0) "white" else "green" }
            }
        },
        confirmButton = { TextButton(onClick = { onStart(vertical, hd, seconds, bg) }) { Text("Start") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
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

