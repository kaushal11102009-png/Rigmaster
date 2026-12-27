package com.rigmaster.app.core.rigging

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Keeps a T-shirt on the torso when the arms go up. Weights that come from "nearest bone" let the upper arm
 * own the sides of the shirt, so the shirt balloons and the sleeves tear off. Here the torso, shoulder, arm and
 * leg skin gets weights from the distance to each bone's capsule (a bone is a thick tube, not a line), then
 * the weights are smoothed across the surface and cut to four bones per point.
 * Face, fingers, hands and head weights are left exactly as they were.
 */
object AntiTear {
    // Tube radius of each body bone as a fraction of the model height.
    private val radius = mapOf(
        "Hips" to 0.11f, "Spine" to 0.115f, "Chest" to 0.12f,
        "LeftShoulder" to 0.05f, "RightShoulder" to 0.05f,
        "LeftUpperArm" to 0.042f, "RightUpperArm" to 0.042f, "LeftElbow" to 0.036f, "RightElbow" to 0.036f,
        "LeftUpperLeg" to 0.065f, "RightUpperLeg" to 0.065f, "LeftKnee" to 0.05f, "RightKnee" to 0.05f
    )
    // The bone ends at its child, so the capsule runs from the joint to that child.
    private val child = mapOf(
        "Hips" to "Spine", "Spine" to "Chest", "Chest" to "Neck",
        "LeftShoulder" to "LeftUpperArm", "RightShoulder" to "RightUpperArm", "LeftUpperArm" to "LeftElbow", "RightUpperArm" to "RightElbow",
        "LeftElbow" to "LeftWrist", "RightElbow" to "RightWrist",
        "LeftUpperLeg" to "LeftKnee", "RightUpperLeg" to "RightKnee", "LeftKnee" to "LeftAnkle", "RightKnee" to "RightAnkle"
    )

    private class Tube(val joint: Int, val ax: Float, val ay: Float, val az: Float, val bx: Float, val by: Float, val bz: Float, val r: Float)

    /** Changes [cand]/[candW] (8 slots per point, best first) in place. Returns how many points it changed. */
    fun apply(surface: Surface, joints: List<Joint>, height: Float, cand: IntArray, candW: FloatArray, passes: Int = 3): Int {
        val byName = HashMap<String, Int>()
        joints.forEachIndexed { i, j -> if (!j.face) byName.putIfAbsent(j.name, i) }
        val tubes = child.mapNotNull { (a, c) ->
            val ia = byName[a] ?: return@mapNotNull null
            val ic = byName[c] ?: return@mapNotNull null
            Tube(ia, joints[ia].x, joints[ia].y, joints[ia].z, joints[ic].x, joints[ic].y, joints[ic].z, radius.getValue(a) * height)
        }
        // Needs a real humanoid: torso and both upper arms.
        if (tubes.none { joints[it.joint].name == "Chest" } || tubes.count { joints[it.joint].name.endsWith("UpperArm") } < 2) return 0
        val k = tubes.size
        val n = surface.count
        val sigma = 0.02f * height
        val columnOf = HashMap<Int, Int>().also { m -> tubes.forEachIndexed { c, t -> m[t.joint] = c } }

        // Which points belong to the body bones today.
        val body = BooleanArray(n)
        var changed = 0
        for (i in 0 until n) {
            var best = -1; var bw = 0f
            for (s in 0 until 8) { val j = cand[i * 8 + s]; if (j >= 0 && candW[i * 8 + s] > bw) { bw = candW[i * 8 + s]; best = j } }
            if (best >= 0 && columnOf.containsKey(best)) { body[i] = true; changed++ }
        }
        if (changed == 0) return 0

        var w = FloatArray(n * k)
        for (i in 0 until n) {
            if (!body[i]) continue
            val px = surface.x(i); val py = surface.y(i); val pz = surface.z(i)
            var sum = 0f
            for ((c, t) in tubes.withIndex()) {
                val dx = t.bx - t.ax; val dy = t.by - t.ay; val dz = t.bz - t.az
                val len = dx * dx + dy * dy + dz * dz
                val ux = px - t.ax; val uy = py - t.ay; val uz = pz - t.az
                val s = if (len < 1e-12f) 0f else ((ux * dx + uy * dy + uz * dz) / len).coerceIn(0f, 1f)
                val ex = ux - dx * s; val ey = uy - dy * s; val ez = uz - dz * s
                val d = max(sqrt(ex * ex + ey * ey + ez * ez) - t.r, 0f) / sigma
                val v = exp(-(d * d))
                w[i * k + c] = v; sum += v
            }
            if (sum < 1e-9f) { // far from every tube: nearest tube gets it all
                var bc = 0; var bd = Float.MAX_VALUE
                for ((c, t) in tubes.withIndex()) {
                    val d = (px - (t.ax + t.bx) / 2).let { it * it } + (py - (t.ay + t.by) / 2).let { it * it } + (pz - (t.az + t.bz) / 2).let { it * it }
                    if (d < bd) { bd = d; bc = c }
                }
                w[i * k + bc] = 1f; sum = 1f
            }
            for (c in 0 until k) w[i * k + c] /= sum
        }

        // Smooth along the surface, only between body points, so seams to the head and hands stay as they were.
        repeat(passes) {
            val out = w.copyOf()
            for (i in 0 until n) {
                if (!body[i]) continue
                val acc = FloatArray(k); var cnt = 0
                surface.forNeighbours(i) { m -> if (body[m]) { for (c in 0 until k) acc[c] += w[m * k + c]; cnt++ } }
                if (cnt == 0) continue
                for (c in 0 until k) out[i * k + c] = 0.5f * w[i * k + c] + 0.5f * acc[c] / cnt
            }
            w = out
        }

        // Back into the 8-slot lists, four bones at most, each point summing to one.
        for (i in 0 until n) {
            if (!body[i]) continue
            for (s in 0 until 8) { cand[i * 8 + s] = -1; candW[i * 8 + s] = 0f }
            val order = (0 until k).sortedByDescending { w[i * k + it] }.take(4)
            var sum = 0f
            for (c in order) sum += w[i * k + c]
            if (sum <= 0f) continue
            for ((s, c) in order.withIndex()) { cand[i * 8 + s] = tubes[c].joint; candW[i * 8 + s] = w[i * k + c] / sum }
        }
        return changed
    }
}
