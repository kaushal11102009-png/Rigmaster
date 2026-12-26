package com.rigmaster.app.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.R

val Navy = Color(0xFF061542)
val Blue = Color(0xFF0662F0)
val Muted = Color(0xFF5B6B8C)
val PageBrush = Brush.verticalGradient(listOf(Color(0xFFEAF2FF), Color(0xFFF8FAFF), Color(0xFFF1F5FD)))
val ButtonBrush = Brush.horizontalGradient(listOf(Color(0xFF0447E0), Color(0xFF0A7BF5), Color(0xFF17C3F7)))

@Composable
fun Page(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(PageBrush).drawBehind {
            // Soft blue and mint glow, like the mockup background.
            drawCircle(
                Brush.radialGradient(listOf(Color(0x5560A5FF), Color.Transparent), Offset(size.width * 0.95f, size.height * 0.12f), size.width * 0.7f),
                size.width * 0.7f, Offset(size.width * 0.95f, size.height * 0.12f)
            )
            drawCircle(
                Brush.radialGradient(listOf(Color(0x4D6EF0C8), Color.Transparent), Offset(size.width * 0.05f, size.height * 0.55f), size.width * 0.8f),
                size.width * 0.8f, Offset(size.width * 0.05f, size.height * 0.55f)
            )
            drawCircle(
                Brush.radialGradient(listOf(Color(0x4D7FB4FF), Color.Transparent), Offset(size.width * 0.9f, size.height * 0.95f), size.width * 0.7f),
                size.width * 0.7f, Offset(size.width * 0.9f, size.height * 0.95f)
            )
        }.systemBarsPadding(),
        content = content
    )
}

@Composable
fun Header(subtitle: String, onBack: (() -> Unit)? = null, onBell: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(14.dp, 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            Box(
                Modifier.size(36.dp).shadow(3.dp, CircleShape).background(Color.White).clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Navy, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(10.dp))
        }
        Image(painterResource(R.drawable.ox_logo), "Optimus X", Modifier.width(54.dp))
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Row {
                Text("OPTIMUS ", color = Navy, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                Text("X", color = Blue, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
            }
            Text(subtitle.uppercase(), color = Muted, fontSize = 8.sp, letterSpacing = 2.sp, maxLines = 1)
        }
        if (onBell != null) {
            Box(
                Modifier.size(38.dp).shadow(3.dp, CircleShape).background(Color.White).clickable(onClick = onBell),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Filled.Notifications, "Jobs", tint = Navy, modifier = Modifier.size(20.dp))
                Box(Modifier.align(Alignment.TopEnd).padding(9.dp).size(8.dp).background(Blue, CircleShape))
            }
        }
    }
}

@Composable
fun GradientButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().height(48.dp).alpha(if (enabled) 1f else 0.45f)
            .shadow(6.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp))
            .background(ButtonBrush).clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.size(34.dp))
        Text(
            text, Modifier.weight(1f), color = Color.White, fontSize = 15.sp, maxLines = 1, fontWeight = FontWeight.Bold,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Box(Modifier.size(34.dp).background(Color.White.copy(alpha = 0.22f), CircleShape), Alignment.Center) {
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = Color.White, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.shadow(3.dp, RoundedCornerShape(16.dp), ambientColor = Color(0xFF7FA6E8), spotColor = Color(0xFF7FA6E8)).clip(RoundedCornerShape(16.dp)).background(Color.White.copy(alpha = 0.92f)).padding(12.dp),
        content = content
    )
}

/** Big page title: the first word dark, the second in blue, like the design mockups. */
@Composable
fun Title(first: String, second: String) {
    Row { 
        Text("$first ", color = Navy, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
        Text(second, color = Blue, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
fun OxChip(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text, color = if (on) Color.White else Navy, fontSize = 12.sp, maxLines = 1, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Blue else Color.White)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 6.dp)
    )
}

/** The five main pages, reached from the bar at the bottom. */
@Composable
fun OxNavBar(current: String, onNav: (String) -> Unit) {
    val items = listOf(
        Triple("home", "Home", Icons.Filled.Home), Triple("keys", "Keys", Icons.Filled.Key), Triple("connect", "MCP", Icons.Filled.Hub),
        Triple("video", "Video", Icons.Filled.Videocam), Triple("jobs", "Jobs", Icons.Filled.Work)
    )
    Row(
        Modifier.fillMaxWidth().padding(12.dp, 4.dp).shadow(6.dp, RoundedCornerShape(24.dp), ambientColor = Color(0xFF7FA6E8), spotColor = Color(0xFF7FA6E8)).clip(RoundedCornerShape(24.dp))
            .background(Color.White.copy(alpha = 0.85f)).padding(4.dp),
        horizontalArrangement = Arrangement.SpaceAround
    ) {
        items.forEach { (route, label, icon) ->
            val on = route == current
            Column(
                Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).then(if (on) Modifier.background(ButtonBrush) else Modifier)
                    .clickable { if (!on) onNav(route) }.padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(icon, label, tint = if (on) Color.White else Muted, modifier = Modifier.size(20.dp))
                Text(label, color = if (on) Color.White else Muted, fontSize = 10.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}
