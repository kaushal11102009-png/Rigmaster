package com.rigmaster.app.ui.screens.rig

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PointMode
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.rigmaster.app.core.rigging.Geometry
import com.rigmaster.app.core.rigging.Joint
import kotlin.math.max
import kotlin.math.min

/**
 * Flat front or side view of the mesh points with the skeleton on top.
 * Drag a joint to move it. dx/dy are given in model units.
 */
@Composable
fun SkeletonCanvas(
    geometry: Geometry,
    joints: List<Joint>,
    side: Boolean,
    selected: Int,
    modifier: Modifier = Modifier,
    onSelect: (Int) -> Unit = {},
    onDrag: (dx: Float, dy: Float) -> Unit = { _, _ -> }
) {
    val axis = if (side) 2 else 0
    val cloud = remember(geometry) {
        val all = geometry.parts.flatMap { it.primitives }
        val total = all.sumOf { it.size / 3 }
        val step = max(1, total / 5000)
        all.flatMap { p -> (0 until p.size / 3 step step).map { Triple(p[it * 3], p[it * 3 + 1], p[it * 3 + 2]) } }
    }
    val latest by rememberUpdatedState(joints)
    val select by rememberUpdatedState(onSelect)
    val drag by rememberUpdatedState(onDrag)

    // Side view looks from the model's left, so +Z points to the left of the screen.
    val dir = if (side) -1f else 1f

    fun scale(width: Float, height: Float) = 0.9f * min(
        width / max(geometry.hi[axis] - geometry.lo[axis], 1e-6f),
        height / max(geometry.hi[1] - geometry.lo[1], 1e-6f)
    )

    fun screen(h: Float, y: Float, width: Float, height: Float): Offset {
        val s = scale(width, height)
        return Offset(
            width / 2 + dir * (h - (geometry.lo[axis] + geometry.hi[axis]) / 2) * s,
            height / 2 - (y - (geometry.lo[1] + geometry.hi[1]) / 2) * s
        )
    }

    fun nearest(at: Offset, width: Float, height: Float): Int {
        var best = -1
        var distance = Float.MAX_VALUE
        latest.forEachIndexed { i, j ->
            if (j.face) return@forEachIndexed
            val d = (screen(if (side) j.z else j.x, j.y, width, height) - at).getDistance()
            if (d < distance) { best = i; distance = d }
        }
        return if (distance < 90f) best else -1
    }

    Canvas(
        modifier.clip(RoundedCornerShape(18.dp)).background(Color(0xFF07153A))
            .pointerInput(geometry, side) {
                detectTapGestures { at -> select(nearest(at, size.width.toFloat(), size.height.toFloat())) }
            }
            .pointerInput(geometry, side) {
                var active = false
                detectDragGestures(
                    onDragStart = { at ->
                        val i = nearest(at, size.width.toFloat(), size.height.toFloat())
                        active = i >= 0
                        if (active) select(i)
                    }
                ) { change, amount ->
                    if (active) {
                        change.consume()
                        val s = scale(size.width.toFloat(), size.height.toFloat())
                        drag(dir * amount.x / s, -amount.y / s)
                    }
                }
            }
    ) {
        drawPoints(
            cloud.map { screen(if (side) it.third else it.first, it.second, size.width, size.height) },
            PointMode.Points, Color(0x8080B4FF), strokeWidth = 3f
        )
        val at = joints.map { screen(if (side) it.z else it.x, it.y, size.width, size.height) }
        joints.forEachIndexed { i, j ->
            if (j.parent > 0 && !j.face) drawLine(Color(0xFF35D6FF), at[j.parent], at[i], strokeWidth = 3.dp.toPx())
        }
        at.forEachIndexed { i, p ->
            if (joints[i].face) return@forEachIndexed
            drawCircle(if (i == selected) Color(0xFFFFC107) else Color.White, if (i == selected) 8.dp.toPx() else 4.5.dp.toPx(), p)
        }
    }
}
