package com.rigmaster.app.ui.screens.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
                withContext(Dispatchers.IO) { ModelStore.load(context, uri) }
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
        Header("3D Rigging Studio")
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Home", color = Navy, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold)
            Text("Import your 3D models and\nstart rigging in minutes.", color = Muted, fontSize = 15.sp)
            Panel(Modifier.fillMaxWidth()) {
                Column(
                    Modifier.fillMaxWidth().drawBehind {
                        drawRoundRect(
                            Blue, cornerRadius = CornerRadius(20.dp.toPx()),
                            style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(20f, 14f)))
                        )
                    }.clickable(onClick = browse).padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Image(painterResource(R.drawable.upload_art), null, Modifier.fillMaxWidth(0.75f))
                    Text("Upload your 3D Model", color = Navy, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text("Browse from your device\nto import and rig", color = Muted, fontSize = 13.sp, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(14.dp))
                    GradientButton("Import Model", enabled = !busy, onClick = browse)
                    Spacer(Modifier.height(8.dp))
                    Text("GLB up to 100 MB • Processed on your phone", color = Muted, fontSize = 11.sp)
                }
            }
            Panel(Modifier.fillMaxWidth().clickable(onClick = onOpenLibrary)) {
                Text("Model Library", color = Navy, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("Grab3D, Mint CC0, free CC0 sets, or paste a link", color = Muted, fontSize = 12.sp)
            }
            Panel(Modifier.fillMaxWidth().clickable(onClick = onOpenDownloads)) {
                Text("Downloads", color = Navy, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text("Models on this phone, grouped by library", color = Muted, fontSize = 12.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Panel(Modifier.weight(1f).clickable(onClick = onOpenConnect)) {
                    Text("Claude Connection", color = Navy, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("Link for AI video requests", color = Muted, fontSize = 12.sp)
                }
                Panel(Modifier.weight(1f).clickable(onClick = onOpenHistory)) {
                    Text("History", color = Navy, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    Text("Models, rigs, videos", color = Muted, fontSize = 12.sp)
                }
            }
            if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            error?.let { Text(it, color = Color(0xFFC62828)) }
            Text("Supported Formats", color = Navy, fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("GLB", "GLTF", "FBX", "OBJ", "STL").forEach { f ->
                    val on = f == "GLB"
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                            .background(if (on) Color(0xFFDCEAFF) else Color.White).padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(f, color = if (on) Blue else Muted, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(if (on) "Ready" else "Soon", color = Muted, fontSize = 10.sp)
                    }
                }
            }
            val list = recents(context)
            if (list.isNotEmpty()) Text("Recent Models", color = Navy, fontWeight = FontWeight.Bold)
            list.forEach { (name, uri) ->
                Panel(Modifier.fillMaxWidth().clickable { open(Uri.parse(uri)) }) {
                    Text(name, color = Navy, fontWeight = FontWeight.SemiBold, maxLines = 1)
                    Text("Tap to open", color = Muted, fontSize = 12.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        OxNavBar("home", onNav)
    }
}
