package com.rigmaster.app.ui.screens.keys

import androidx.compose.foundation.layout.*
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

    Page {
        Header("AI Keys")
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Title("AI", "Keys")
            Text(
                "Add your own API keys. They are encrypted and stay on this phone only. They are never put in the app, in History or in anything sent to Claude.",
                color = Muted, fontSize = 14.sp
            )
            AiProviders.all.forEach { p ->
                val has = remember(version) { SecureKeys.has(context, p.id) }
                val st = status[p.id]
                Panel(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(p.label, color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
                            Text(p.purpose, color = Muted, fontSize = 12.sp)
                        }
                        val (label, colour) = when {
                            st == "ok" -> "Connected" to Color(0xFF2E7D32)
                            st?.startsWith("fail") == true -> "Rejected" to Color(0xFFC62828)
                            has -> "Saved" to Blue
                            else -> "Not added" to Muted
                        }
                        Text(label, color = colour, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    if (has) {
                        val key = remember(version) { SecureKeys.get(context, p.id).orEmpty() }
                        Text(AiProviders.mask(key), color = Navy, fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                    if (st == "testing") LinearProgressIndicator(Modifier.fillMaxWidth().padding(top = 8.dp))
                    if (st?.startsWith("fail") == true) Text(st.removePrefix("fail:").trim(), color = Color(0xFFC62828), fontSize = 12.sp)
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { draft = ""; editing = p }) { Text(if (has) "Replace" else "Add key") }
                        if (has) {
                            OutlinedButton(onClick = {
                                val key = SecureKeys.get(context, p.id) ?: return@OutlinedButton
                                status[p.id] = "testing"
                                scope.launch {
                                    status[p.id] = try {
                                        withContext(Dispatchers.IO) { Http.getText(p.testUrl, p.headers(key)) }
                                        "ok"
                                    } catch (e: Exception) { "fail: ${e.message ?: e.javaClass.simpleName}" }
                                }
                            }, enabled = st != "testing") { Text("Test") }
                            OutlinedButton(onClick = { removing = p }) { Text("Delete", color = Color(0xFFC62828)) }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        OxNavBar("keys", onNav)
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
