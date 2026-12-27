package com.rigmaster.app.ui.screens.connect

import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Link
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
import com.rigmaster.app.core.relay.RelayClient
import com.rigmaster.app.core.relay.RelaySettings
import com.rigmaster.app.core.relay.RelayUrls
import com.rigmaster.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun pasted(context: Context): String =
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).primaryClip?.getItemAt(0)?.text?.toString()?.trim() ?: ""

/** Connection page: paste the connector link once, see which AIs used it. Nothing else. */
@Composable
fun ConnectScreen(onBack: (() -> Unit)? = null, onNav: (String) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved = remember { RelaySettings.load(context) }
    var link by remember { mutableStateOf(if (saved.ready) RelayUrls.connector(saved.base!!, saved.token) else "") }
    var state by remember { mutableStateOf<String?>(null) } // null = not tried, "ok", or an error sentence
    var pingMs by remember { mutableStateOf(0L) }
    var ais by remember { mutableStateOf<List<RelayClient.Ai>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var live by remember { mutableStateOf(saved.ready && saved.enabled) }
    val parsed = RelayUrls.fromLink(link)

    suspend fun check(base: String, token: String) {
        val t0 = System.currentTimeMillis()
        try {
            val answer = withContext(Dispatchers.IO) { RelayClient.ping(RelayUrls.app(base, token)) }
            pingMs = System.currentTimeMillis() - t0
            ais = RelayClient.clients(answer)
            state = "ok"
        } catch (e: Exception) {
            state = e.message ?: e.javaClass.simpleName
        }
    }

    // While the page is open, refresh the list every few seconds.
    LaunchedEffect(live) {
        val s = RelaySettings.load(context)
        if (s.ready && live) while (true) { check(s.base!!, s.token); delay(8000) }
    }

    Page {
        Header("MCP • AI Tools", onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Title("MCP", "Connection")
            Text("Paste your connector link to link this app with Claude.", color = Muted, fontSize = 12.sp)
            Panel(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Link, null, tint = Blue, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Server URL", color = Navy, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    Text("HTTP", color = Blue, fontSize = 11.sp, modifier = Modifier.border(1.dp, Blue, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp))
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth().border(1.dp, Color(0xFFD5E2F7), RoundedCornerShape(14.dp)).padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LinkField(link, { link = it.trim(); state = null }, Modifier.weight(1f))
                    Box(
                        Modifier.size(36.dp).clip(CircleShape).clickable { link = pasted(context); state = null },
                        Alignment.Center
                    ) { Icon(Icons.Filled.ContentPaste, "Paste", tint = Blue, modifier = Modifier.size(20.dp)) }
                }
                Text(
                    if (link.isNotBlank() && parsed == null) "This is not a connector link (it must look like https://…/mcp/secret)." else "Link like https://…workers.dev/mcp/secret",
                    color = if (link.isNotBlank() && parsed == null) Color(0xFFC62828) else Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 6.dp)
                )
            }
            GradientButton(if (busy) "Connecting…" else "Connect Server", enabled = parsed != null && !busy) {
                val (base, token) = parsed!!
                busy = true
                RelaySettings.save(context, base, token, true)
                scope.launch { check(base, token); live = state == "ok"; busy = false }
            }
            state?.let { st ->
                val ok = st == "ok"
                Panel(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(10.dp).background(if (ok) Color(0xFF1FA463) else Color(0xFFC62828), CircleShape))
                        Spacer(Modifier.width(8.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (ok) "Connected" else "Not connected", color = if (ok) Color(0xFF14653F) else Color(0xFFC62828), fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                            Text(if (ok) "Server is ready" else st, color = Muted, fontSize = 11.sp)
                        }
                        if (ok) Text("$pingMs ms", color = Navy, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                }
            }
            Panel(Modifier.fillMaxWidth()) {
                Text("AIs connected to this link", color = Navy, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                if (ais.isEmpty()) {
                    Text(
                        if (state == "ok") "No AI has used this link yet. In Claude add it as a custom connector." else "Connect the server to see the list.",
                        color = Muted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp)
                    )
                }
                val now = System.currentTimeMillis()
                ais.forEach { ai ->
                    Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(30.dp).background(Color(0xFFE3EEFF), CircleShape), Alignment.Center) {
                            Text(ai.name.take(1).uppercase(), color = Blue, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(ai.name, color = Navy, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1)
                            Text("Last used ${RelayUrls.ago(ai.lastSeen, now)} • ${ai.connects}x", color = Muted, fontSize = 10.sp)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        OxNavBar("connect", onNav)
    }
}

@Composable
private fun LinkField(value: String, onChange: (String) -> Unit, modifier: Modifier) {
    androidx.compose.foundation.text.BasicTextField(
        value, onChange, modifier.padding(vertical = 12.dp), singleLine = true,
        textStyle = androidx.compose.ui.text.TextStyle(color = Navy, fontSize = 12.sp),
        decorationBox = { inner ->
            if (value.isEmpty()) Text("https://your-server.workers.dev/mcp/secret", color = Muted, fontSize = 12.sp)
            inner()
        }
    )
}
