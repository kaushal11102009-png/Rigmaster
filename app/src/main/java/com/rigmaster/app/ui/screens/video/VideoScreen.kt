package com.rigmaster.app.ui.screens.video

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.core.animation.BodyClips
import com.rigmaster.app.core.relay.LocalJobs
import com.rigmaster.app.ui.components.*
import org.json.JSONArray
import org.json.JSONObject

@Composable
fun VideoScreen(onNav: (String) -> Unit) {
    val context = LocalContext.current
    var topic by remember { mutableStateOf("") }
    var query by remember { mutableStateOf("") }
    var source by remember { mutableStateOf("any") }
    var prop by remember { mutableStateOf("") }
    val picked = remember { mutableStateListOf("Idle") }
    var vertical by remember { mutableStateOf(true) }
    var hd by remember { mutableStateOf(false) }
    var seconds by remember { mutableStateOf(10f) }
    var background by remember { mutableStateOf("white") }
    var turntable by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val busy by LocalJobs.running.collectAsState()

    Page {
        Header("Make Video")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Title("Make", "Video")
            Text("The phone finds the model, rigs it, checks the rig and records an MP4. Nothing is sent to an AI for this.", color = Muted, fontSize = 14.sp)
            Panel(Modifier.fillMaxWidth()) {
                Text("Video topic", color = Navy, fontWeight = FontWeight.Bold)
                OutlinedTextField(topic, { topic = it; error = null }, Modifier.fillMaxWidth(), placeholder = { Text("For example: Gravity") }, singleLine = true)
                Text("Model to use", color = Navy, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                OutlinedTextField(query, { query = it; error = null }, Modifier.fillMaxWidth(), placeholder = { Text("Search words, like boy or robot") }, singleLine = true)
                Text("Object in the right hand (optional)", color = Navy, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                OutlinedTextField(prop, { prop = it }, Modifier.fillMaxWidth(), placeholder = { Text("For example: mango") }, singleLine = true)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("any" to "Any library", "grab3d" to "Grab3D", "mint" to "Mint", "toxsam" to "ToxSam", "mine" to "My models").forEach { (k, l) -> OxChip(l, source == k) { source = k } }
                }
            }
            Panel(Modifier.fillMaxWidth()) {
                Text("Animation", color = Navy, fontWeight = FontWeight.Bold)
                Text("Pick one or more. They play one after another.", color = Muted, fontSize = 12.sp)
                Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BodyClips.names().forEach { n ->
                        OxChip(n, n in picked) { if (n in picked) picked.remove(n) else picked.add(n) }
                    }
                }
            }
            Panel(Modifier.fillMaxWidth()) {
                Text("Shape", color = Navy, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    OxChip("Vertical 9:16", vertical) { vertical = true }
                    OxChip("Wide 16:9", !vertical) { vertical = false }
                    OxChip("720p", !hd) { hd = false }
                    OxChip("1080p", hd) { hd = true }
                }
                Row {
                    Text("Length", color = Navy, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).padding(top = 10.dp))
                    Text("${seconds.toInt()} s", color = Blue, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 10.dp))
                }
                Slider(seconds, { seconds = it }, valueRange = 5f..30f, steps = 4)
                Text("Background", color = Navy, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                    listOf("white" to "White", "green" to "Green screen", "black" to "Black").forEach { (k, l) -> OxChip(l, background == k) { background = k } }
                }
                Row(Modifier.padding(top = 6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("Slowly turn the camera around", Modifier.weight(1f), color = Navy)
                    Switch(turntable, { turntable = it })
                }
            }
            error?.let { Text(it, color = Color(0xFFC62828), fontSize = 13.sp) }
            if (busy != null) Text("A job is already running. Watch it on the Jobs page.", color = Muted, fontSize = 13.sp)
            GradientButton(if (busy != null) "Working…" else "Generate Video", enabled = busy == null && (query.isNotBlank() || source == "mine")) {
                try {
                    val p = JSONObject().put("model_query", query.trim().ifBlank { "my character" }).put("model_source", source)
                        .put("animations", JSONArray(picked.toList())).put("seconds", seconds.toInt())
                        .put("orientation", if (vertical) "vertical" else "wide").put("resolution", if (hd) "1080p" else "720p")
                        .put("background", background).put("camera", if (turntable) "turntable" else "fixed")
                    if (prop.isNotBlank()) p.put("prop_query", prop.trim())
                    LocalJobs.start(context, "video", topic.trim().ifBlank { query.trim() }, p)
                    onNav("jobs")
                } catch (e: IllegalArgumentException) { error = e.message } catch (e: IllegalStateException) { error = e.message }
            }
            if (query.isBlank() && source != "mine") Text("Type which model to search for.", color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(8.dp))
        }
        OxNavBar("video", onNav)
    }
}
