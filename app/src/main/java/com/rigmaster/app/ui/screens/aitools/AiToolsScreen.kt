package com.rigmaster.app.ui.screens.aitools

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import com.rigmaster.app.core.ai.AiProviders
import com.rigmaster.app.core.ai.SecureKeys
import com.rigmaster.app.core.library.Http
import com.rigmaster.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What each outside service does in this app, and whether its key works right now. */
private val uses = mapOf(
    "elevenlabs" to "Makes the voice for your videos. Voices page lets you pick, search and hear it. Used after you say yes to adding voice.",
    "tripo" to "Key is saved and checked. Making a 3D model from text is not built yet, so nothing uses it today.",
    "mistral" to "Key is saved and checked. Planning videos with it is not built yet; Claude plans through the MCP link today.",
    "groq" to "Key is saved and checked. Not used by any feature yet."
)

@Composable
fun AiToolsScreen(onBack: () -> Unit, onNav: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status = remember { mutableStateMapOf<String, String>() }
    LaunchedEffect(Unit) {
        AiProviders.all.filter { SecureKeys.has(context, it.id) }.forEach { p ->
            launch {
                status[p.id] = "testing"
                status[p.id] = try { withContext(Dispatchers.IO) { Http.getText(p.testUrl, p.headers(SecureKeys.get(context, p.id).orEmpty())) }; "ok" } catch (e: Exception) { "fail" }
            }
        }
    }
    Page {
        Header("AI Tools", onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Title("AI", "Tools")
            Text("Your connected services and what each one does here. Keys are managed on the Keys page.", color = Muted, fontSize = 12.sp)
            AiProviders.all.forEach { p ->
                val has = SecureKeys.has(context, p.id); val st = status[p.id]
                val (label, c) = when {
                    !has -> "Not added" to Muted
                    st == "ok" -> "Connected" to Color(0xFF1FA463)
                    st == "fail" -> "Rejected" to Color(0xFFC62828)
                    else -> "Checking…" to Blue
                }
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.92f)).padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).background(Color(p.tint), RoundedCornerShape(12.dp)), Alignment.Center) { Text(p.label.take(1), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp) }
                        Spacer(Modifier.width(10.dp))
                        Text(p.label, Modifier.weight(1f), color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        Text(label, color = c, fontWeight = FontWeight.Bold, fontSize = 11.sp, modifier = Modifier.background(c.copy(alpha = 0.12f), RoundedCornerShape(50)).padding(horizontal = 9.dp, vertical = 4.dp))
                    }
                    Text(uses[p.id].orEmpty(), color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
                    Text(if (has) "Manage key" else "Add key", color = Blue, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp).clickable { onNav("keys") })
                    if (p.id == "elevenlabs") Text("Open voices", color = Blue, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp).clickable { onNav("voice") })
                }
            }
            Text("MCP Servers — sign in to a service like ElevenLabs", color = Blue, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.clickable { onNav("mcpservers") })
            Spacer(Modifier.height(8.dp))
        }
        OxNavBar("", onNav)
    }
}
