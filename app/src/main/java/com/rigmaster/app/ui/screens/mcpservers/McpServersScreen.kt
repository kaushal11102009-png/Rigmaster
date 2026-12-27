package com.rigmaster.app.ui.screens.mcpservers

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.core.mcp.McpAuth
import com.rigmaster.app.core.mcp.McpClient
import com.rigmaster.app.core.mcp.McpTool
import com.rigmaster.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val ELEVEN = "https://api.elevenlabs.io/v1/mcp"

@Composable
fun McpServersScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(ELEVEN) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var version by remember { mutableStateOf(0) }
    var tools by remember { mutableStateOf<List<McpTool>>(emptyList()) }
    var serverName by remember { mutableStateOf("") }
    val signedIn = remember(url, version, McpAuth.result) { McpAuth.signedIn(context, url) }

    suspend fun load() {
        busy = true
        try {
            val (name, list) = withContext(Dispatchers.IO) {
                val c = McpClient(url, McpAuth.token(context, url)); c.initialize() to c.tools()
            }
            serverName = name; tools = list; message = "Connected. ${list.size} tools available."
        } catch (e: Exception) { message = "Could not read the server: ${e.message ?: e.javaClass.simpleName}" }
        busy = false
    }

    // The browser sends the person back with a code; the main activity stores the outcome here.
    LaunchedEffect(McpAuth.result) {
        McpAuth.result?.let { message = it; version++; if (it.startsWith("Signed in")) load() }
    }
    LaunchedEffect(Unit) { if (McpAuth.signedIn(context, url)) load() }

    Page {
        Header("MCP Servers", onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Title("MCP", "Servers")
            Text("Connect a service the same way Claude's Connectors page does. You sign in on the service's own page.", color = Muted, fontSize = 12.sp)
            Panel(Modifier.fillMaxWidth()) {
                Text("ElevenLabs", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Text("Sign in with the ElevenLabs account that owns your voice.", color = Muted, fontSize = 12.sp)
                OutlinedTextField(url, { url = it.trim() }, singleLine = true, label = { Text("Server address") }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                Spacer(Modifier.height(8.dp))
                Text(if (signedIn) "Status: signed in" else "Status: not signed in", color = if (signedIn) Color(0xFF1FA463) else Muted, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
                if (!signedIn) GradientButton("Sign in", enabled = !busy && url.startsWith("https://")) {
                    busy = true; message = "Opening the sign-in page…"
                    scope.launch {
                        try {
                            val link = withContext(Dispatchers.IO) { McpAuth.begin(context, url) }
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        } catch (e: Exception) { message = "Could not start sign-in: ${e.message ?: e.javaClass.simpleName}" }
                        busy = false
                    }
                } else {
                    GradientButton("Read tools again", enabled = !busy) { scope.launch { load() } }
                    Text("Sign out", color = Color(0xFFC62828), fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp).clickable { McpAuth.signOut(context, url); tools = emptyList(); McpAuth.result = null; version++; message = null })
                }
            }
            message?.let { Text(it, color = if (it.startsWith("Connected") || it.startsWith("Signed in")) Color(0xFF1FA463) else Muted, fontSize = 13.sp) }
            if (serverName.isNotBlank()) Text("Server: $serverName", color = Navy, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            tools.forEach {
                Panel(Modifier.fillMaxWidth()) {
                    Text(it.name, color = Navy, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    if (it.description.isNotBlank()) Text(it.description.take(160), color = Muted, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
