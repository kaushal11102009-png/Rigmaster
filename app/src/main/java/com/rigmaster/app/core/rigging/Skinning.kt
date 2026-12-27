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
        val unreached = BooleanArray(n)
        for (i in 0 until n) {
            var first = Float.MAX_VALUE
            for ((_, d) in perJoint) first = min(first, d[i])
            if (first == Float.MAX_VALUE) { cand[i * 8] = fallback[i]; candW[i * 8] = 1f; unreached[i] = true; continue }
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
        val garment = transferGarments(surface, height, cand, candW, unreached)
        smoothJoints(surface, joints, height, cand, candW, garment)
        // Torso, shoulders, arms and legs: thick-tube weights so a raised arm cannot drag the shirt along.
        AntiTear.apply(surface, joints, height, cand, candW)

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

    /** Connected pieces of the surface: a label per point and the number of pieces. */
    internal fun components(surface: Surface): Pair<IntArray, Int> {
        val n = surface.count
        val label = IntArray(n) { -1 }
        var count = 0
        val stack = IntArray(n)
        for (s in 0 until n) {
            if (label[s] >= 0) continue
            var top = 0
            stack[top++] = s
            label[s] = count
            while (top > 0) {
                val i = stack[--top]
                for (e in surface.first(i) until surface.first(i + 1)) {
                    val m = surface.neighbour(e)
                    if (label[m] < 0) { label[m] = count; stack[top++] = m }
                }
            }
            count++
        }
        return label to count
    }

    /**
     * Separate clothes (shirt, trousers, hair, shoes) are not touched by the bones, which sit inside the
     * body, so their points get no proper weights. Pieces like that take the weights of the nearest
     * point of the pieces that were reached, so cloth and body move together. A small piece (glasses,
     * eyeball, shoe sole) follows one bone rigidly, so it does not stretch like rubber.
     * Returns the points that were treated as garment.
     */
    private fun transferGarments(surface: Surface, height: Float, cand: IntArray, candW: FloatArray, unreached: BooleanArray): BooleanArray {
        val n = surface.count
        val garment = BooleanArray(n)
        val (label, pieces) = components(surface)
        if (pieces < 2) return garment
        val size = IntArray(pieces)
        val lost = IntArray(pieces)
        val lo = Array(pieces) { floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE) }
        val hi = Array(pieces) { floatArrayOf(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE) }
        for (i in 0 until n) {
            val c = label[i]
            size[c]++
            if (unreached[i]) lost[c]++
            val p = floatArrayOf(surface.x(i), surface.y(i), surface.z(i))
            for (a in 0..2) { lo[c][a] = min(lo[c][a], p[a]); hi[c][a] = max(hi[c][a], p[a]) }
        }
        val weak = BooleanArray(pieces) { size[it] > 0 && lost[it] > size[it] * 0.4f }
        if (weak.none { it } || weak.all { it }) return garment
        // Spatial grid of the points that already have proper weights.
        val cell = height * 0.02f
        val grid = HashMap<Long, ArrayList<Int>>()
        fun keyOf(cx: Long, cy: Long, cz: Long) = (((cx and 0x1FFFFF) shl 42) or ((cy and 0x1FFFFF) shl 21)) or (cz and 0x1FFFFF)
        fun cellOf(v: Float) = Math.floor((v / cell).toDouble()).toLong()
        for (i in 0 until n) if (!weak[label[i]]) grid.getOrPut(keyOf(cellOf(surface.x(i)), cellOf(surface.y(i)), cellOf(surface.z(i)))) { ArrayList() }.add(i)
        fun nearest(i: Int): Int {
            val cx = cellOf(surface.x(i))
            val cy = cellOf(surface.y(i))
            val cz = cellOf(surface.z(i))
            var best = -1
            var bestD = Float.MAX_VALUE
            for (ring in 0..8) {
                for (dx in -ring..ring) for (dy in -ring..ring) for (dz in -ring..ring) {
                    if (max(kotlin.math.abs(dx), max(kotlin.math.abs(dy), kotlin.math.abs(dz))) != ring) continue
                    val list = grid[keyOf(cx + dx, cy + dy, cz + dz)] ?: continue
                    for (m in list) {
                        val ex = surface.x(m) - surface.x(i); val ey = surface.y(m) - surface.y(i); val ez = surface.z(m) - surface.z(i)
                        val d = ex * ex + ey * ey + ez * ez
                        if (d < bestD) { bestD = d; best = m }
                    }
                }
                // A hit within the current ring cannot be beaten by a farther ring.
                if (best >= 0 && sqrt(bestD) <= ring * cell) break
            }
            return best
        }
        val source = IntArray(n) { -1 }
        for (i in 0 until n) if (weak[label[i]]) source[i] = nearest(i)
        for (c in 0 until pieces) {
            if (!weak[c]) continue
            val diag = sqrt((hi[c][0] - lo[c][0]).let { it * it } + (hi[c][1] - lo[c][1]).let { it * it } + (hi[c][2] - lo[c][2]).let { it * it })
            val rigid = diag < height * 0.12f
            var dominant = -1
            if (rigid) {
                val votes = HashMap<Int, Float>()
                for (i in 0 until n) if (label[i] == c && source[i] >= 0) {
                    val o = source[i] * 8
                    for (k in 0 until 8) if (cand[o + k] >= 0) votes[cand[o + k]] = (votes[cand[o + k]] ?: 0f) + candW[o + k]
                }
                dominant = votes.maxByOrNull { it.value }?.key ?: -1
            }
            for (i in 0 until n) {
                if (label[i] != c || source[i] < 0) continue
                garment[i] = !rigid
                val o = i * 8
                val s = source[i] * 8
                if (rigid && dominant >= 0) {
                    for (k in 0 until 8) { cand[o + k] = -1; candW[o + k] = 0f }
                    cand[o] = dominant; candW[o] = 1f
                } else if (!rigid) {
                    for (k in 0 until 8) { cand[o + k] = cand[s + k]; candW[o + k] = candW[s + k] }
                }
            }
        }
        return garment
    }

    /**
     * Soft transitions at the shoulders, elbows, hips and knees: the weights are averaged with their
     * neighbours over a distance of about two percent of the body height (more steps on denser meshes),
     * so bending a joint does not pinch or stretch the skin. The head and face are left alone.
     */
    private fun smoothJoints(surface: Surface, joints: List<Joint>, height: Float, cand: IntArray, candW: FloatArray, garment: BooleanArray) {
        val n = surface.count
        val bendy = joints.indices.filter { i ->
            val name = joints[i].name
            !joints[i].face && listOf("UpperArm", "Elbow", "Shoulder", "UpperLeg", "Knee", "Hips").any { name.contains(it) }
        }
        if (bendy.isEmpty() || n == 0) return
        val head = joints.indexOfFirst { it.name == "Head" }
        val headY = if (head >= 0) joints[head].y else Float.MAX_VALUE
        val reach = height * 0.07f
        val active = BooleanArray(n)
        var activeCount = 0
        for (i in 0 until n) {
            val o = i * 8
            if (cand[o] == head && candW[o] > 0.9f) continue
            if (surface.y(i) > headY - height * 0.02f) continue
            var near = garment[i]
            if (!near) for (b in bendy) {
                val dx = surface.x(i) - joints[b].x; val dy = surface.y(i) - joints[b].y; val dz = surface.z(i) - joints[b].z
                if (dx * dx + dy * dy + dz * dz < reach * reach) { near = true; break }
            }
            if (near) { active[i] = true; activeCount++ }
        }
        if (activeCount == 0) return
        var edgeSum = 0f
        var edgeN = 0
        var i = 0
        while (i < n && edgeN < 4000) {
            if (active[i]) surface.forNeighbours(i) { m -> edgeSum += surface.length(i, m); edgeN++ }
            i += 7
        }
        val edge = if (edgeN > 0) edgeSum / edgeN else height * 0.01f
        val lambda = 0.5f
        val steps = (((height * 0.02f) / max(edge, 1e-6f)).let { it * it } / lambda).toInt().coerceIn(4, 30)
        var cur = cand to candW
        var nxt = cand.copyOf() to candW.copyOf()
        val ids = IntArray(8 * 70)
        val ws = FloatArray(8 * 70)
        for (step in 0 until steps) {
            val (c0, w0) = cur
            val (c1, w1) = nxt
            for (p in 0 until n) {
                val o = p * 8
                if (!active[p]) {
                    if (step == 0) continue
                    for (k in 0 until 8) { c1[o + k] = c0[o + k]; w1[o + k] = w0[o + k] }
                    continue
                }
                var deg = 0
                surface.forNeighbours(p) { deg++ }
                if (deg == 0 || deg > 64) { for (k in 0 until 8) { c1[o + k] = c0[o + k]; w1[o + k] = w0[o + k] }; continue }
                var count = 0
                fun add(owner: Int, share: Float) {
                    val q = owner * 8
                    for (k in 0 until 8) {
                        val j = c0[q + k]
                        if (j < 0 || w0[q + k] <= 0f) continue
                        var found = -1
                        for (e in 0 until count) if (ids[e] == j) { found = e; break }
                        if (found >= 0) ws[found] += w0[q + k] * share
                        else if (count < ids.size) { ids[count] = j; ws[count] = w0[q + k] * share; count++ }
                    }
                }
                add(p, 1f - lambda)
                val each = lambda / deg
                surface.forNeighbours(p) { m -> add(m, each) }
                for (k in 0 until 8) { c1[o + k] = -1; w1[o + k] = 0f }
                for (e in 0 until count) insert(c1, w1, p, ids[e], ws[e])
            }
            val t = cur; cur = nxt; nxt = t
        }
        if (cur.first !== cand) {
            System.arraycopy(cur.first, 0, cand, 0, cand.size)
            System.arraycopy(cur.second, 0, candW, 0, candW.size)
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
