package com.rigmaster.app.ui.screens.library

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.core.importer.ModelStore
import com.rigmaster.app.core.history.HistoryLog
import com.rigmaster.app.core.history.HistoryStore
import com.rigmaster.app.core.history.ModelNote
import com.rigmaster.app.core.library.*
import com.rigmaster.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val thumbs = LruCache<String, ImageBitmap>(80)

@Composable
internal fun Thumb(url: String?, modifier: Modifier) {
    val bmp by produceState<ImageBitmap?>(url?.let { thumbs.get(it) }, url) {
        if (url != null && value == null) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = Http.getBytes(url, 4L * 1024 * 1024)
                    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                    val o2 = BitmapFactory.Options().apply { inSampleSize = maxOf(1, o.outWidth / 256) }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o2)?.asImageBitmap()
                }.getOrNull()?.also { thumbs.put(url, it) }
            }
        }
    }
    Box(modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFFE6EEFB)), Alignment.Center) {
        bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: Text("3D", color = Muted, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text, color = if (on) Color.White else Navy, fontSize = 13.sp, maxLines = 1,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Blue else Color.White)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 8.dp)
    )
}

private fun sizeText(b: Long) = if (b <= 0) "" else if (b >= 1 shl 20) "%.1f MB".format(b / 1048576.0) else "${b / 1024} KB"

@Composable
fun LibraryScreen(onBack: () -> Unit, onLoaded: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 0 = Grab3D, 1 = Mint CC0, 2 = free CC0 collections (ToxSam), 3 = a pasted link
    var tab by remember { mutableStateOf(0) }
    var link by remember { mutableStateOf("") }
    var all by remember { mutableStateOf<List<LibraryModel>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var note by remember { mutableStateOf<String?>(null) }
    var query by remember { mutableStateOf("") }
    var light by remember { mutableStateOf(true) }
    var riggedOnly by remember { mutableStateOf(false) }
    var category by remember { mutableStateOf<String?>(null) }
    var busyId by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf(-1f) }

    fun load(refresh: Boolean) {
        if (tab == 3) { loading = false; all = emptyList(); return }
        loading = true
        error = null
        all = emptyList()
        val source: ModelSource = when (tab) { 0 -> Grab3dSource; 1 -> MintSource; else -> ToxSamSource }
        scope.launch {
            try {
                val r = withContext(Dispatchers.IO) { source.list(context, refresh) }
                all = r.models
                note = r.note
            } catch (e: Exception) {
                error = e.message ?: "Could not load the library."
            } catch (e: OutOfMemoryError) {
                error = "Not enough memory to open the list."
            } finally { loading = false }
        }
    }
    LaunchedEffect(tab) { note = null; query = ""; category = null; load(false) }

    val categories = remember(all) {
        all.groupingBy { it.category }.eachCount().filterKeys { it.isNotBlank() }
            .entries.sortedByDescending { it.value }.take(14).map { it.key }
    }
    val shown = remember(all, query, light, riggedOnly, category) {
        LibrarySearch.filter(all, query, light, riggedOnly, category)
    }

    fun use(m: LibraryModel) {
        if (busyId != null) return
        busyId = m.id
        progress = -1f
        error = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val f = LibraryDownloader.download(context, m) { progress = it }
                    ModelStore.load(context, android.net.Uri.fromFile(f))
                }
                // Kept in the History page so the person can see where each model came from.
                val hid = HistoryStore.newId("d-")
                HistoryLog.start(hid, "you", "download", m.name, "Opened from the ${m.source} library")
                HistoryLog.model(hid, ModelNote(m.name, m.source, m.id, m.glbUrl, m.license, downloaded = true, rigged = false))
                HistoryLog.finish(hid, "done")
                onLoaded()
            } catch (e: Exception) {
                error = "${m.name}: ${e.message ?: "download failed"}"
            } catch (e: OutOfMemoryError) {
                error = "${m.name}: not enough memory for this model."
            } finally { busyId = null }
        }
    }

    Page {
        Header("Model Library", onBack)
        Column(Modifier.weight(1f).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Grab3D", tab == 0) { tab = 0 }
                Chip("Mint CC0", tab == 1) { tab = 1 }
                Chip("Free CC0 sets", tab == 2) { tab = 2 }
                Chip("Paste link", tab == 3) { tab = 3 }
            }
            if (tab == 3) {
                Panel(Modifier.fillMaxWidth()) {
                    Text("Any direct .glb link", color = Navy, fontWeight = FontWeight.Bold)
                    Text(
                        "For example a model from Quaternius or Kenney after you host or copy its GLB link, or a raw GitHub file. Check the licence on the model's own page: the app cannot know it.",
                        color = Muted, fontSize = 12.sp
                    )
                    OutlinedTextField(link, { link = it }, Modifier.fillMaxWidth(), singleLine = true, placeholder = { Text("https://.../model.glb") })
                    val clean = link.trim()
                    val valid = clean.startsWith("https://") && clean.substringBefore('?').endsWith(".glb", true)
                    if (clean.isNotEmpty() && !valid) Text("Needs to be an https link ending in .glb", color = Color(0xFFC62828), fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    if (busyId != null) {
                        LinearProgressIndicator(Modifier.fillMaxWidth())
                    } else Text(
                        "Use this link", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(ButtonBrush)
                            .clickable(enabled = valid) {
                                use(LibraryModel("Link", Integer.toHexString(clean.hashCode()), clean.substringBefore('?').substringAfterLast('/').removeSuffix(".glb").ifBlank { "model" },
                                    "Direct link", "", emptyList(), false, 0L, 0L, null, clean, false, "Unknown (from a link)"))
                            }.padding(vertical = 10.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
                error?.let { Text(it, color = Color(0xFFC62828), fontSize = 13.sp) }
            }
            if (tab != 3) Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                placeholder = { Text("Search tree, chair, animal...") },
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = Color.White, unfocusedContainerColor = Color.White)
            )
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Chip("Lightweight", light) { light = !light }
                Chip("Rigged", riggedOnly) { riggedOnly = !riggedOnly }
                Chip("All categories", category == null) { category = null }
                categories.forEach { c -> Chip(c, category == c) { category = if (category == c) null else c } }
            }
            Text(
                if (loading) "Loading the list..." else when (tab) {
                    0 -> "${shown.size} models • Grab3D • free (CC0)"
                    1 -> "${shown.size} models • Mint • free (CC0) • mostly props and vehicles"
                    else -> "${shown.size} models • ToxSam / Polygonal Mind • CC0 • mostly props, few characters"
                },
                color = Muted, fontSize = 12.sp
            )
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            note?.let { Text(it, color = Muted, fontSize = 12.sp) }
            error?.let {
                Text(it, color = Color(0xFFC62828), fontSize = 13.sp)
                if (all.isEmpty()) Text(
                    "Try again", color = Blue, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable { load(true) }.padding(vertical = 6.dp)
                )
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(shown.take(200), key = { it.source + it.id }) { m ->
                    Panel(Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Thumb(m.thumbnailUrl, Modifier.size(84.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(m.name, color = Navy, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(m.summary, color = Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOfNotNull(
                                        if (m.lightweight) "Lightweight" else "High detail",
                                        if (m.triangles > 0) "${m.triangles / 1000}k tris" else null,
                                        sizeText(m.sizeBytes).ifEmpty { null },
                                        if (m.rigged) "Rigged" else null
                                    ).joinToString(" • "),
                                    color = Blue, fontSize = 11.sp
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        if (busyId == m.id) {
                            if (progress >= 0) LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                            else LinearProgressIndicator(Modifier.fillMaxWidth())
                            Text("Downloading...", color = Muted, fontSize = 12.sp)
                        } else Text(
                            "Use this model", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp,
                            modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(50)).background(ButtonBrush)
                                .clickable(enabled = busyId == null) { use(m) }.padding(vertical = 10.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
            }
        }
    }
}
