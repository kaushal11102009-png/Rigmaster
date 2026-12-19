package com.rigmaster.app.core.animation

import com.rigmaster.app.core.rigging.Geometry
import com.rigmaster.app.core.rigging.Joint
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sqrt

/** Plays animation clips on a rig: gives every joint a 3x4 matrix that moves rest-pose points to the posed ones. */
class Skeleton(val joints: List<Joint>) {
    val count = joints.size
    private val order: IntArray
    private val restLocal = FloatArray(count * 3)
    private val rotation = FloatArray(count * 4)
    private val translation = FloatArray(count * 3)
    private val worldRot = FloatArray(count * 9)
    private val worldPos = FloatArray(count * 3)

    /** Rows of the skin matrices: m[j*12 + r*4 + c]. */
    val matrices = FloatArray(count * 12)

    init {
        val done = BooleanArray(count)
        val list = ArrayList<Int>()
        fun visit(i: Int) {
            if (done[i]) return
            done[i] = true
            val p = joints[i].parent
            if (p in 0 until count && p != i) visit(p)
            list.add(i)
        }
        for (i in 0 until count) visit(i)
        order = list.toIntArray()
        for (i in 0 until count) {
            val p = joints[i].parent.let { if (it in 0 until count && it != i) joints[it] else null }
            restLocal[i * 3] = joints[i].x - (p?.x ?: 0f)
            restLocal[i * 3 + 1] = joints[i].y - (p?.y ?: 0f)
            restLocal[i * 3 + 2] = joints[i].z - (p?.z ?: 0f)
        }
    }

    /** Applies the clips (each with its own time, in seconds, looped) and rebuilds the matrices. */
    fun pose(clips: List<AnimClip>, times: List<Float>) {
        for (i in 0 until count) {
            rotation[i * 4] = 0f; rotation[i * 4 + 1] = 0f; rotation[i * 4 + 2] = 0f; rotation[i * 4 + 3] = 1f
            translation[i * 3] = restLocal[i * 3]; translation[i * 3 + 1] = restLocal[i * 3 + 1]; translation[i * 3 + 2] = restLocal[i * 3 + 2]
        }
        for ((c, clip) in clips.withIndex()) {
            val length = max(clip.seconds, 1e-3f)
            var t = times[c] % length
            if (t < 0f) t += length
            val f = t * clip.fps
            val a = floor(f).toInt().coerceIn(0, clip.frames - 1)
            val b = (a + 1).coerceAtMost(clip.frames - 1)
            val k = f - a
            for (track in clip.tracks) {
                if (track.joint !in 0 until count) continue
                track.rotations?.let { r ->
                    val o = track.joint * 4
                    var dot = 0f
                    for (e in 0..3) dot += r[a * 4 + e] * r[b * 4 + e]
                    val s = if (dot < 0f) -1f else 1f
                    var len = 0f
                    for (e in 0..3) {
                        val v = r[a * 4 + e] * (1 - k) + s * r[b * 4 + e] * k
                        rotation[o + e] = v
                        len += v * v
                    }
                    len = sqrt(len)
                    if (len > 1e-9f) for (e in 0..3) rotation[o + e] /= len
                }
                track.translations?.let { tr ->
                    val o = track.joint * 3
                    for (e in 0..2) translation[o + e] = tr[a * 3 + e] * (1 - k) + tr[b * 3 + e] * k
                }
            }
        }
        for (i in order) {
            val p = joints[i].parent.let { if (it in 0 until count && it != i) it else -1 }
            val r = rotationMatrix(rotation, i * 4)
            if (p < 0) {
                for (e in 0..8) worldRot[i * 9 + e] = r[e]
                for (e in 0..2) worldPos[i * 3 + e] = translation[i * 3 + e]
            } else {
                for (row in 0..2) for (col in 0..2) {
                    var s = 0f
                    for (m in 0..2) s += worldRot[p * 9 + row * 3 + m] * r[m * 3 + col]
                    worldRot[i * 9 + row * 3 + col] = s
                }
                for (row in 0..2) {
                    var s = worldPos[p * 3 + row]
                    for (m in 0..2) s += worldRot[p * 9 + row * 3 + m] * translation[i * 3 + m]
                    worldPos[i * 3 + row] = s
                }
            }
            // Skin matrix: posed = R * (v - rest) + pos
            val j = joints[i]
            for (row in 0..2) {
                val base = i * 12 + row * 4
                for (col in 0..2) matrices[base + col] = worldRot[i * 9 + row * 3 + col]
                matrices[base + 3] = worldPos[i * 3 + row] -
                    (worldRot[i * 9 + row * 3] * j.x + worldRot[i * 9 + row * 3 + 1] * j.y + worldRot[i * 9 + row * 3 + 2] * j.z)
            }
        }
    }

    private fun rotationMatrix(q: FloatArray, o: Int): FloatArray {
        val x = q[o]; val y = q[o + 1]; val z = q[o + 2]; val w = q[o + 3]
        return floatArrayOf(
            1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w),
            2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w),
            2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)
        )
    }
}

/**
 * A light copy of the model for live preview. Vertices that are close in space AND in the texture are
 * merged, so the textures stay sharp while a 100,000+ vertex model becomes a few ten-thousand triangles
 * that a phone can skin and draw every frame.
 */
class PreviewMesh(val layers: List<Layer>) {
    class Layer(
        val rest: FloatArray, val ids: ShortArray, val weights: FloatArray,
        val uv: FloatArray?, val colors: IntArray?, val fill: Int, val image: ByteArray?, val triangles: IntArray
    ) {
        val count get() = rest.size / 3
        val posed = FloatArray(rest.size)

        /** Moves every point with the skeleton's current pose. */
        fun skin(skeleton: Skeleton) {
            val m = skeleton.matrices
            for (i in 0 until count) {
                val x = rest[i * 3]; val y = rest[i * 3 + 1]; val z = rest[i * 3 + 2]
                var ox = 0f; var oy = 0f; var oz = 0f
                for (k in 0..3) {
                    val w = weights[i * 4 + k]
                    if (w <= 0f) continue
                    val b = ids[i * 4 + k] * 12
                    ox += w * (m[b] * x + m[b + 1] * y + m[b + 2] * z + m[b + 3])
                    oy += w * (m[b + 4] * x + m[b + 5] * y + m[b + 6] * z + m[b + 7])
                    oz += w * (m[b + 8] * x + m[b + 9] * y + m[b + 10] * z + m[b + 11])
                }
                posed[i * 3] = ox; posed[i * 3 + 1] = oy; posed[i * 3 + 2] = oz
            }
        }
    }

    val triangleCount get() = layers.sumOf { it.triangles.size / 3 }

    fun skin(skeleton: Skeleton) { for (l in layers) l.skin(skeleton) }

    companion object {
        private const val FALLBACK = 0xFFA9BCDD.toInt()

        fun build(g: Geometry, joints: List<Joint>, ids: ShortArray, weights: FloatArray, maxTriangles: Int = 40_000, headDetail: Float = 1f, headOnly: Boolean = false): PreviewMesh {
            val meshes = com.rigmaster.app.core.importer.DrawMeshes.build(g)
            require(meshes.size == g.surface.pointOf.size) { "The model could not be prepared for preview." }
            val plan = com.rigmaster.app.core.rigging.MouthInterior.plan(g, joints)
            // The face carries the painted detail, so from the neck up vertices are merged much less.
            val headY = joints.firstOrNull { it.name == "Head" }?.let { it.y - (g.hi[1] - g.lo[1]) * 0.03f } ?: Float.MAX_VALUE
            var across = 150
            var result = layers(g, meshes, ids, weights, across, plan, headY, headDetail, headOnly)
            var tries = 0
            while (result.sumOf { it.triangles.size / 3 } > maxTriangles && tries < 8) {
                across = (across * 0.82f).toInt().coerceAtLeast(30)
                result = layers(g, meshes, ids, weights, across, plan, headY, headDetail, headOnly)
                tries++
            }
            // The mouth interior is drawn first, so the face skin covers it except at the slit.
            val inside = plan?.parts?.map { part ->
                val n = part.positions.size / 3
                val pid = ShortArray(n * 4)
                val pw = FloatArray(n * 4)
                for (i in 0 until n) { pid[i * 4] = part.joint.toShort(); pw[i * 4] = 1f }
                val c = part.color
                val fill = (255 shl 24) or ((c[0] * 255).toInt() shl 16) or ((c[1] * 255).toInt() shl 8) or (c[2] * 255).toInt()
                Layer(part.positions, pid, pw, null, null, fill, null, part.indices)
            } ?: emptyList()
            return PreviewMesh(inside + result)
        }

        private fun layers(
            g: Geometry, meshes: List<com.rigmaster.app.core.importer.DrawMesh>,
            ids: ShortArray, weights: FloatArray, across: Int, plan: com.rigmaster.app.core.rigging.MouthPlan?,
            headY: Float, headDetail: Float, headOnly: Boolean
        ): List<Layer> {
            val surface = g.surface
            val cell = max(g.hi[0] - g.lo[0], max(g.hi[1] - g.lo[1], g.hi[2] - g.lo[2])) / across
            val out = ArrayList<Layer>()
            for ((k, m) in meshes.withIndex()) {
                val n = m.positions.size / 3
                if (n == 0 || m.indices.isEmpty()) continue
                val map = surface.pointOf[k]
                val colours = g.vertexColors?.getOrNull(k)
                val uvs = m.uvs
                // Texture islands are the connected pieces of the index graph; merging across a seam would sample the gap.
                val parent = IntArray(n) { it }
                fun find(x: Int): Int { var r = x; while (parent[r] != r) r = parent[r]; var c = x; while (parent[c] != r) { val nx = parent[c]; parent[c] = r; c = nx }; return r }
                var q = 0
                while (q + 2 < m.indices.size) {
                    val ra = find(m.indices[q]); val rb = find(m.indices[q + 1]); val rc = find(m.indices[q + 2])
                    parent[rb] = ra; parent[find(rc)] = find(ra)
                    q += 3
                }
                val key = HashMap<Pair<Long, Int>, Int>(8192)
                val cluster = IntArray(n)
                val cellOf = LongArray(n)
                val cellSum = HashMap<Long, FloatArray>()   // x y z count, over every vertex of a cell, whatever its island
                val sum = ArrayList<FloatArray>()   // x y z u v r g b count
                val gone = plan?.removed?.getOrNull(k)?.takeIf { it.size == m.indices.size / 3 }
                for (v in 0 until n) {
                    val size = if (m.positions[v * 3 + 1] >= headY) cell * headDetail else cell
                    val cx = ((m.positions[v * 3] - g.lo[0]) / size).toLong()
                    val cy = ((m.positions[v * 3 + 1] - g.lo[1]) / size).toLong()
                    val cz = ((m.positions[v * 3 + 2] - g.lo[2]) / size).toLong()
                    var packed = (cx shl 40) or (cy shl 20) or cz
                    if (size != cell) packed = packed or (1L shl 62)
                    val island = if (uvs != null) find(v) else 0
                    // Around the mouth every vertex stays on its own so the slit is not closed up.
                    if (plan != null && plan.near(m.positions[v * 3], m.positions[v * 3 + 1], m.positions[v * 3 + 2])) packed = -1L - v
                    val id = key.getOrPut(packed to island) { sum.add(FloatArray(9)); sum.size - 1 }
                    cluster[v] = id
                    cellOf[v] = packed
                    val cs = cellSum.getOrPut(packed) { FloatArray(4) }
                    cs[0] += m.positions[v * 3]; cs[1] += m.positions[v * 3 + 1]; cs[2] += m.positions[v * 3 + 2]; cs[3] += 1f
                    val s = sum[id]
                    s[0] += m.positions[v * 3]; s[1] += m.positions[v * 3 + 1]; s[2] += m.positions[v * 3 + 2]
                    if (uvs != null) { s[3] += uvs[v * 2]; s[4] += uvs[v * 2 + 1] }
                    val c = colours?.getOrNull(v) ?: FALLBACK
                    s[5] += (c shr 16 and 255); s[6] += (c shr 8 and 255); s[7] += (c and 255)
                    s[8] += 1f
                }
                val count = sum.size
                // Pieces of texture that meet at a seam must share their corner positions exactly, otherwise
                // cracks open between them. So a corner is placed at the mean of its whole cell, whatever the
                // piece, and takes the skin weights of the vertex nearest to that mean.
                val cellRep = HashMap<Long, Int>()
                val cellRepD = HashMap<Long, Float>()
                val best = IntArray(count) { -1 }
                val bestD = FloatArray(count) { Float.MAX_VALUE }
                for (v in 0 until n) {
                    val cs = cellSum[cellOf[v]]!!
                    val dx = m.positions[v * 3] - cs[0] / cs[3]
                    val dy = m.positions[v * 3 + 1] - cs[1] / cs[3]
                    val dz = m.positions[v * 3 + 2] - cs[2] / cs[3]
                    val d = dx * dx + dy * dy + dz * dz
                    if (d < (cellRepD[cellOf[v]] ?: Float.MAX_VALUE)) { cellRepD[cellOf[v]] = d; cellRep[cellOf[v]] = v }
                    if (d < bestD[cluster[v]]) { bestD[cluster[v]] = d; best[cluster[v]] = v }
                }
                val rest = FloatArray(count * 3)
                val pid = ShortArray(count * 4)
                val pw = FloatArray(count * 4)
                val uv = if (uvs != null) FloatArray(count * 2) else null
                val col = IntArray(count)
                for (c in 0 until count) {
                    val s = sum[c]
                    val rep = best[c]
                    val cs = cellSum[cellOf[rep]]!!
                    rest[c * 3] = cs[0] / cs[3]; rest[c * 3 + 1] = cs[1] / cs[3]; rest[c * 3 + 2] = cs[2] / cs[3]
                    val src = map[cellRep[cellOf[rep]]!!]
                    for (j in 0..3) { pid[c * 4 + j] = ids[src * 4 + j]; pw[c * 4 + j] = weights[src * 4 + j] }
                    if (uv != null) { uv[c * 2] = uvs!![rep * 2]; uv[c * 2 + 1] = uvs[rep * 2 + 1] }
                    col[c] = (255 shl 24) or ((s[5] / s[8]).toInt() shl 16) or ((s[6] / s[8]).toInt() shl 8) or (s[7] / s[8]).toInt()
                }
                val tris = ArrayList<Int>()
                var t = 0
                while (t + 2 < m.indices.size) {
                    if (gone != null && gone[t / 3]) { t += 3; continue }
                    if (headOnly && (m.positions[m.indices[t] * 3 + 1] + m.positions[m.indices[t + 1] * 3 + 1] + m.positions[m.indices[t + 2] * 3 + 1]) / 3f < headY) { t += 3; continue }
                    val a = cluster[m.indices[t]]; val b = cluster[m.indices[t + 1]]; val c = cluster[m.indices[t + 2]]
                    if (a != b && b != c && a != c) { tris.add(a); tris.add(b); tris.add(c) }
                    t += 3
                }
                if (tris.isEmpty()) continue
                val base = m.color
                val fill = (255 shl 24) or ((base[0] * 255).toInt() shl 16) or ((base[1] * 255).toInt() shl 8) or (base[2] * 255).toInt()
                out.add(Layer(rest, pid, pw, uv, if (colours != null) col else null, fill, m.image, tris.toIntArray()))
            }
            return out
        }
    }
}
