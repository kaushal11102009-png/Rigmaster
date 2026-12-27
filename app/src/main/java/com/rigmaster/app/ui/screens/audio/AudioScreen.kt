package com.rigmaster.app.ui.screens.audio

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.core.audio.AudioStore
import com.rigmaster.app.ui.components.*

@Composable
fun AudioScreen(onBack: () -> Unit, onVoices: () -> Unit) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf("music") }
    var version by remember { mutableStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    val preview = rememberPreview()
    val items = remember(tab, version) { AudioStore.list(context, tab) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            message = try { val a = AudioStore.import(context, uri, tab); version++; "Added “${a.name}”." } catch (e: Exception) { e.message ?: "Could not add that file." }
        }
    }
    Page {
        Header("Audio Library", onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Title("Audio", "Library")
            Text("Music, sound effects and voice lines for your videos. Add files from your phone; they stay on this phone.", color = Muted, fontSize = 12.sp)
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.9f)).padding(4.dp)) {
                AudioStore.categories.forEach { (id, label) ->
                    val on = id == tab
                    Text(label, Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).then(if (on) Modifier.background(ButtonBrush) else Modifier)
                        .clickable { preview.stop(); tab = id; message = null }.padding(vertical = 9.dp),
                        color = if (on) Color.White else Navy, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            if (tab != "voice") GradientButton("Add ${if (tab == "music") "music" else "a sound effect"}") { picker.launch(arrayOf("audio/*")) }
            else GradientButton("Open ElevenLabs Voice") { onVoices() }
            message?.let { Text(it, color = Muted, fontSize = 12.sp) }
            if (items.isEmpty()) Text(if (tab == "voice") "No voice lines yet. Make one on the ElevenLabs Voice page." else "Nothing here yet. Tap the button to add a file.", color = Muted, fontSize = 13.sp)
            items.forEach { a ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.92f)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(42.dp).background(Blue, CircleShape).clickable { preview.toggle(a.file.path) }, Alignment.Center) {
                        Icon(if (preview.playing == a.file.path) Icons.Filled.Stop else Icons.Filled.PlayArrow, "Play", tint = Color.White)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(a.name, color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1)
                        Text("${AudioStore.mmss(a.seconds)} • ${"%.1f".format(a.file.length() / 1048576.0)} MB", color = Muted, fontSize = 11.sp)
                    }
                    Box(Modifier.size(34.dp).background(Color(0xFFFDE7E7), CircleShape).clickable { if (preview.playing == a.file.path) preview.stop(); a.file.delete(); version++ }, Alignment.Center) {
                        Icon(Icons.Filled.Delete, "Delete", tint = Color(0xFFC62828), modifier = Modifier.size(18.dp))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
