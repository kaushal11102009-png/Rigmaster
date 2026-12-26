package com.rigmaster.app.ui.screens.splash

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.R
import com.rigmaster.app.ui.components.*

@Composable
fun SplashScreen(onGetStarted: () -> Unit) {
    Page {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(painterResource(R.drawable.ox_logo), "Optimus X", Modifier.padding(top = 18.dp).width(120.dp))
            Image(
                painterResource(R.drawable.splash_hero), "Optimus X",
                Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth
            )
            Row {
                Text("OPTIMUS ", color = Navy, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold)
                Text("X", color = Blue, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold)
            }
            Text("3D Auto-Rigging", color = Navy, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text("Rig your characters on your phone.", color = Muted, fontSize = 15.sp)
            Spacer(Modifier.height(20.dp))
            GradientButton("Get Started", Modifier.padding(horizontal = 24.dp), onClick = onGetStarted)
            Spacer(Modifier.height(20.dp))
            Row(Modifier.padding(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf("Auto-Rig" to "One-tap fitting", "Skinning" to "Skin weights", "Export" to "Rigged GLB")
                    .forEach { (title, sub) ->
                        Panel(Modifier.weight(1f)) {
                            Text(title, Modifier.fillMaxWidth(), Navy, 14.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                            Text(sub, Modifier.fillMaxWidth(), Muted, 11.sp, textAlign = TextAlign.Center)
                        }
                    }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
