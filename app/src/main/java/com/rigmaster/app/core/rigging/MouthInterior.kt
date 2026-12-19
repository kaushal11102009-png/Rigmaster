package com.rigmaster.app.core.rigging

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** One piece of the mouth interior. Every vertex follows a single bone (Head or Jaw). */
class MouthPart(
    val name: String, val positions: FloatArray, val normals: FloatArray, val indices: IntArray,
    val joint: Int, val color: FloatArray, val roughness: Float
)

/**
 * Models with painted, closed lips have no mouth inside, so an open jaw only smears the lips. The plan cuts
 * a thin slit along the lip line and builds a dark cavity, teeth and a tongue behind it that follow the
 * Head and Jaw bones. It only changes the rigged copy; the original file is never touched.
 */
class MouthPlan(
    val centreX: Float, val seamY: Float, val frontZ: Float, val halfWidth: Float, val halfHeight: Float,
    val headHeight: Float, val parts: List<MouthPart>, val removed: List<BooleanArray>
) {
    /** True for points near the mouth, where the preview must not merge vertices. */
    fun near(x: Float, y: Float, z: Float): Boolean {
        val u = (x - centreX) / (halfWidth * 2.4f)
        val v = (y - seamY) / (headHeight * 0.12f)
        return u * u + v * v < 1f && z > frontZ - headHeight * 0.1f
    }
}

object MouthInterior {
    /** Turned off from the screens when the model already has a real mouth. */
    @Volatile var enabled = true

    private var cache: Triple<Geometry, List<Joint>, MouthPlan?>? = null

    fun plan(g: Geometry, joints: List<Joint>): MouthPlan? {
        if (!enabled) return null
        cache?.let { if (it.first === g && it.second == joints) return it.third }
        val made = try { build(g, joints) } catch (e: Exception) { null }
        cache = Triple(g, joints.toList(), made)
        return made
    }

    private fun build(g: Geometry, joints: List<Joint>): MouthPlan? {
        fun find(n: String) = joints.indexOfFirst { it.name == n }
        val up = find("UpperLip"); val low = find("LowerLip"); val jaw = find("Jaw"); val head = find("Head")
        val cl = find("MouthCorner_L"); val cr = find("MouthCorner_R"); val tip = find("JawTip")
        if (listOf(up, low, jaw, head, cl, cr, tip).any { it < 0 }) return null
        val top = g.hi[1]
        val bottom = joints[tip].y - (top - joints[tip].y) * 0.03f
        val hh = top - bottom
        val cx = (joints[up].x + joints[low].x) / 2
        val seam = (joints[up].y + joints[low].y) / 2
        val zf = (joints[up].z + joints[low].z) / 2
        val a = abs(joints[cl].x - joints[cr].x) / 2 * 0.9f

        // Size of the triangles around the mouth, so the slit is wide enough to be cut cleanly.
        val positions = g.positionList
        var edgeSum = 0f
        var edgeN = 0
        for ((k, tri) in g.triangles.withIndex()) {
            val p = positions[k]
            var t = 0
            while (t + 2 < tri.size) {
                val i = tri[t]
                val x = p[i * 3]; val y = p[i * 3 + 1]; val z = p[i * 3 + 2]
                if (abs(x - cx) < a && abs(y - seam) < hh * 0.05f && z > zf - hh * 0.05f) {
                    val j = tri[t + 1]
                    edgeSum += sqrt((p[j * 3] - x) * (p[j * 3] - x) + (p[j * 3 + 1] - y) * (p[j * 3 + 1] - y) + (p[j * 3 + 2] - z) * (p[j * 3 + 2] - z))
                    edgeN++
                }
                t += 3
            }
        }
        val edge = if (edgeN > 0) edgeSum / edgeN else hh * 0.01f
        val b = max(edge * 1.1f, hh * 0.007f)

        val removed = ArrayList<BooleanArray>()
        for ((k, tri) in g.triangles.withIndex()) {
            val p = positions[k]
            val flags = BooleanArray(tri.size / 3)
            for (t in flags.indices) {
                var x = 0f; var y = 0f; var z = 0f
                for (m in 0..2) { x += p[tri[t * 3 + m] * 3]; y += p[tri[t * 3 + m] * 3 + 1]; z += p[tri[t * 3 + m] * 3 + 2] }
                x /= 3; y /= 3; z /= 3
                val u = (x - cx) / a
                val v = (y - seam) / b
                flags[t] = u * u + v * v < 1f && z > zf - hh * 0.04f
            }
            removed.add(flags)
        }
        if (removed.sumOf { f -> f.count { it } } < 4) return null

        val cavity = ellipsoid(cx, seam - hh * 0.035f, zf - hh * 0.05f, a * 1.15f, hh * 0.085f, hh * 0.042f)
        val tongue = ellipsoid(cx, seam - hh * 0.05f, zf - hh * 0.045f, a * 0.48f, hh * 0.014f, hh * 0.034f)
        val upperTeeth = band(cx, seam + b + hh * 0.004f - hh * 0.026f, seam + b + hh * 0.004f, zf - hh * 0.04f, a * 0.78f, hh * 0.04f, hh * 0.006f)
        val lowerTeeth = band(cx, seam - b - hh * 0.004f, seam - b - hh * 0.004f + hh * 0.02f, zf - hh * 0.04f, a * 0.74f, hh * 0.038f, hh * 0.006f)
        val parts = listOf(
            MouthPart("MouthCavity", cavity.first, cavity.second, cavity.third, head, floatArrayOf(0.06f, 0.015f, 0.02f, 1f), 0.9f),
            MouthPart("UpperTeeth", upperTeeth.first, upperTeeth.second, upperTeeth.third, head, floatArrayOf(0.93f, 0.92f, 0.88f, 1f), 0.35f),
            MouthPart("LowerTeeth", lowerTeeth.first, lowerTeeth.second, lowerTeeth.third, jaw, floatArrayOf(0.93f, 0.92f, 0.88f, 1f), 0.35f),
            MouthPart("Tongue", tongue.first, tongue.second, tongue.third, jaw, floatArrayOf(0.78f, 0.28f, 0.32f, 1f), 0.5f)
        )
        return MouthPlan(cx, seam, zf, a, b, hh, parts, removed)
    }

    private fun ellipsoid(cx: Float, cy: Float, cz: Float, rx: Float, ry: Float, rz: Float): Triple<FloatArray, FloatArray, IntArray> {
        val lat = 10
        val lon = 16
        val pos = ArrayList<Float>(); val nor = ArrayList<Float>(); val idx = ArrayList<Int>()
        for (i in 0..lat) {
            val phi = PI.toFloat() * i / lat
            for (j in 0..lon) {
                val th = 2 * PI.toFloat() * j / lon
                val x = sin(phi) * cos(th); val y = cos(phi); val z = sin(phi) * sin(th)
                pos.add(cx + rx * x); pos.add(cy + ry * y); pos.add(cz + rz * z)
                var nx = x / rx; var ny = y / ry; var nz = z / rz
                val len = max(sqrt(nx * nx + ny * ny + nz * nz), 1e-9f)
                nor.add(nx / len); nor.add(ny / len); nor.add(nz / len)
            }
        }
        for (i in 0 until lat) for (j in 0 until lon) {
            val a = i * (lon + 1) + j; val b = a + lon + 1
            idx.add(a); idx.add(b); idx.add(a + 1); idx.add(a + 1); idx.add(b); idx.add(b + 1)
        }
        return Triple(pos.toFloatArray(), nor.toFloatArray(), idx.toIntArray())
    }

    /** A curved strip standing for a row of teeth: an arc of width 2*arcA and depth arcB, between two heights. */
    private fun band(cx: Float, y0: Float, y1: Float, zc: Float, arcA: Float, arcB: Float, thick: Float): Triple<FloatArray, FloatArray, IntArray> {
        val steps = 14
        val pos = ArrayList<Float>(); val nor = ArrayList<Float>(); val idx = ArrayList<Int>()
        fun quad(p: Array<FloatArray>, n: FloatArray) {
            val base = pos.size / 3
            for (v in p) { pos.add(v[0]); pos.add(v[1]); pos.add(v[2]); nor.add(n[0]); nor.add(n[1]); nor.add(n[2]) }
            idx.add(base); idx.add(base + 1); idx.add(base + 2); idx.add(base); idx.add(base + 2); idx.add(base + 3)
        }
        fun at(i: Int): Triple<FloatArray, Float, Float> {
            val th = (-0.5f + i.toFloat() / steps) * PI.toFloat() * 0.9f
            val x = cx + arcA * sin(th)
            val z = zc - arcB * (1 - cos(th))
            var nx = arcB * sin(th); var nz = arcA * cos(th)
            val len = max(sqrt(nx * nx + nz * nz), 1e-9f)
            nx /= len; nz /= len
            return Triple(floatArrayOf(x, z), nx, nz)
        }
        for (i in 0 until steps) {
            val (p0, nx0, nz0) = at(i)
            val (p1, nx1, nz1) = at(i + 1)
            fun v(p: FloatArray, nx: Float, nz: Float, y: Float, s: Float) = floatArrayOf(p[0] + nx * thick * s, y, p[1] + nz * thick * s)
            val mx = (nx0 + nx1) / 2; val mz = (nz0 + nz1) / 2
            // front, back, top and bottom faces
            quad(arrayOf(v(p0, nx0, nz0, y0, 1f), v(p1, nx1, nz1, y0, 1f), v(p1, nx1, nz1, y1, 1f), v(p0, nx0, nz0, y1, 1f)), floatArrayOf(mx, 0f, mz))
            quad(arrayOf(v(p1, nx1, nz1, y0, -1f), v(p0, nx0, nz0, y0, -1f), v(p0, nx0, nz0, y1, -1f), v(p1, nx1, nz1, y1, -1f)), floatArrayOf(-mx, 0f, -mz))
            quad(arrayOf(v(p0, nx0, nz0, y1, 1f), v(p1, nx1, nz1, y1, 1f), v(p1, nx1, nz1, y1, -1f), v(p0, nx0, nz0, y1, -1f)), floatArrayOf(0f, 1f, 0f))
            quad(arrayOf(v(p0, nx0, nz0, y0, -1f), v(p1, nx1, nz1, y0, -1f), v(p1, nx1, nz1, y0, 1f), v(p0, nx0, nz0, y0, 1f)), floatArrayOf(0f, -1f, 0f))
        }
        return Triple(pos.toFloatArray(), nor.toFloatArray(), idx.toIntArray())
    }
}
