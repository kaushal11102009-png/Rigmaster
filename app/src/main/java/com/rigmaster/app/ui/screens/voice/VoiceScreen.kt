package com.rigmaster.app.ui.screens.voice

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import com.rigmaster.app.core.ai.SecureKeys
import com.rigmaster.app.core.ai.VoiceStore
import com.rigmaster.app.core.audio.AudioStore
import com.rigmaster.app.core.library.Http
import com.rigmaster.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

private class Voice(val id: String, val name: String, val category: String, val traits: String, val preview: String?)

@Composable
fun VoiceScreen(onBack: () -> Unit, onMcp: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var account by remember { mutableStateOf<List<Voice>>(emptyList()) }
    var saved by remember { mutableStateOf(VoiceStore.saved(context)) }
    var defaultId by remember { mutableStateOf(VoiceStore.defaultId(context)) }
    var used by remember { mutableStateOf<Long?>(null) }
    var limit by remember { mutableStateOf<Long?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var idText by remember { mutableStateOf("") }
    var line by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var tick by remember { mutableStateOf(0) }
    val preview = rememberPreview()

    suspend fun credits(h: Map<String, String>) {
        runCatching {
            val s = withContext(Dispatchers.IO) { JSONObject(Http.getText("https://api.elevenlabs.io/v1/user/subscription", h)) }
            used = s.getLong("character_count"); limit = s.getLong("character_limit")
        }
    }

    LaunchedEffect(tick) {
        loading = true; error = null
        val key = SecureKeys.get(context, "elevenlabs")
        if (key == null) { error = "Add your ElevenLabs key on the Keys page first."; loading = false; return@LaunchedEffect }
        val h = mapOf("xi-api-key" to key)
        try {
            val v = withContext(Dispatchers.IO) { JSONObject(Http.getText("https://api.elevenlabs.io/v1/voices", h)).getJSONArray("voices") }
            account = (0 until v.length()).map { i ->
                val o = v.getJSONObject(i); val l = o.optJSONObject("labels")
                val traits = listOfNotNull("accent", "gender", "age", "descriptive", "use_case").mapNotNull { l?.optString(it)?.takeIf { s -> s.isNotBlank() } }.joinToString(" • ")
                Voice(o.getString("voice_id"), o.optString("name"), o.optString("category"), traits, o.optString("preview_url").takeIf { it.isNotBlank() && it != "null" })
            }.sortedByDescending { it.category != "premade" }
        } catch (e: Exception) { error = "Could not load the voice list: ${e.message ?: e.javaClass.simpleName}. You can still add a voice by its id below." }
        credits(h)
        loading = false
    }

    val q = query.trim()
    // Saved voices first, then the account's own list, without repeating a voice.
    val all = (saved.map { s -> account.firstOrNull { it.id == s.id } ?: Voice(s.id, s.name, "saved by id", "", null) } + account).distinctBy { it.id }
    val shown = all.filter { q.isBlank() || it.name.contains(q, true) || it.id.contains(q, true) }

    Page {
        Header("ElevenLabs Voice", onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Title("ElevenLabs", "Voice")
            Panel(Modifier.fillMaxWidth().clickable(onClick = onMcp)) {
                Text("Voice is in another ElevenLabs account?", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                Text("Sign in with that account through MCP.", color = Blue, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            OutlinedTextField(query, { query = it }, singleLine = true, placeholder = { Text("Search by voice name or id", fontSize = 14.sp) }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
            if (limit != null) Panel(Modifier.fillMaxWidth()) {
                Text("Credits", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                val left = (limit!! - used!!).coerceAtLeast(0)
                LinearProgressIndicator(progress = { (used!!.toFloat() / limit!!.coerceAtLeast(1)).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(vertical = 8.dp).height(8.dp).clip(CircleShape), color = Blue)
                Text("%,d left of %,d characters (%d%% used)".format(left, limit, (used!! * 100 / limit!!.coerceAtLeast(1))), color = Muted, fontSize = 12.sp)
            }
            Panel(Modifier.fillMaxWidth()) {
                Text("Add a voice by its id", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Text("Paste the voice id. The app checks it (also if I and l are mixed up) and saves it as your default voice.", color = Muted, fontSize = 12.sp)
                Text("Use the id ChatGPT gave", color = Blue, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp).clickable { idText = "nwapqvtcI5BJsBngDRPg" })
                OutlinedTextField(idText, { idText = it.trim() }, singleLine = true, placeholder = { Text("Voice id", fontSize = 14.sp) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), shape = RoundedCornerShape(14.dp))
                Spacer(Modifier.height(6.dp))
                GradientButton("Check and save voice", enabled = !busy && VoiceStore.validId(idText)) {
                    val key = SecureKeys.get(context, "elevenlabs")
                    if (key == null) { note = "Add your ElevenLabs key on the Keys page first."; return@GradientButton }
                    busy = true; note = null
                    scope.launch {
                        try {
                            val found = withContext(Dispatchers.IO) {
                                // First by reading the voice; if the key may not read voices, by a tiny test line.
                                runCatching { VoiceStore.lookup(key, idText) }.getOrNull()
                                    ?: VoiceStore.verifyBySpeaking(key, idText, File(context.cacheDir, "voice-test.mp3"))?.let { com.rigmaster.app.core.ai.SavedVoice(it, "My voice") }
                            }
                            if (found == null) note = "This id did not work with your key. Check the id, or Text to Speech access on the key."
                            else {
                                VoiceStore.save(context, found.id, found.name); saved = VoiceStore.saved(context)
                                VoiceStore.setDefault(context, found.id); defaultId = found.id
                                note = "Saved “${found.name}” and made it your default voice."; idText = ""
                                credits(mapOf("xi-api-key" to key))
                            }
                        } catch (e: Exception) { note = "Could not save: ${e.message ?: e.javaClass.simpleName}" }
                        busy = false
                    }
                }
            }
            note?.let { Text(it, color = if (it.startsWith("Saved")) Color(0xFF1FA463) else Color(0xFFC62828), fontSize = 13.sp) }
            val dv = all.firstOrNull { it.id == defaultId }
            Panel(Modifier.fillMaxWidth()) {
                Text("Hear a line", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Text(if (dv == null) "Pick a default voice below first." else "Voice: ${dv.name}. This uses your credits (one per character).", color = Muted, fontSize = 12.sp)
                OutlinedTextField(line, { line = it.take(300) }, placeholder = { Text("Type a short Hindi line", fontSize = 14.sp) }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp), shape = RoundedCornerShape(14.dp))
                Spacer(Modifier.height(6.dp))
                GradientButton("Make and play", enabled = !busy && dv != null && line.isNotBlank()) {
                    val key = SecureKeys.get(context, "elevenlabs") ?: return@GradientButton
                    busy = true; note = null
                    scope.launch {
                        try {
                            val f = File(AudioStore.dir(context, "voice"), "${dv!!.name.take(20).replace(Regex("[^\\p{L}\\p{N}]"), "_")}-${System.currentTimeMillis() / 1000}.mp3")
                            withContext(Dispatchers.IO) { VoiceStore.speak(key, dv.id, line.trim(), f) }
                            preview.toggle(f.path); note = "Saved in Audio Library → Voices."
                            credits(mapOf("xi-api-key" to key))
                        } catch (e: Exception) { note = "Could not make speech: ${e.message ?: e.javaClass.simpleName}" }
                        busy = false
                    }
                }
            }
            when {
                loading -> Text("Loading voices…", color = Muted, fontSize = 13.sp)
                else -> {
                    error?.let { Column { Text(it, color = Color(0xFFC62828), fontSize = 13.sp); Text("Retry", color = Blue, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp).clickable { tick++ }) } }
                    if (shown.isEmpty()) Text(if (all.isEmpty()) "No voices yet. Add one by its id above." else "No voice matches “$query”.", color = Muted, fontSize = 13.sp)
                    else Text("${shown.size} voice" + if (shown.size == 1) "" else "s", color = Muted, fontSize = 12.sp)
                    shown.forEach { v ->
                        val isDefault = v.id == defaultId
                        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.92f)).padding(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(44.dp).background(Blue, CircleShape), Alignment.Center) { Text(v.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp) }
                                Spacer(Modifier.width(10.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(v.name, color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 1)
                                    Text(listOf(v.category, v.traits).filter { it.isNotBlank() }.joinToString(" • "), color = Muted, fontSize = 11.sp, maxLines = 2)
                                    Text(v.id, color = Muted, fontSize = 10.sp, maxLines = 1)
                                }
                                if (v.preview != null) Box(Modifier.size(42.dp).background(Blue, CircleShape).clickable { preview.toggle(v.preview) }, Alignment.Center) {
                                    Icon(if (preview.playing == v.preview) Icons.Filled.Stop else Icons.Filled.PlayArrow, "Play", tint = Color.White)
                                }
                            }
                            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(if (isDefault) "Default voice" else "Make default", color = if (isDefault) Color(0xFF1FA463) else Blue, fontWeight = FontWeight.Bold, fontSize = 12.sp,
                                    modifier = Modifier.clip(RoundedCornerShape(50)).background((if (isDefault) Color(0xFF1FA463) else Blue).copy(alpha = 0.12f))
                                        .clickable(enabled = !isDefault) {
                                            if (saved.none { it.id == v.id }) VoiceStore.save(context, v.id, v.name)
                                            VoiceStore.setDefault(context, v.id); defaultId = v.id; saved = VoiceStore.saved(context)
                                        }.padding(horizontal = 12.dp, vertical = 5.dp))
                                if (saved.any { it.id == v.id }) Text("Remove", color = Color(0xFFC62828), fontWeight = FontWeight.Bold, fontSize = 12.sp,
                                    modifier = Modifier.clip(RoundedCornerShape(50)).background(Color(0xFFFDE7E7)).clickable { VoiceStore.remove(context, v.id); saved = VoiceStore.saved(context); defaultId = VoiceStore.defaultId(context) }.padding(horizontal = 12.dp, vertical = 5.dp))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
