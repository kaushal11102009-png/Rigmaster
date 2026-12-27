package com.rigmaster.app.ui.screens.jobs

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.core.history.HistoryEntry
import com.rigmaster.app.core.history.HistoryStore
import com.rigmaster.app.core.relay.JobProgress
import com.rigmaster.app.core.relay.LocalJobs
import com.rigmaster.app.ui.components.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val clock = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
private val day = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault())

@Composable
fun JobsScreen(onNav: (String) -> Unit, onHistory: () -> Unit) {
    val entries by HistoryStore.entries.collectAsState()
    val progress by JobProgress.current.collectAsState()
    val active = entries.firstOrNull { !it.finished }
    val recent = entries.filter { it.finished }.take(5)

    Page {
        Header("Job Progress")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Title("Job", "Progress")
            if (active == null) {
                Panel(Modifier.fillMaxWidth()) {
                    Text("No job is running", color = Navy, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Text("Start one from Video, or send a request from Claude through MCP.", color = Muted, fontSize = 13.sp)
                }
            } else ActiveJob(active, progress?.takeIf { it.first == active.id }?.second)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Recent", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                Text("Full history", color = Blue, fontWeight = FontWeight.Bold, modifier = Modifier.clickable(onClick = onHistory).padding(6.dp))
            }
            if (recent.isEmpty()) Text("Nothing finished yet.", color = Muted, fontSize = 13.sp)
            recent.forEach { e -> RecentRow(e) }
            Spacer(Modifier.height(8.dp))
        }
        OxNavBar("jobs", onNav)
    }
}

@Composable
private fun ActiveJob(e: HistoryEntry, p: Float?) {
    Panel(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(92.dp), contentAlignment = Alignment.Center) {
                if (p != null && p > 0f) CircularProgressIndicator(progress = { p }, Modifier.fillMaxSize(), strokeWidth = 8.dp)
                else CircularProgressIndicator(Modifier.fillMaxSize(), strokeWidth = 8.dp)
                Text(if (p != null && p > 0f) "${(p * 100).toInt()}%" else "…", color = Navy, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(if (e.origin != "you") "REQUEST FROM ${e.origin.uppercase()}" else "YOUR JOB", color = Blue, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Text(e.topic.ifBlank { "(no topic)" }, color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp, maxLines = 2)
                Text(e.request, color = Muted, fontSize = 12.sp, maxLines = 3)
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("Live log", color = Navy, fontWeight = FontWeight.Bold)
        e.steps.takeLast(8).forEach {
            Text("[${clock.format(Date(it.time))}] ${it.text}", color = Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        }
        Spacer(Modifier.height(8.dp))
        if (e.id.startsWith("l-")) OutlinedButton(onClick = { LocalJobs.cancel() }, Modifier.fillMaxWidth()) { Text("Cancel job") }
        else Text("To stop a request from Claude, switch off \"Answer requests\" on the MCP page.", color = Muted, fontSize = 12.sp)
    }
}

@Composable
private fun RecentRow(e: HistoryEntry) {
    Panel(Modifier.fillMaxWidth()) {
        Row {
            Text(e.topic.ifBlank { "(no topic)" }, Modifier.weight(1f), color = Navy, fontWeight = FontWeight.Bold, maxLines = 1)
            val c = when (e.status) { "done" -> Color(0xFF2E7D32); "failed" -> Color(0xFFC62828); else -> Color(0xFF8D6E00) }
            Text(e.status.uppercase(), color = c, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        }
        Text("${if (e.origin != "you") e.origin else "You"} • ${e.kind} • ${day.format(Date(e.createdAt))}", color = Muted, fontSize = 12.sp)
        e.outputs.firstOrNull()?.let { Text("→ ${it.where}", color = Blue, fontSize = 12.sp) }
        e.error?.let { Text(it, color = Color(0xFFC62828), fontSize = 12.sp, maxLines = 3) }
    }
}
