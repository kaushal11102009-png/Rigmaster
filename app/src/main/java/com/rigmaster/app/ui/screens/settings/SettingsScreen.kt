package com.rigmaster.app.ui.screens.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.rigmaster.app.core.settings.TextScale
import com.rigmaster.app.ui.components.*
import java.io.File

private fun size(f: File): Long = if (f.isFile) f.length() else f.listFiles()?.sumOf { size(it) } ?: 0L

@Composable
fun SettingsScreen(onBack: () -> Unit, onNav: (String) -> Unit) {
    val context = LocalContext.current
    var cacheBytes by remember { mutableStateOf(size(context.cacheDir)) }
    val notif = if (Build.VERSION.SDK_INT >= 33)
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED else true

    Page {
        Header("Settings", onBack = onBack)
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Title("Settings", "& Permissions")
            Panel(Modifier.fillMaxWidth()) {
                Text("Text size", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Text("Applies to every screen at once.", color = Muted, fontSize = 12.sp)
                Slider(
                    value = TextScale.value, onValueChange = { TextScale.set(context, it) },
                    valueRange = TextScale.SMALL..TextScale.LARGE, steps = 1
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    listOf("Small", "Medium", "Large").forEach {
                        Text(it, color = if (it == TextScale.label()) Blue else Muted, fontWeight = if (it == TextScale.label()) FontWeight.Bold else FontWeight.Normal, fontSize = 12.sp)
                    }
                }
                Text("This sentence shows the size you picked.", color = Navy, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
            }
            Panel(Modifier.fillMaxWidth()) {
                Text("Permissions", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                Text("These show what Android really allows right now. Change them in the phone's app settings.", color = Muted, fontSize = 12.sp)
                Spacer(Modifier.height(6.dp))
                PermRow("Files and downloads", "Models and videos are saved in the app folder and in Downloads/OptimusX. No broad permission is needed.", true)
                PermRow("Internet", "Libraries, AI keys and the MCP link.", true)
                PermRow("Notifications", "Job updates.", notif)
                Text(
                    "Open phone app settings", color = Blue, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    modifier = Modifier.padding(top = 8.dp).clickable {
                        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    }
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tile("AI Keys", "Manage API keys", Modifier.weight(1f)) { onNav("keys") }
                Tile("MCP Connection", "Connect a server", Modifier.weight(1f)) { onNav("connect") }
            }
            Panel(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Clear cache", color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        Text("Temporary files only. Your models, rigs and videos stay.", color = Muted, fontSize = 12.sp)
                    }
                    Text("%.1f MB".format(cacheBytes / 1048576.0), color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
                Text(
                    "Clear", color = Blue, fontWeight = FontWeight.Bold, fontSize = 13.sp,
                    modifier = Modifier.padding(top = 8.dp).clip(RoundedCornerShape(50)).background(Blue.copy(alpha = 0.12f))
                        .clickable { context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }; cacheBytes = size(context.cacheDir) }
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )
            }
            Spacer(Modifier.height(6.dp))
        }
        OxNavBar("", onNav)
    }
}

@Composable
private fun PermRow(title: String, sub: String, on: Boolean) {
    Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Navy, fontWeight = FontWeight.Bold, fontSize = 14.sp)
            Text(sub, color = Muted, fontSize = 11.sp)
        }
        val c = if (on) Color(0xFF1FA463) else Color(0xFFC62828)
        Text(if (on) "Allowed" else "Off", color = c, fontWeight = FontWeight.Bold, fontSize = 12.sp,
            modifier = Modifier.background(c.copy(alpha = 0.12f), RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp))
    }
}

@Composable
private fun Tile(title: String, sub: String, modifier: Modifier, onClick: () -> Unit) {
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.92f)).clickable(onClick = onClick).padding(12.dp)) {
        Text(title, color = Navy, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, maxLines = 1)
        Text(sub, color = Muted, fontSize = 11.sp, maxLines = 1)
    }
}
