package com.rigmaster.app.ui.screens.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rigmaster.app.ui.theme.PrimaryBlue
import com.rigmaster.app.ui.theme.SuccessGreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(
    fileName: String = "humanoid_rigged.fbx",
    onBack: () -> Unit,
    onEditRig: () -> Unit,
    onContinue: () -> Unit
) {
    var wireframe by remember { mutableStateOf(false) }
    var showMesh by remember { mutableStateOf(true) }
    var showSkeleton by remember { mutableStateOf(true) }
    var selectedView by remember { mutableStateOf("Front") }

    val views = listOf("Front", "Back", "Left", "Right", "Top", "Bottom")

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("RIG MASTER", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Text("3D VIEWER", fontSize = 11.sp, color = Color.Gray)
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { }) { Icon(Icons.Default.BookmarkBorder, contentDescription = null) }
                    IconButton(onClick = { }) { Icon(Icons.Default.Share, contentDescription = null) }
                    IconButton(onClick = { }) { Icon(Icons.Default.MoreVert, contentDescription = null) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.White)
            )
        },
        containerColor = Color(0xFFF5F7FA)
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // File header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(Color(0xFFE3F2FD), RoundedCornerShape(8.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.ViewInAr, null, tint = PrimaryBlue)
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(fileName, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text("Rigged • Humanoid • FBX • 4.2 MB", fontSize = 11.sp, color = Color.Gray)
                }
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = SuccessGreen.copy(alpha = 0.15f)
                ) {
                    Text(
                        "Ready",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        fontSize = 11.sp,
                        color = SuccessGreen,
                        fontWeight = FontWeight.Medium
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Button(
                    onClick = onEditRig,
                    shape = RoundedCornerShape(20.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue)
                ) {
                    Text("Edit Rig", fontSize = 12.sp)
                }
            }

            // 3D Viewport placeholder
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(12.dp)
                    .background(Color(0xFFE8F0FE), RoundedCornerShape(16.dp))
                    .border(1.dp, Color(0xFFBBDEFB), RoundedCornerShape(16.dp)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.ViewInAr,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = PrimaryBlue.copy(alpha = 0.5f)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("3D Viewport", color = Color.Gray, fontSize = 16.sp)
                    Text("Model + Skeleton will render here", color = Color.Gray, fontSize = 12.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text("68 Bones", fontSize = 12.sp, color = PrimaryBlue)
                        Text("24,516 Verts", fontSize = 12.sp, color = PrimaryBlue)
                    }
                }

                // Side tools
                Column(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .padding(start = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        Icons.Default.RotateRight to "Rotate",
                        Icons.Default.OpenWith to "Pan",
                        Icons.Default.ZoomIn to "Zoom",
                        Icons.Default.Straighten to "Measure"
                    ).forEach { (icon, label) ->
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            IconButton(
                                onClick = { },
                                modifier = Modifier
                                    .size(40.dp)
                                    .background(Color.White, CircleShape)
                            ) {
                                Icon(icon, contentDescription = label, tint = PrimaryBlue, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
            }

            // Camera presets
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                views.forEach { view ->
                    val selected = selectedView == view
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = if (selected) PrimaryBlue else Color.White,
                        modifier = Modifier.clickable { selectedView = view }
                    ) {
                        Text(
                            text = view,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            fontSize = 12.sp,
                            color = if (selected) Color.White else Color.DarkGray,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Toggles
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ToggleItem("Wireframe", wireframe) { wireframe = it }
                ToggleItem("Mesh", showMesh) { showMesh = it }
                ToggleItem("Skeleton", showSkeleton) { showSkeleton = it }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Model Info
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text("MODEL INFO", fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = Color.Gray)
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        InfoCell("Width", "42.1 cm")
                        InfoCell("Height", "178.4 cm")
                        InfoCell("Depth", "24.8 cm")
                        InfoCell("Volume", "0.089 m³")
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        InfoCell("Vertices", "24,516")
                        InfoCell("Faces", "48,736")
                        InfoCell("Bones", "68")
                        InfoCell("Rig Type", "Human IK")
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = onContinue,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .height(50.dp),
                shape = RoundedCornerShape(25.dp),
                colors = ButtonDefaults.buttonColors(containerColor = PrimaryBlue)
            ) {
                Text("Continue to Analysis", fontWeight = FontWeight.SemiBold)
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ToggleItem(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedTrackColor = PrimaryBlue)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(label, fontSize = 13.sp)
    }
}

@Composable
private fun InfoCell(label: String, value: String) {
    Column {
        Text(label, fontSize = 10.sp, color = Color.Gray)
        Text(value, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}
