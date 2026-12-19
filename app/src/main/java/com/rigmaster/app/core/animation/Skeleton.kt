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
 * A light copy of the model for live preview: nearby surface points are merged into one, so a model
 * with 100,000+ vertices becomes a few thousand triangles that a phone can skin and draw every frame.
 */
class PreviewMesh(
    val rest: FloatArray, val ids: ShortArray, val weights: FloatArray,
    val colors: IntArray, val triangles: IntArray
) {
    val count get() = rest.size / 3

    /** Moves every point with the skeleton's current pose. */
    fun skin(skeleton: Skeleton, out: FloatArray) {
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
            out[i * 3] = ox; out[i * 3 + 1] = oy; out[i * 3 + 2] = oz
        }
    }

    companion object {
        private const val FALLBACK = 0xFFA9BCDD.toInt()

        fun build(g: Geometry, ids: ShortArray, weights: FloatArray, cellsAcross: Int = 110): PreviewMesh {
            val surface = g.surface
            val n = surface.count
            // Colour of every welded point (the first vertex that maps to it).
            val colour = IntArray(n) { FALLBACK }
            val seen = BooleanArray(n)
            g.vertexColors?.let { all ->
                for ((prim, map) in surface.pointOf.withIndex()) {
                    val c = all.getOrNull(prim) ?: continue
                    for (v in map.indices) if (!seen[map[v]] && v < c.size) { colour[map[v]] = c[v]; seen[map[v]] = true }
                }
            }
            val cell = max(g.hi[0] - g.lo[0], max(g.hi[1] - g.lo[1], g.hi[2] - g.lo[2])) / cellsAcross
            val key = HashMap<Long, Int>(8192)
            val cluster = IntArray(n)
            val sum = ArrayList<FloatArray>()   // x, y, z, r, g, b, count
            for (i in 0 until n) {
                val cx = ((surface.x(i) - g.lo[0]) / cell).toLong()
                val cy = ((surface.y(i) - g.lo[1]) / cell).toLong()
                val cz = ((surface.z(i) - g.lo[2]) / cell).toLong()
                val k = (cx shl 42) or (cy shl 21) or cz
                val id = key.getOrPut(k) { sum.add(FloatArray(7)); sum.size - 1 }
                cluster[i] = id
                val s = sum[id]
                val c = colour[i]
                s[0] += surface.x(i); s[1] += surface.y(i); s[2] += surface.z(i)
                s[3] += (c shr 16 and 255); s[4] += (c shr 8 and 255); s[5] += (c and 255); s[6] += 1f
            }
            val m = sum.size
            // The member closest to the average lends its skin weights.
            val best = IntArray(m) { -1 }
            val bestD = FloatArray(m) { Float.MAX_VALUE }
            for (i in 0 until n) {
                val s = sum[cluster[i]]
                val dx = surface.x(i) - s[0] / s[6]; val dy = surface.y(i) - s[1] / s[6]; val dz = surface.z(i) - s[2] / s[6]
                val d = dx * dx + dy * dy + dz * dz
                if (d < bestD[cluster[i]]) { bestD[cluster[i]] = d; best[cluster[i]] = i }
            }
            val rest = FloatArray(m * 3)
            val pid = ShortArray(m * 4)
            val pw = FloatArray(m * 4)
            val col = IntArray(m)
            for (c in 0 until m) {
                val s = sum[c]
                val src = best[c]
                rest[c * 3] = surface.x(src); rest[c * 3 + 1] = surface.y(src); rest[c * 3 + 2] = surface.z(src)
                for (k in 0..3) { pid[c * 4 + k] = ids[src * 4 + k]; pw[c * 4 + k] = weights[src * 4 + k] }
                col[c] = (255 shl 24) or ((s[3] / s[6]).toInt() shl 16) or ((s[4] / s[6]).toInt() shl 8) or (s[5] / s[6]).toInt()
            }
            val tris = ArrayList<Int>()
            for ((prim, tri) in g.triangles.withIndex()) {
                val map = surface.pointOf[prim]
                var t = 0
                while (t + 2 < tri.size) {
                    val a = cluster[map[tri[t]]]; val b = cluster[map[tri[t + 1]]]; val c = cluster[map[tri[t + 2]]]
                    if (a != b && b != c && a != c) { tris.add(a); tris.add(b); tris.add(c) }
                    t += 3
                }
            }
            return PreviewMesh(rest, pid, pw, col, tris.toIntArray())
        }
    }
}
