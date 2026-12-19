package com.rigmaster.app.core.rigging

import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** How far each face group reaches, 0..100 (50 is the fitted size). */
object FaceSettings {
    val groups = listOf("Eyes", "Ears", "Nose", "Mouth", "Eyebrows", "Jaw")
    val values = HashMap<String, Int>()
    fun scale(group: String) = (values[group] ?: 50) / 50f

    fun groupOf(name: String) = when {
        name.startsWith("Eye") -> "Eyes"
        name.startsWith("Ear") -> "Ears"
        name.startsWith("Nose") -> "Nose"
        name.startsWith("Brow") -> "Eyebrows"
        name.startsWith("Jaw") -> "Jaw"
        name.startsWith("Mouth") || name.contains("Lip") || name.startsWith("Cheek") -> "Mouth"
        else -> "Mouth"
    }
}

/**
 * Skin weights from distance measured along the surface, so a bone only drives the skin that is
 * connected to it through the body (a hand does not pull the face), plus smooth face weights.
 */
object Skinning {
    private class Segment(val joint: Int, val ax: Float, val ay: Float, val az: Float, val bx: Float, val by: Float, val bz: Float)

    private fun segments(joints: List<Joint>): List<Segment> {
        val out = ArrayList<Segment>()
        for ((i, j) in joints.withIndex()) {
            if (j.face || (j.name == "Root" && joints.size > 1)) continue
            val children = joints.filter { it.parent == i && !it.face }
            if (children.isEmpty()) out.add(Segment(i, j.x, j.y, j.z, j.x, j.y, j.z))
            else children.forEach { out.add(Segment(i, j.x, j.y, j.z, it.x, it.y, it.z)) }
        }
        return out
    }

    private fun smooth(edge0: Float, edge1: Float, v: Float): Float {
        val t = ((v - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3 - 2 * t)
    }

    /** Joint ids and weights, four per surface point. */
    fun compute(surface: Surface, joints: List<Joint>, height: Float): Pair<ShortArray, FloatArray> {
        val n = surface.count
        val bodyJoints = joints.indices.filter { !joints[it].face && !(joints[it].name == "Root" && joints.size > 1) }
        // Per point: all candidate (joint, weight) pairs, kept as the best 8.
        val cand = IntArray(n * 8) { -1 }
        val candW = FloatArray(n * 8)
        val nearest = FloatArray(n) { Float.MAX_VALUE }
        val total = FloatArray(n)
        val euclid = FloatArray(n)
        val dist = FloatArray(n)
        val queue = MinQueue()
        val segs = segments(joints).groupBy { it.joint }

        // First pass: geodesic distance of each point to each body bone.
        val perJoint = HashMap<Int, FloatArray>()
        for (j in bodyJoints) {
            val list = segs[j] ?: continue
            euclid.fill(Float.MAX_VALUE)
            for (s in list) {
                val dx = s.bx - s.ax
                val dy = s.by - s.ay
                val dz = s.bz - s.az
                val len = dx * dx + dy * dy + dz * dz
                for (i in 0 until n) {
                    val px = surface.x(i) - s.ax
                    val py = surface.y(i) - s.ay
                    val pz = surface.z(i) - s.az
                    val t = if (len < 1e-12f) 0f else ((px * dx + py * dy + pz * dz) / len).coerceIn(0f, 1f)
                    val ex = px - dx * t
                    val ey = py - dy * t
                    val ez = pz - dz * t
                    euclid[i] = min(euclid[i], sqrt(ex * ex + ey * ey + ez * ez))
                }
            }
            var minE = Float.MAX_VALUE
            for (i in 0 until n) minE = min(minE, euclid[i])
            val limit = max(height * 0.008f, minE * 1.25f)
            val reach = height * 0.12f + (list.maxOf { sqrt((it.bx - it.ax) * (it.bx - it.ax) + (it.by - it.ay) * (it.by - it.ay) + (it.bz - it.az) * (it.bz - it.az)) }) * 2.5f
            dist.fill(Float.MAX_VALUE)
            for (i in 0 until n) if (euclid[i] <= limit) { dist[i] = euclid[i]; queue.add(euclid[i], i) }
            while (!queue.isEmpty()) {
                val key = queue.minKey()
                val i = queue.poll()
                if (key > dist[i] || key > reach) continue
                surface.forNeighbours(i) { m ->
                    val nd = key + surface.length(i, m)
                    if (nd < dist[m]) { dist[m] = nd; queue.add(nd, m) }
                }
            }
            val keep = FloatArray(n)
            System.arraycopy(dist, 0, keep, 0, n)
            perJoint[j] = keep
        }
        // Euclidean fallback for points no bone reached.
        val fallback = IntArray(n) { 0 }
        val fallbackD = FloatArray(n) { Float.MAX_VALUE }
        for ((j, list) in segs) {
            for (s in list) {
                val dx = s.bx - s.ax
                val dy = s.by - s.ay
                val dz = s.bz - s.az
                val len = dx * dx + dy * dy + dz * dz
                for (i in 0 until n) {
                    val px = surface.x(i) - s.ax
                    val py = surface.y(i) - s.ay
                    val pz = surface.z(i) - s.az
                    val t = if (len < 1e-12f) 0f else ((px * dx + py * dy + pz * dz) / len).coerceIn(0f, 1f)
                    val ex = px - dx * t
                    val ey = py - dy * t
                    val ez = pz - dz * t
                    val d = sqrt(ex * ex + ey * ey + ez * ez)
                    if (d < fallbackD[i]) { fallbackD[i] = d; fallback[i] = j }
                }
            }
        }
        for (i in 0 until n) {
            var first = Float.MAX_VALUE
            for ((_, d) in perJoint) first = min(first, d[i])
            if (first == Float.MAX_VALUE) { cand[i * 8] = fallback[i]; candW[i * 8] = 1f; continue }
            first = max(first, 1e-6f)
            for ((j, d) in perJoint) {
                if (d[i] == Float.MAX_VALUE) continue
                val r = first / max(d[i], 1e-6f)
                val w = r * r * r * r
                if (w < 0.01f) continue
                insert(cand, candW, i, j, w)
            }
        }

        headOwnsHeadSkin(surface, joints, height, cand, candW)

        // Face bones: smooth local influence on top of the body weights.
        val face = joints.indices.filter { joints[it].face }
        if (face.isNotEmpty()) applyFace(surface, joints, face, cand, candW)

        val ids = ShortArray(n * 4)
        val values = FloatArray(n * 4)
        for (i in 0 until n) {
            var sum = 0f
            for (k in 0..3) sum += candW[i * 8 + k]
            for (k in 0..3) {
                val j = cand[i * 8 + k]
                if (j < 0 || sum <= 0f) continue
                ids[i * 4 + k] = j.toShort()
                values[i * 4 + k] = candW[i * 8 + k] / sum
            }
            if (sum <= 0f) { values[i * 4] = 1f }
        }
        return ids to values
    }

    /**
     * The Head bone is a line inside the skull, so on the face the neck and chest bones look just as
     * close and would pull the face down. Everything that belongs to the neck/torso chain and lies
     * above the top of the neck is given to the Head, fading in over a short band so the neck still bends.
     */
    private fun headOwnsHeadSkin(surface: Surface, joints: List<Joint>, height: Float, cand: IntArray, candW: FloatArray) {
        val head = joints.indexOfFirst { it.name == "Head" }
        if (head < 0) return
        val chain = HashSet<Int>()
        for ((i, j) in joints.withIndex()) {
            if (j.name in setOf("Head", "HeadTop", "Neck", "Chest", "Spine", "Spine1", "Spine2", "UpperChest",
                    "LeftShoulder", "RightShoulder", "LeftUpperArm", "RightUpperArm")) chain.add(i)
        }
        val headX = joints[head].x
        // Ears and hair stick out sideways, so the width follows the ear bones when the model has them.
        val ears = joints.filter { it.name.startsWith("Ear") }.maxOfOrNull { kotlin.math.abs(it.x - headX) } ?: 0f
        val halfWidth = maxOf(height * 0.16f, ears + height * 0.05f)
        val topOfNeck = joints[head].y
        val from = topOfNeck - height * 0.02f
        val to = topOfNeck + height * 0.03f
        for (i in 0 until surface.count) {
            val t = smooth(from, to, surface.y(i))
            if (t <= 0f || kotlin.math.abs(surface.x(i) - headX) > halfWidth) continue
            val o = i * 8
            // Only skin whose strongest bone is in the neck/torso chain (not a raised hand, say).
            if (cand[o] < 0 || cand[o] !in chain) continue
            var moved = 0f
            for (k in 0 until 8) {
                val j = cand[o + k]
                if (j < 0 || j !in chain) continue
                moved += candW[o + k] * t
                candW[o + k] *= (1 - t)
            }
            if (moved <= 0f) continue
            // Merge with the head entry when it is already there, so a joint never appears twice.
            var total = moved
            var at = -1
            for (k in 0 until 8) if (cand[o + k] == head) at = k
            if (at >= 0) {
                total += candW[o + at]
                for (k in at until 7) { cand[o + k] = cand[o + k + 1]; candW[o + k] = candW[o + k + 1] }
                cand[o + 7] = -1
                candW[o + 7] = 0f
            }
            insert(cand, candW, i, head, total)
        }
    }

    /** Quick face-only weights (everything else counts as the head) for the live preview. */
    fun facePreview(surface: Surface, joints: List<Joint>): Pair<ShortArray, FloatArray> {
        val n = surface.count
        val head = joints.indexOfFirst { it.name == "Head" }
        val cand = IntArray(n * 8) { -1 }
        val candW = FloatArray(n * 8)
        for (i in 0 until n) { cand[i * 8] = head; candW[i * 8] = 1f }
        applyFace(surface, joints, joints.indices.filter { joints[it].face }, cand, candW)
        val ids = ShortArray(n * 4)
        val values = FloatArray(n * 4)
        for (i in 0 until n) {
            var sum = 0f
            for (k in 0..3) sum += candW[i * 8 + k]
            for (k in 0..3) if (cand[i * 8 + k] >= 0 && sum > 0f) {
                ids[i * 4 + k] = cand[i * 8 + k].toShort()
                values[i * 4 + k] = candW[i * 8 + k] / sum
            }
        }
        return ids to values
    }

    private fun insert(cand: IntArray, w: FloatArray, i: Int, joint: Int, weight: Float) {
        val o = i * 8
        var k = 7
        if (cand[o + k] >= 0 && w[o + k] >= weight) return
        while (k > 0 && (cand[o + k - 1] < 0 || w[o + k - 1] < weight)) {
            cand[o + k] = cand[o + k - 1]; w[o + k] = w[o + k - 1]; k--
        }
        cand[o + k] = joint
        w[o + k] = weight
    }

    private fun applyFace(surface: Surface, joints: List<Joint>, face: List<Int>, cand: IntArray, candW: FloatArray) {
        val jaw = joints.indexOfFirst { it.name == "Jaw" }
        val tip = joints.indexOfFirst { it.name == "JawTip" }
        val lip = joints.indexOfFirst { it.name == "UpperLip" }
        val head = joints.indexOfFirst { it.name == "Head" }
        val front = face.map { joints[it] }.maxOf { it.z } - face.map { joints[it] }.minOf { it.z }
        val headTop = joints.firstOrNull { it.name == "HeadTop" }?.y ?: joints[head].y
        val h = if (tip >= 0) headTop - joints[tip].y else front * 4f
        val extra = FloatArray(joints.size)
        val keep = FloatArray(8)
        for (i in 0 until surface.count) {
            val x = surface.x(i)
            val y = surface.y(i)
            val z = surface.z(i)
            // Only points of the head can be moved by the face.
            if (tip >= 0 && (y < joints[tip].y - h * 0.04f || y > headTop + h * 0.2f)) continue
            var sum = 0f
            val used = ArrayList<Int>(6)
            for (f in face) {
                val b = joints[f]
                val w: Float
                if (b.name == "Jaw") {
                    if (tip < 0 || lip < 0) continue
                    val s = FaceSettings.scale("Jaw")
                    // Zero at the upper lip, full below the mouth line, so the lips are not sheared.
                    val lower = joints.firstOrNull { it.name == "LowerLip" }?.y ?: (joints[lip].y - h * 0.03f)
                    val mouth = (joints[lip].y + lower) / 2
                    w = smooth(joints[lip].y + h * 0.01f * s, mouth - h * 0.05f, y) * smooth(joints[tip].y - h * 0.03f, joints[tip].y + h * 0.015f, y) *
                        smooth(b.z - h * 0.02f, b.z + h * 0.1f, z)
                } else if (b.radius > 0f) {
                    val r = b.radius * FaceSettings.scale(FaceSettings.groupOf(b.name))
                    val dx = x - b.x
                    val dy = y - b.y
                    val dz = z - b.z
                    val d = sqrt(dx * dx + dy * dy + dz * dz) / r
                    if (d >= 1f) continue
                    // Ears can be reached from the side, everything else only from the front.
                    if (!b.name.startsWith("Ear") && z < b.z - r * 0.6f) continue
                    w = (1 - d) * (1 - d)
                } else continue
                if (w <= 0.001f) continue
                extra[f] = w
                sum += w
                used.add(f)
            }
            if (sum <= 0f) continue
            val scale = if (sum > 1f) 1f / sum else 1f
            val keepShare = 1f - min(sum, 1f)
            val o = i * 8
            // Rebuild the candidate list: scaled body weights plus face weights.
            var total = 0f
            for (k in 0 until 8) total += if (cand[o + k] >= 0) candW[o + k] else 0f
            if (total <= 0f) total = 1f
            for (k in 0 until 8) {
                if (cand[o + k] >= 0) candW[o + k] = candW[o + k] / total * keepShare
            }
            for (f in used) {
                insert(cand, candW, i, f, extra[f] * scale)
                extra[f] = 0f
            }
        }
    }
}
