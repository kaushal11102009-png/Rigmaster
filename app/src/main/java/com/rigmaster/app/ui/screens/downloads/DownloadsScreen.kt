package com.rigmaster.app.ui.screens.downloads

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.core.importer.ModelStore
import com.rigmaster.app.core.library.DownloadIndex
import com.rigmaster.app.core.library.DownloadedModel
import com.rigmaster.app.ui.components.*
import com.rigmaster.app.ui.screens.library.Thumb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun sizeText(b: Long) = if (b >= 1 shl 20) "%.1f MB".format(b / 1048576.0) else "${maxOf(1, b / 1024)} KB"

private fun ago(t: Long): String {
    val m = (System.currentTimeMillis() - t) / 60000
    return when {
        m < 1 -> "just now"
        m < 60 -> "$m min ago"
        m < 60 * 24 -> "${m / 60} h ago"
        m < 60 * 24 * 14 -> "${m / (60 * 24)} days ago"
        else -> "${m / (60 * 24 * 7)} weeks ago"
    }
}

@Composable
fun DownloadsScreen(onBack: () -> Unit, onLoaded: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<DownloadedModel>>(emptyList()) }
    var query by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var removing by remember { mutableStateOf<DownloadedModel?>(null) }

    fun reload() = scope.launch { items = withContext(Dispatchers.IO) { DownloadIndex.list(context.filesDir) } }
    LaunchedEffect(Unit) { reload() }

    val shown = remember(items, query) {
        val q = query.trim().lowercase()
        items.filter { q.isEmpty() || it.name.lowercase().contains(q) || DownloadIndex.label(it.source).lowercase().contains(q) }
    }
    val groups = remember(shown) { shown.groupBy { DownloadIndex.label(it.source) } }
    val total = items.sumOf { it.bytes }

    fun use(m: DownloadedModel) {
        if (busy != null) return
        busy = m.file
        error = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    ModelStore.load(context, android.net.Uri.fromFile(java.io.File(context.filesDir, "library/${m.file}")))
                }
                onLoaded()
            } catch (e: Exception) {
                error = "${m.name}: ${e.message ?: "could not open"}"
            } catch (e: OutOfMemoryError) {
                error = "${m.name}: not enough memory for this model."
            } finally { busy = null }
        }
    }

    Page {
        Header("Downloads", onBack)
        Column(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Downloaded Models", color = Navy, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Search downloaded models...") }, shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color.White, unfocusedContainerColor = Color.White)
            )
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(ButtonBrush).padding(16.dp)
            ) {
                Text("${items.size} models", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                Text("${sizeText(total)} on this phone", color = Color.White.copy(alpha = 0.9f), fontSize = 13.sp)
            }
            error?.let { Text(it, color = Color(0xFFC62828), fontSize = 13.sp) }
            if (items.isEmpty()) Text(
                "Nothing downloaded yet. Models you take from the Library, or that Claude requests, are listed here with the library they came from.",
                color = Muted, fontSize = 14.sp
            )
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                groups.forEach { (label, list) ->
                    item(key = "h-$label") {
                        Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("From $label", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, modifier = Modifier.weight(1f))
                            Text(if (list.size == 1) "1 model" else "${list.size} models", color = Muted, fontSize = 12.sp)
                        }
                    }
                    items(list, key = { it.file }) { m ->
                        Panel(Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Thumb(m.thumb, Modifier.size(64.dp))
                                Spacer(Modifier.width(12.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(m.name, color = Navy, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        listOfNotNull(if (m.triangles > 0) "${m.triangles / 1000}k tris" else null, sizeText(m.bytes), ".glb").joinToString(" • "),
                                        color = Muted, fontSize = 12.sp
                                    )
                                    Text("Downloaded from $label • ${ago(m.time)}", color = Blue, fontSize = 11.sp)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            if (busy == m.file) LinearProgressIndicator(Modifier.fillMaxWidth())
                            else Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "Use", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                                    modifier = Modifier.weight(1f).clip(RoundedCornerShape(50)).background(ButtonBrush)
                                        .clickable(enabled = busy == null) { use(m) }.padding(vertical = 10.dp),
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                )
                                Text(
                                    "Remove", color = Color(0xFFC62828), fontWeight = FontWeight.SemiBold, fontSize = 13.sp,
                                    modifier = Modifier.clickable { removing = m }.padding(10.dp)
                                )
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }
    removing?.let { m ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${m.name}?") },
            text = { Text("The downloaded file is deleted from this phone. Rigged files you saved stay where they are.") },
            confirmButton = {
                TextButton(onClick = {
                    removing = null
                    scope.launch { withContext(Dispatchers.IO) { DownloadIndex.remove(context.filesDir, m.file) }; reload() }
                }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } }
        )
    }
}
