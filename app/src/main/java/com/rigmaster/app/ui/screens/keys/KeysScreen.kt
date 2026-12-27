package com.rigmaster.app.ui.screens.keys

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.core.ai.AiProvider
import com.rigmaster.app.core.ai.AiProviders
import com.rigmaster.app.core.ai.SecureKeys
import com.rigmaster.app.core.library.Http
import com.rigmaster.app.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun KeysScreen(onNav: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableStateOf(0) }
    val status = remember { mutableStateMapOf<String, String>() }
    var editing by remember { mutableStateOf<AiProvider?>(null) }
    var draft by remember { mutableStateOf("") }
    var removing by remember { mutableStateOf<AiProvider?>(null) }
    var addPicker by remember { mutableStateOf(false) }

    suspend fun test(p: AiProvider) {
        val key = SecureKeys.get(context, p.id) ?: return
        status[p.id] = "testing"
        status[p.id] = try {
            withContext(Dispatchers.IO) { Http.getText(p.testUrl, p.headers(key)) }
            "ok"
        } catch (e: Exception) { "fail: ${e.message ?: e.javaClass.simpleName}" }
    }

    // Every saved key is checked as soon as the page opens, so the status is always real.
    LaunchedEffect(version) {
        AiProviders.all.filter { SecureKeys.has(context, it.id) && status[it.id] == null }.forEach { p -> launch { test(p) } }
    }

    Page {
        Header("AI Keys")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Title("AI", "Keys")
            Text("Manage your API keys to power AI features. Keys are encrypted and stay on this phone only.", color = Muted, fontSize = 12.sp)
            AiProviders.all.forEach { p ->
                val has = remember(version) { SecureKeys.has(context, p.id) }
                val st = status[p.id]
                val (label, colour) = when {
                    st == "testing" -> "Checking…" to Blue
                    st == "ok" -> "Connected" to Color(0xFF1FA463)
                    st?.startsWith("fail") == true -> "Rejected" to Color(0xFFC62828)
                    has -> "Saved" to Blue
                    else -> "Not added" to Muted
                }
                Row(
                    Modifier.fillMaxWidth().shadow(3.dp, RoundedCornerShape(16.dp), ambientColor = Color(0xFF7FA6E8), spotColor = Color(0xFF7FA6E8))
                        .clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.92f)).padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(46.dp).background(Color(p.tint), RoundedCornerShape(14.dp)), Alignment.Center) {
                        Text(p.label.take(1), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                    }
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(p.label, color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, modifier = Modifier.weight(1f), maxLines = 1)
                            Row(
                                Modifier.background(colour.copy(alpha = 0.12f), RoundedCornerShape(50)).padding(horizontal = 8.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(Modifier.size(7.dp).background(colour, CircleShape))
                                Spacer(Modifier.width(4.dp))
                                Text(label, color = colour, fontWeight = FontWeight.Bold, fontSize = 10.sp)
                            }
                        }
                        Text(p.purpose, color = Muted, fontSize = 10.sp, maxLines = 1)
                        Spacer(Modifier.height(6.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Row(
                                Modifier.weight(1f).background(Color(0xFFEEF3FC), RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Filled.Key, null, tint = Blue, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                val key = remember(version) { SecureKeys.get(context, p.id).orEmpty() }
                                Text(if (has) AiProviders.mask(key) else "No key yet", color = if (has) Navy else Muted, fontSize = 12.sp, maxLines = 1)
                            }
                            Spacer(Modifier.width(6.dp))
                            if (has) {
                                Pill("Test", Blue, enabled = st != "testing") { scope.launch { test(p) } }
                                Spacer(Modifier.width(4.dp))
                                Box(
                                    Modifier.size(30.dp).background(Color(0xFFFDE7E7), CircleShape).clickable { removing = p },
                                    Alignment.Center
                                ) { Icon(Icons.Filled.Delete, "Delete", tint = Color(0xFFC62828), modifier = Modifier.size(16.dp)) }
                            } else Pill("Add", Blue, true) { draft = ""; editing = p }
                        }
                        if (st?.startsWith("fail") == true) Text(st.removePrefix("fail:").trim(), color = Color(0xFFC62828), fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
                        if (has) Text("Replace key", color = Blue, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp).clickable { draft = ""; editing = p })
                    }
                }
            }
            // Add your key
            Column(
                Modifier.fillMaxWidth().drawBehind {
                    drawRoundRect(
                        Blue.copy(alpha = 0.6f), cornerRadius = CornerRadius(16.dp.toPx()),
                        style = Stroke(1.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
                    )
                }.clickable { addPicker = true }.padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(Modifier.size(34.dp).background(Color(0xFFE3EEFF), CircleShape), Alignment.Center) {
                    Icon(Icons.Filled.Add, null, tint = Blue, modifier = Modifier.size(20.dp))
                }
                Text("Add your key", color = Navy, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Text("Tap to add a new API key", color = Muted, fontSize = 10.sp)
            }
            GradientButton("Add New Key") { addPicker = true }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LinkCard("ElevenLabs Voices", "Search and play your voices", Modifier.weight(1f)) { onNav("voice") }
                LinkCard("Settings", "Text size, permissions", Modifier.weight(1f)) { onNav("settings") }
            }
            Spacer(Modifier.height(6.dp))
        }
        OxNavBar("keys", onNav)
    }
    if (addPicker) {
        AlertDialog(
            onDismissRequest = { addPicker = false },
            title = { Text("Which service?") },
            text = {
                Column {
                    AiProviders.all.forEach { p ->
                        TextButton(onClick = { addPicker = false; draft = ""; editing = p }) { Text(p.label + " — " + p.purpose, fontSize = 13.sp) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { addPicker = false }) { Text("Cancel") } }
        )
    }
    editing?.let { p ->
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("${p.label} key") },
            text = {
                Column {
                    Text("Paste the key here. It is saved encrypted on this phone.", fontSize = 13.sp)
                    OutlinedTextField(
                        draft, { draft = it }, singleLine = true, visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(enabled = draft.trim().length >= 8, onClick = {
                    SecureKeys.save(context, p.id, draft)
                    status.remove(p.id); version++; editing = null; draft = ""
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { editing = null; draft = "" }) { Text("Cancel") } }
        )
    }
    removing?.let { p ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Delete the ${p.label} key?") },
            text = { Text("It is removed from this phone. You can add it again later.") },
            confirmButton = { TextButton(onClick = { SecureKeys.delete(context, p.id); status.remove(p.id); version++; removing = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun Pill(text: String, colour: Color, enabled: Boolean, onClick: () -> Unit) {
    Text(
        text, color = colour, fontWeight = FontWeight.Bold, fontSize = 11.sp,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(colour.copy(alpha = 0.12f)).clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    )
}

@Composable
private fun LinkCard(title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.shadow(3.dp, RoundedCornerShape(16.dp), ambientColor = Color(0xFF7FA6E8), spotColor = Color(0xFF7FA6E8))
            .clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.92f)).clickable(onClick = onClick).padding(12.dp)
    ) {
        Text(title, color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 13.sp, maxLines = 1)
        Text(sub, color = Muted, fontSize = 10.sp, maxLines = 2)
    }
}
