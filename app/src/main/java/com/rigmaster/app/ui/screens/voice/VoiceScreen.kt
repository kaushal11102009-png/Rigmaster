package com.rigmaster.app.ui.screens.voice

import android.media.AudioAttributes
import android.media.MediaPlayer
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
import com.rigmaster.app.core.library.Http
import com.rigmaster.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

private class Voice(val id: String, val name: String, val category: String, val traits: String, val preview: String?)

@Composable
fun VoiceScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    var voices by remember { mutableStateOf<List<Voice>>(emptyList()) }
    var used by remember { mutableStateOf<Long?>(null) }
    var limit by remember { mutableStateOf<Long?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var playing by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableStateOf(0) }
    val player = remember { MediaPlayer() }
    DisposableEffect(Unit) { onDispose { runCatching { player.release() } } }

    LaunchedEffect(tick) {
        loading = true; error = null
        val key = SecureKeys.get(context, "elevenlabs")
        if (key == null) { error = "Add your ElevenLabs key on the Keys page first."; loading = false; return@LaunchedEffect }
        val h = mapOf("xi-api-key" to key)
        try {
            val v = withContext(Dispatchers.IO) { JSONObject(Http.getText("https://api.elevenlabs.io/v1/voices", h)).getJSONArray("voices") }
            voices = (0 until v.length()).map { i ->
                val o = v.getJSONObject(i); val l = o.optJSONObject("labels")
                val traits = listOfNotNull("accent", "gender", "age", "descriptive", "use_case").mapNotNull { l?.optString(it)?.takeIf { s -> s.isNotBlank() } }.joinToString(" • ")
                Voice(o.getString("voice_id"), o.optString("name"), o.optString("category"), traits, o.optString("preview_url").takeIf { it.isNotBlank() && it != "null" })
            }.sortedByDescending { it.category != "premade" }
        } catch (e: Exception) { error = "Could not load voices: ${e.message ?: e.javaClass.simpleName}" }
        // Credits are read separately: a key without that right still shows the voices.
        runCatching {
            val s = withContext(Dispatchers.IO) { JSONObject(Http.getText("https://api.elevenlabs.io/v1/user/subscription", h)) }
            used = s.getLong("character_count"); limit = s.getLong("character_limit")
        }
        loading = false
    }

    fun toggle(v: Voice) {
        if (playing == v.id) { runCatching { player.stop() }; player.reset(); playing = null; return }
        val url = v.preview ?: return
        runCatching {
            player.reset()
            player.setAudioAttributes(AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).setUsage(AudioAttributes.USAGE_MEDIA).build())
            player.setDataSource(url)
            player.setOnPreparedListener { it.start() }
            player.setOnCompletionListener { playing = null }
            player.setOnErrorListener { _, _, _ -> playing = null; true }
            player.prepareAsync()
            playing = v.id
        }.onFailure { playing = null }
    }

    val shown = voices.filter { query.isBlank() || it.name.contains(query.trim(), ignoreCase = true) }
    Page {
        Header("ElevenLabs Voice", onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Title("ElevenLabs", "Voice")
            OutlinedTextField(
                query, { query = it }, singleLine = true, placeholder = { Text("Search a voice by name", fontSize = 14.sp) },
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)
            )
            if (limit != null) Panel(Modifier.fillMaxWidth()) {
                Text("Credits", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                val left = (limit!! - used!!).coerceAtLeast(0)
                LinearProgressIndicator(progress = { (used!!.toFloat() / limit!!.coerceAtLeast(1)).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(vertical = 8.dp).height(8.dp).clip(CircleShape), color = Blue)
                Text("%,d left of %,d characters (%d%% used)".format(left, limit, (used!! * 100 / limit!!.coerceAtLeast(1))), color = Muted, fontSize = 12.sp)
            }
            when {
                loading -> Text("Loading voices…", color = Muted, fontSize = 13.sp)
                error != null -> Column {
                    Text(error!!, color = Color(0xFFC62828), fontSize = 13.sp)
                    Text("Retry", color = Blue, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp).clickable { tick++ })
                }
                shown.isEmpty() -> Text(if (voices.isEmpty()) "No voices saved in this ElevenLabs account." else "No voice named “$query”.", color = Muted, fontSize = 13.sp)
                else -> {
                    Text("${shown.size} voice" + if (shown.size == 1) "" else "s", color = Muted, fontSize = 12.sp)
                    shown.forEach { v ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.92f)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(44.dp).background(Blue, CircleShape), Alignment.Center) { Text(v.name.take(1).uppercase(), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp) }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(v.name, color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, maxLines = 1)
                                Text(listOf(v.category, v.traits).filter { it.isNotBlank() }.joinToString(" • "), color = Muted, fontSize = 11.sp, maxLines = 2)
                            }
                            if (v.preview != null) Box(
                                Modifier.size(42.dp).background(Blue, CircleShape).clickable { toggle(v) }, Alignment.Center
                            ) { Icon(if (playing == v.id) Icons.Filled.Stop else Icons.Filled.PlayArrow, "Play", tint = Color.White) }
                            else Text("No preview", color = Muted, fontSize = 10.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
