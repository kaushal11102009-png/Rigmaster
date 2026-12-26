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
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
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
    Column(Modifier.fillMaxSize().background(PageBrush).systemBarsPadding(), content = content)
}

@Composable
fun Header(subtitle: String, onBack: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(16.dp, 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            Box(
                Modifier.size(42.dp).shadow(4.dp, CircleShape).background(Color.White).clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Navy) }
            Spacer(Modifier.width(12.dp))
        }
        Image(painterResource(R.drawable.ox_logo), "Optimus X", Modifier.width(72.dp))
        Spacer(Modifier.width(10.dp))
        Column {
            Row {
                Text("OPTIMUS ", color = Navy, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
                Text("X", color = Blue, fontSize = 21.sp, fontWeight = FontWeight.ExtraBold)
            }
            Text(subtitle.uppercase(), color = Muted, fontSize = 10.sp, letterSpacing = 3.sp)
        }
    }
}

@Composable
fun GradientButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        modifier.fillMaxWidth().height(58.dp).alpha(if (enabled) 1f else 0.45f)
            .shadow(8.dp, RoundedCornerShape(29.dp)).clip(RoundedCornerShape(29.dp))
            .background(ButtonBrush).clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Spacer(Modifier.size(42.dp))
        Text(
            text, Modifier.weight(1f), color = Color.White, fontSize = 17.sp, maxLines = 1, fontWeight = FontWeight.Bold,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center
        )
        Box(Modifier.size(42.dp).background(Color.White.copy(alpha = 0.22f), CircleShape), Alignment.Center) {
            Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = Color.White)
        }
    }
}

@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.shadow(3.dp, RoundedCornerShape(18.dp)).background(Color.White).padding(14.dp),
        content = content
    )
}
