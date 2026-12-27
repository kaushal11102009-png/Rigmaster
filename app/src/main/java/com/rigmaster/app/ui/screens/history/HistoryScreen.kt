package com.rigmaster.app.ui.screens.history

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.core.history.HistoryEntry
import com.rigmaster.app.core.history.HistoryStore
import com.rigmaster.app.ui.components.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val format = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault())
private fun at(t: Long) = format.format(Date(t))

private fun colour(status: String) = when (status) {
    "done" -> Color(0xFF2E7D32)
    "failed" -> Color(0xFFC62828)
    "cancelled" -> Color(0xFF8D6E00)
    else -> Blue
}

@Composable
fun HistoryScreen(onBack: () -> Unit) {
    val entries by HistoryStore.entries.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }
    Page {
        Header("History", onBack)
        if (entries.isEmpty()) {
            Text("Nothing yet. Downloads, rigs and videos will appear here, with what Claude asked for.", Modifier.padding(16.dp), color = Muted)
        } else {
            LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(entries, key = { it.id }) { EntryCard(it) }
                item {
                    TextButton(onClick = { confirmClear = true }) { Text("Clear history") }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("Clear the history?") },
        text = { Text("This only removes the list. Videos and files stay on the phone.") },
        confirmButton = { TextButton(onClick = { HistoryStore.clear(); confirmClear = false }) { Text("Clear") } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } }
    )
}

@Composable
private fun EntryCard(e: HistoryEntry) {
    val context = LocalContext.current
    var open by remember(e.id) { mutableStateOf(false) }
    Panel(Modifier.fillMaxWidth().clickable { open = !open }) {
        Row {
            Text(e.topic.ifBlank { "(no topic)" }, Modifier.weight(1f), color = Navy, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = if (open) 4 else 1)
            Text(e.status.uppercase(), color = colour(e.status), fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        val who = if (e.origin != "you") "Asked by ${e.origin}" else "Done by you"
        val what = when (e.kind) { "video" -> "video"; "rig" -> "rig"; else -> "download" }
        Text("$who • $what • ${at(e.createdAt)}", color = Muted, fontSize = 12.sp)
        if (e.request.isNotBlank()) Text(e.request, color = Muted, fontSize = 12.sp, maxLines = if (open) 12 else 2)
        e.models.forEach { m ->
            val parts = listOfNotNull(if (m.downloaded) "downloaded" else null, if (m.rigged) "rigged" else null).joinToString(" + ").ifBlank { "not used" }
            Text("• ${m.name} (${m.source}, ${m.license}): $parts", color = Navy, fontSize = 13.sp)
            if (open && m.note.isNotBlank()) Text("   ${m.note}", color = Muted, fontSize = 12.sp)
        }
        e.outputs.forEach { o ->
            Text("→ ${o.type}: ${o.where}", color = Blue, fontSize = 13.sp)
            if (open && o.uri != null && o.type == "video") TextButton(onClick = {
                runCatching {
                    context.startActivity(
                        Intent.createChooser(
                            Intent(Intent.ACTION_SEND).setType("video/mp4").putExtra(Intent.EXTRA_STREAM, Uri.parse(o.uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),
                            "Share video"
                        )
                    )
                }
            }) { Text("Share video") }
        }
        e.error?.let { Text(it, color = Color(0xFFC62828), fontSize = 13.sp, maxLines = if (open) 10 else 2) }
        if (open) {
            Spacer(Modifier.height(6.dp))
            e.steps.forEach { Text("${format.format(Date(it.time)).takeLast(5)}  ${it.text}", color = Muted, fontSize = 11.sp) }
        } else if (e.steps.isNotEmpty()) Text("Tap to see ${e.steps.size} steps", color = Muted, fontSize = 11.sp)
    }
}
