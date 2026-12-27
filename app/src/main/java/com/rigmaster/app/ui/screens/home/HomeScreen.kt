package com.rigmaster.app.ui.screens.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.outlined.ViewInAr
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.R
import com.rigmaster.app.core.importer.ModelStore
import com.rigmaster.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun recents(context: Context): List<Pair<String, String>> =
    context.getSharedPreferences("recent", Context.MODE_PRIVATE).getString("list", "")!!
        .split("\n").mapNotNull { line -> line.split("\t").takeIf { it.size == 2 }?.let { it[0] to it[1] } }

private fun remember(context: Context, name: String, uri: Uri) {
    val list = listOf(name to uri.toString()) + recents(context).filter { it.second != uri.toString() }
    context.getSharedPreferences("recent", Context.MODE_PRIVATE).edit()
        .putString("list", list.take(5).joinToString("\n") { "${it.first}\t${it.second}" }).apply()
}

@Composable
fun HomeScreen(onModelLoaded: () -> Unit, onOpenLibrary: () -> Unit = {}, onOpenHistory: () -> Unit = {}, onOpenDownloads: () -> Unit = {}, onOpenConnect: () -> Unit = {}, onNav: (String) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun open(uri: Uri) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    ModelStore.load(context, uri)
                    // A copy is kept under My Uploads so Claude can use this model by name later.
                    ModelStore.current?.let { runCatching { com.rigmaster.app.core.library.MyModels.save(context.filesDir, it.name, it.bytes) } }
                }
                remember(context, ModelStore.current!!.name.replace('\t', ' '), uri)
                onModelLoaded()
            } catch (e: Exception) {
                error = e.message ?: "Could not read the file."
            } catch (e: OutOfMemoryError) {
                error = "Not enough memory for this file."
            } finally {
                busy = false
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            // Keeps access so the file can be reopened from Recent Models.
            runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            open(uri)
        }
    }
    val browse = { picker.launch(arrayOf("*/*")) }

    Page {
        Header("3D Rigging Studio", onBell = { onNav("jobs") })
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text("Home", color = Navy, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
                Text("Import your 3D models and start rigging in minutes.", color = Muted, fontSize = 12.sp)
            }
            // Hero glass card
            Box(
                Modifier.fillMaxWidth().height(212.dp).shadow(6.dp, RoundedCornerShape(20.dp), ambientColor = Color(0xFF7FA6E8), spotColor = Color(0xFF7FA6E8))
                    .clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.7f))
                    .border(1.5.dp, Brush.linearGradient(listOf(Color(0xFF5B9BFF), Color(0xFF6FE8C8))), RoundedCornerShape(20.dp))
                    .clickable(onClick = browse)
            ) {
                Image(
                    painterResource(R.drawable.home_cube), null, Modifier.align(Alignment.CenterEnd).fillMaxWidth(0.58f).fillMaxHeight()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black), startX = 0f, endX = size.width * 0.35f), blendMode = BlendMode.DstIn)
                        },
                    contentScale = ContentScale.Crop, alignment = Alignment.Center
                )
                Column(Modifier.fillMaxWidth(0.62f).padding(14.dp)) {
                    Box(
                        Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(Color.White).border(1.dp, Color(0xFFCFE0FF), RoundedCornerShape(12.dp)),
                        Alignment.Center
                    ) { Icon(Icons.Filled.CloudUpload, null, tint = Blue, modifier = Modifier.size(24.dp)) }
                    Spacer(Modifier.height(10.dp))
                    Text("Upload your", color = Navy, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "3D Model", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold,
                        style = androidx.compose.ui.text.TextStyle(brush = Brush.horizontalGradient(listOf(Color(0xFF0447E0), Color(0xFF17C3F7))))
                    )
                    Spacer(Modifier.height(4.dp))
                    Text("Browse from your device to import and rig", color = Muted, fontSize = 11.sp, lineHeight = 14.sp)
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.clip(RoundedCornerShape(50)).background(ButtonBrush).clickable(enabled = !busy, onClick = browse)
                            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Import Model", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.width(8.dp))
                        Box(Modifier.size(28.dp).background(Color.White, CircleShape), Alignment.Center) {
                            Icon(Icons.Filled.Download, null, tint = Blue, modifier = Modifier.size(16.dp))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("GLB up to 100 MB • Processed on your phone", color = Muted, fontSize = 9.sp)
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(it, color = Color(0xFFC62828), fontSize = 12.sp) }

            // Supported formats
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Supported Formats", color = Navy, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f).height(1.dp).background(Color(0xFFCBD9F2)))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("GLB", "GLTF", "FBX", "OBJ").forEach { f ->
                    val on = f == "GLB"
                    Column(
                        Modifier.weight(1f).shadow(2.dp, RoundedCornerShape(14.dp), ambientColor = Color(0xFF7FA6E8), spotColor = Color(0xFF7FA6E8))
                            .clip(RoundedCornerShape(14.dp)).background(Color.White.copy(alpha = 0.92f)).padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            Modifier.size(30.dp).background(if (on) Color(0xFFDCEAFF) else Color(0xFFF0F4FB), RoundedCornerShape(9.dp)),
                            Alignment.Center
                        ) { Icon(Icons.Outlined.ViewInAr, null, tint = if (on) Blue else Muted, modifier = Modifier.size(18.dp)) }
                        Spacer(Modifier.height(4.dp))
                        Text(f, color = Navy, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        Text(if (on) "Ready" else "Soon", color = if (on) Color(0xFF1FA463) else Muted, fontSize = 9.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }

            // Image tiles
            val list = recents(context)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ImageTile(R.drawable.home_lib, "Model Library", "Grab3D, Mint, free sets", Modifier.weight(1f), onOpenLibrary)
                ImageTile(
                    R.drawable.home_rec, "Recent Models", if (list.isEmpty()) "Nothing opened yet" else list.first().first,
                    Modifier.weight(1f)
                ) { list.firstOrNull()?.let { open(Uri.parse(it.second)) } ?: browse() }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallCard(Icons.Filled.Download, "Downloads", "Models on this phone", Modifier.weight(1f), onOpenDownloads)
                SmallCard(Icons.Filled.History, "History", "Models, rigs, videos", Modifier.weight(1f), onOpenHistory)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallCard(Icons.Filled.History, "ElevenLabs Voice", "Search, hear, default", Modifier.weight(1f)) { onNav("voice") }
                SmallCard(Icons.Filled.Download, "Audio Library", "Music, effects, voices", Modifier.weight(1f)) { onNav("audio") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SmallCard(Icons.Filled.History, "AI Tools", "Services and keys", Modifier.weight(1f)) { onNav("aitools") }
                SmallCard(Icons.Filled.Download, "Mesh Tools", "Mouth and fixes", Modifier.weight(1f)) { onNav("mesh") }
            }
            SmallCard(Icons.Filled.History, "Settings", "Text size, permissions, cache", Modifier.fillMaxWidth()) { onNav("settings") }
            if (list.size > 1) {
                Text("More recent", color = Navy, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                list.drop(1).forEach { (name, uri) ->
                    Panel(Modifier.fillMaxWidth().clickable { open(Uri.parse(uri)) }) {
                        Text(name, color = Navy, fontWeight = FontWeight.SemiBold, maxLines = 1, fontSize = 13.sp)
                        Text("Tap to open", color = Muted, fontSize = 10.sp)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
        }
        OxNavBar("home", onNav)
    }
}

@Composable
private fun ImageTile(art: Int, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.shadow(3.dp, RoundedCornerShape(16.dp), ambientColor = Color(0xFF7FA6E8), spotColor = Color(0xFF7FA6E8))
            .clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.92f)).clickable(onClick = onClick)
    ) {
        Image(painterResource(art), null, Modifier.fillMaxWidth().aspectRatio(1.7f), contentScale = ContentScale.Crop)
        Row(Modifier.padding(10.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, color = Navy, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
                Text(sub, color = Muted, fontSize = 10.sp, maxLines = 1)
            }
            Box(Modifier.size(24.dp).background(Color(0xFFE3EEFF), CircleShape), Alignment.Center) {
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = Blue, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun SmallCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.shadow(2.dp, RoundedCornerShape(16.dp), ambientColor = Color(0xFF7FA6E8), spotColor = Color(0xFF7FA6E8))
            .clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.92f)).clickable(onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(32.dp).background(Color(0xFFE3EEFF), RoundedCornerShape(10.dp)), Alignment.Center) {
            Icon(icon, null, tint = Blue, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(8.dp))
        Column {
            Text(title, color = Navy, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1)
            Text(sub, color = Muted, fontSize = 10.sp, maxLines = 1)
        }
    }
}
