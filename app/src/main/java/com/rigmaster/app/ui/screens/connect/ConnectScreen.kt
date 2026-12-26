package com.rigmaster.app.ui.screens.connect

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.core.relay.JobRunner
import com.rigmaster.app.core.relay.RelayClient
import com.rigmaster.app.core.relay.RelaySettings
import com.rigmaster.app.core.relay.RelayUrls
import com.rigmaster.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun copy(context: Context, label: String, text: String) {
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
fun ConnectScreen(onBack: (() -> Unit)? = null, onNav: (String) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved = remember { RelaySettings.load(context) }
    var url by remember { mutableStateOf(RelaySettings.rawUrl(context)) }
    var token by remember { mutableStateOf(saved.token) }
    var enabled by remember { mutableStateOf(saved.enabled) }
    var testing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    var copied by remember { mutableStateOf<String?>(null) }
    val runner by JobRunner.state.collectAsState()
    val base = RelayUrls.normalize(url)
    val ready = base != null && RelayUrls.tokenOk(token)

    Page {
        Header("MCP Connection", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Title("MCP", "Connection")
            Text(
                "Any AI that supports a custom connector can send this app a video request. The request runs on this phone while the app is open.",
                color = Muted, fontSize = 14.sp
            )
            val live = runner.phase == "ok" || runner.phase == "busy"
            Panel(Modifier.fillMaxWidth()) {
                Text(if (live) "Connected" else if (runner.phase == "error") "Not reachable" else "Not connected", color = if (live) Color(0xFF2E7D32) else if (runner.phase == "error") Color(0xFFC62828) else Muted, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                Text(runner.message, color = Muted, fontSize = 12.sp)
            }
            Panel(Modifier.fillMaxWidth()) {
                Text("1. Relay server", color = Navy, fontWeight = FontWeight.Bold)
                Text("Deploy the relay folder of the Optimus X repository on Cloudflare (steps in relay/README.md), then paste its address.", color = Muted, fontSize = 12.sp)
                OutlinedTextField(url, { url = it; result = null }, Modifier.fillMaxWidth(), label = { Text("Address, like rigmaster-relay.name.workers.dev") }, singleLine = true)
                if (url.isNotBlank() && base == null) Text("This must be an https address.", color = Color(0xFFC62828), fontSize = 12.sp)
            }
            Panel(Modifier.fillMaxWidth()) {
                Text("2. Secret", color = Navy, fontWeight = FontWeight.Bold)
                Text("Make it here, copy it, and add the same text as a secret named TOKEN in Cloudflare. Anyone who has it can send requests, so keep it private.", color = Muted, fontSize = 12.sp)
                OutlinedTextField(token, { token = it.trim(); result = null }, Modifier.fillMaxWidth(), label = { Text("Secret (24+ letters or digits)") }, singleLine = true)
                if (token.isNotEmpty() && !RelayUrls.tokenOk(token)) Text("Too short or has odd characters.", color = Color(0xFFC62828), fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { token = RelaySettings.newToken(); result = null }) { Text("Make secret") }
                    OutlinedButton(onClick = { copy(context, "secret", token); copied = "Secret copied" }, enabled = token.isNotEmpty()) { Text("Copy secret") }
                }
            }
            Panel(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Answer requests", color = Navy, fontWeight = FontWeight.Bold)
                        Text("Only while this app is open", color = Muted, fontSize = 12.sp)
                    }
                    Switch(enabled, { enabled = it; RelaySettings.save(context, url, token, it) })
                }
                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = {
                        RelaySettings.save(context, url, token, enabled)
                        testing = true; result = null
                        scope.launch {
                            result = try {
                                val a = RelayUrls.app(base!!, token)
                                withContext(Dispatchers.IO) { RelayClient.ping(a) }
                                "Connected. The relay answered."
                            } catch (e: Exception) {
                                "Failed: ${e.message ?: e.javaClass.simpleName}"
                            }
                            testing = false
                        }
                    },
                    enabled = ready && !testing, modifier = Modifier.fillMaxWidth()
                ) { Text(if (testing) "Testing…" else "Save and test") }
                result?.let { Text(it, color = if (it.startsWith("Connected")) Color(0xFF2E7D32) else Color(0xFFC62828), fontSize = 13.sp) }
                Text("Status: ${runner.message}", color = Muted, fontSize = 12.sp)
            }
            if (ready) Panel(Modifier.fillMaxWidth()) {
                Text("3. Link for the AI", color = Navy, fontWeight = FontWeight.Bold)
                Text("In Claude: Settings → Connectors → Add custom connector, and paste this link. Other AIs that accept a remote MCP link can use the same one.", color = Muted, fontSize = 12.sp)
                val link = RelayUrls.connector(base!!, token)
                SelectionContainer { Text(link, color = Blue, fontSize = 12.sp) }
                OutlinedButton(onClick = { copy(context, "connector", link); copied = "Link copied" }) { Text("Copy link") }
            }
            Panel(Modifier.fillMaxWidth()) {
                Text("Tools Claude can use", color = Navy, fontWeight = FontWeight.Bold)
                listOf(
                    "request_video" to "Make a rigged, animated video on this phone",
                    "request_rig" to "Download a model, rig it and save the GLB",
                    "get_request" to "Check progress or the result of a request",
                    "list_requests" to "See recent requests",
                    "cancel_request" to "Stop a request",
                    "app_status" to "Is the phone app online"
                ).forEach { (n, d) ->
                    Text(n, color = Blue, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    Text(d, color = Muted, fontSize = 12.sp)
                }
            }
            copied?.let { Text(it, color = Color(0xFF2E7D32), fontSize = 12.sp) }
            Spacer(Modifier.height(16.dp))
        }
        OxNavBar("connect", onNav)
    }
}
