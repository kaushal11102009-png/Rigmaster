package com.rigmaster.app

import com.rigmaster.app.core.rigging.Joint
import com.rigmaster.app.core.rigging.Skinning
import com.rigmaster.app.core.rigging.Surface
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** A body tube with a separate, wider cloth tube around it must move with the body. */
class GarmentWeightsTest {
    private fun tube(radius: Float, rows: Int, around: Int, y0: Float, y1: Float): Pair<FloatArray, IntArray> {
        val pos = FloatArray(rows * around * 3)
        for (r in 0 until rows) for (a in 0 until around) {
            val y = y0 + (y1 - y0) * r / (rows - 1)
            val t = 2 * PI.toFloat() * a / around
            pos[(r * around + a) * 3] = radius * cos(t); pos[(r * around + a) * 3 + 1] = y; pos[(r * around + a) * 3 + 2] = radius * sin(t)
        }
        val idx = ArrayList<Int>()
        for (r in 0 until rows - 1) for (a in 0 until around) {
            val a1 = (a + 1) % around
            val p = r * around + a; val q = r * around + a1; val u = (r + 1) * around + a; val v = (r + 1) * around + a1
            idx.add(p); idx.add(q); idx.add(u); idx.add(q); idx.add(v); idx.add(u)
        }
        return pos to idx.toIntArray()
    }

    private val joints = listOf(
        Joint("Root", -1, 0f, 0f, 0f), Joint("Hips", 0, 0f, 0.5f, 0f), Joint("Spine", 1, 0f, 0.8f, 0f),
        Joint("Chest", 2, 0f, 1.1f, 0f), Joint("Neck", 3, 0f, 1.4f, 0f)
    )

    @Test
    fun clothTakesTheWeightsOfTheBodyUnderIt() {
        val body = tube(0.05f, 60, 16, 0.4f, 1.5f)
        val cloth = tube(0.09f, 40, 16, 0.6f, 1.3f)
        val surface = Surface(listOf(body.first, cloth.first), listOf(body.second, cloth.second))
        val (ids, w) = Skinning.compute(surface, joints, 1.5f)
        val (label, pieces) = Skinning.components(surface)
        assertEquals(2, pieces)
        var worst = 0f
        for (i in 0 until surface.count) {
            var sum = 0f
            for (k in 0..3) { sum += w[i * 4 + k]; assertTrue(!w[i * 4 + k].isNaN()) }
            assertEquals(1f, sum, 1e-3f)
        }
        // Cloth points and the body points at the same height must carry nearly the same weights.
        val bodyPoints = (0 until surface.count).filter { label[it] == label[0] }
        for (i in 0 until surface.count) {
            if (label[i] == label[0]) continue
            val near = bodyPoints.minByOrNull { Math.abs(surface.y(it) - surface.y(i)) + 0.5f * Math.hypot((surface.x(it) / 0.05f - surface.x(i) / 0.09f).toDouble(), (surface.z(it) / 0.05f - surface.z(i) / 0.09f).toDouble()).toFloat() * 0.05f }!!
            val a = HashMap<Int, Float>(); val b = HashMap<Int, Float>()
            for (k in 0..3) { a[ids[i * 4 + k].toInt()] = (a[ids[i * 4 + k].toInt()] ?: 0f) + w[i * 4 + k]; b[ids[near * 4 + k].toInt()] = (b[ids[near * 4 + k].toInt()] ?: 0f) + w[near * 4 + k] }
            var diff = 0f
            for (j in (a.keys + b.keys)) diff += Math.abs((a[j] ?: 0f) - (b[j] ?: 0f))
            worst = maxOf(worst, diff)
        }
        assertTrue("cloth and body weights differ by $worst", worst < 0.6f)
    }
}
