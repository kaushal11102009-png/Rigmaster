package com.rigmaster.app.ui.screens.modeltype

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.R
import com.rigmaster.app.core.model.ModelType
import com.rigmaster.app.ui.components.*

private val art = mapOf(
    ModelType.HUMAN to R.drawable.type_human, ModelType.ANIMAL to R.drawable.type_animal,
    ModelType.QUADRUPED to R.drawable.type_quadruped, ModelType.BIRD to R.drawable.type_bird,
    ModelType.FISH to R.drawable.type_fish, ModelType.INSECT to R.drawable.type_insect,
    ModelType.ROBOT to R.drawable.type_robot, ModelType.OTHER to R.drawable.type_other
)

@Composable
fun ModelTypeScreen(onBack: () -> Unit, onContinue: (ModelType) -> Unit) {
    var selected by remember { mutableStateOf(ModelType.HUMAN) }
    var custom by remember { mutableStateOf("") }

    Page {
        Header("3D Rigging Studio", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Select Model Type", color = Navy, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
            Text("Step 1 of 3 • Choose the base type for your rig.", color = Muted, fontSize = 13.sp)
            ModelType.values().toList().chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    row.forEach { type ->
                        val on = type == selected
                        Column(
                            Modifier.weight(1f).clip(RoundedCornerShape(20.dp)).background(Color.White)
                                .border(if (on) 2.dp else 1.dp, if (on) Blue else Color(0xFFDCE6F7), RoundedCornerShape(20.dp))
                                .clickable { selected = type }.padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Image(painterResource(art.getValue(type)), type.displayName, Modifier.height(100.dp))
                            Text(type.displayName, color = if (on) Blue else Navy, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        }
                    }
                }
            }
            if (selected == ModelType.OTHER) {
                OutlinedTextField(
                    value = custom, onValueChange = { custom = it }, modifier = Modifier.fillMaxWidth(),
                    label = { Text("Enter your custom model type") },
                    supportingText = { Text("A bird, fish or insect is matched by name; others use a basic template.") }
                )
            }
            Spacer(Modifier.height(4.dp))
        }
        GradientButton("Continue  |  PROCESS", Modifier.padding(16.dp, 8.dp)) {
            val word = custom.trim().lowercase()
            val type = if (selected != ModelType.OTHER) selected else
                ModelType.values().firstOrNull { it.displayName.lowercase() == word } ?: ModelType.OTHER
            onContinue(type)
        }
    }
}
