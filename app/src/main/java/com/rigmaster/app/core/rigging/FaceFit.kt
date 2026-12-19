package com.rigmaster.app.core.rigging

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Places face bones (eyes, lids, brows, nose, mouth, jaw, cheeks, ears) on a front-facing (+Z) head.
 * Eyes are found from the white of the eyes when the texture colours are known, otherwise by
 * head proportions.
 */
class FaceFit(
    private val surface: Surface, private val colors: IntArray?,
    private val chin: Float, private val top: Float, private val cx: Float
) {
    val warnings = ArrayList<String>()
    var eyesFromTexture = false
        private set

    fun fit(joints: MutableList<Joint>, head: Int) {
        val h = top - chin
        val region = (0 until surface.count).filter { surface.y(it) > chin - h * 0.02f && surface.y(it) <= top }
        var minX = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE
        var minZ = Float.MAX_VALUE
        var maxZ = -Float.MAX_VALUE
        for (i in region) {
            if (surface.y(i) < chin + h * 0.3f || surface.y(i) > chin + h * 0.7f) continue
            minX = min(minX, surface.x(i)); maxX = max(maxX, surface.x(i))
            minZ = min(minZ, surface.z(i)); maxZ = max(maxZ, surface.z(i))
        }
        val w = maxX - minX
        val zc = (minZ + maxZ) / 2

        /** Front surface of the face at (x, y), or the head centre depth when nothing is there. */
        fun front(x: Float, y: Float, reach: Float = h * 0.03f): Float {
            var best = -Float.MAX_VALUE
            for (i in region) {
                if (abs(surface.x(i) - x) > reach || abs(surface.y(i) - y) > reach || surface.z(i) < zc - h * 0.05f) continue
                best = max(best, surface.z(i))
            }
            return if (best == -Float.MAX_VALUE) maxZ else best
        }

        // Eyes: white pixels in the upper front of the head.
        var eyeY = chin + h * 0.48f
        val eye = HashMap<Float, FloatArray>()
        if (colors != null) {
            val whites = region.filter {
                val c = colors[it]
                val r = c shr 16 and 255
                val g = c shr 8 and 255
                val b = c and 255
                surface.y(it) > chin + h * 0.3f && surface.y(it) < chin + h * 0.8f && surface.z(it) > zc &&
                    min(r, min(g, b)) > 205 && max(r, max(g, b)) - min(r, min(g, b)) < 28
            }
            for (s in listOf(1f, -1f)) {
                val side = whites.filter { (surface.x(it) - cx) * s > w * 0.05f }
                if (side.size < 8) continue
                val medianY = side.map { surface.y(it) }.sorted()[side.size / 2]
                val near = side.filter { abs(surface.y(it) - medianY) < h * 0.09f }
                if (near.size < 8) continue
                eye[s] = floatArrayOf(
                    near.map { surface.x(it) }.average().toFloat(),
                    near.map { surface.y(it) }.average().toFloat(),
                    near.map { surface.z(it) }.average().toFloat()
                )
            }
        }
        if (eye.size == 2) {
            eyesFromTexture = true
            eyeY = (eye[1f]!![1] + eye[-1f]!![1]) / 2
        } else {
            warnings.add("Eyes were placed by head proportions. Check the eye joints.")
            for (s in listOf(1f, -1f)) {
                val x = cx + s * w * 0.2f
                eye[s] = floatArrayOf(x, eyeY, front(x, eyeY) - h * 0.03f)
            }
        }
        val ex = (abs(eye[1f]!![0] - cx) + abs(eye[-1f]!![0] - cx)) / 2
        val eyeSize = w * 0.09f

        fun add(name: String, parent: Int, x: Float, y: Float, z: Float, radius: Float): Int {
            joints.add(Joint(name, parent, x, y, z, true, radius))
            return joints.size - 1
        }
        fun surfaceBone(name: String, parent: Int, x: Float, y: Float, radius: Float, inset: Float = 0.012f) =
            add(name, parent, x, y, front(x, y) - h * inset, radius)

        // Mouth, nose and jaw are placed from the measured chin-to-eye distance, because the top of the
        // head (hair) makes the whole head height unreliable.
        val e0 = max(eyeY - chin, h * 0.2f)
        val mouthY = mouthFromColours(region, zc, w, e0) ?: (chin + e0 * 0.3f).also {
            warnings.add("The mouth was placed by head proportions. Check the mouth joints.")
        }
        val noseY = chin + e0 * 0.58f
        val hinge = add("Jaw", head, cx, chin + e0 * 0.62f, zc - w * 0.02f, h * 0.3f)
        add("JawTip", hinge, cx, chin + h * 0.03f, front(cx, chin + h * 0.06f) - h * 0.02f, 0f)
        for ((name, s) in listOf("L" to 1f, "R" to -1f)) {
            val e = eye[s]!!
            add("Eye_$name", head, e[0], e[1], e[2], h * 0.085f)
            surfaceBone("EyelidUpper_$name", head, e[0], e[1] + h * 0.045f, h * 0.05f)
            surfaceBone("EyelidLower_$name", head, e[0], e[1] - h * 0.04f, h * 0.05f)
            val browY = e[1] + h * 0.115f
            surfaceBone("BrowInner_$name", head, cx + s * (ex - eyeSize), browY, h * 0.065f)
            surfaceBone("BrowMid_$name", head, cx + s * ex, browY + h * 0.01f, h * 0.065f)
            surfaceBone("BrowOuter_$name", head, cx + s * (ex + eyeSize), browY, h * 0.065f)
            surfaceBone("Cheek_$name", head, cx + s * ex * 1.25f, chin + e0 * 0.55f, h * 0.12f, 0.0f)
            surfaceBone("NoseWing_$name", head, cx + s * w * 0.045f, noseY - e0 * 0.03f, h * 0.05f)
            surfaceBone("MouthCorner_$name", jointIndex(joints, "Jaw"), cx + s * w * 0.13f, mouthY, h * 0.06f)
            // Ears: the sides of the head at eye height.
            var ear = cx + s * w / 2
            for (i in region) {
                if (abs(surface.y(i) - (eyeY - h * 0.06f)) < h * 0.06f && abs(surface.z(i) - zc) < w * 0.35f) {
                    if ((surface.x(i) - cx) * s > (ear - cx) * s) ear = surface.x(i)
                }
            }
            add("Ear_$name", head, ear - s * w * 0.03f, eyeY - h * 0.06f, zc, h * 0.12f)
        }
        surfaceBone("Nose", head, cx, noseY, h * 0.06f, 0.0f)
        surfaceBone("UpperLip", head, cx, mouthY + e0 * 0.04f, h * 0.05f)
        add("LowerLip", jointIndex(joints, "Jaw"), cx, mouthY - e0 * 0.05f, front(cx, mouthY - e0 * 0.05f) - h * 0.012f, h * 0.05f)
    }

    /**
     * The mouth is the row of the centre strip of the face whose colour differs most from the skin.
     * Only rows between the chin and the nose are searched. Returns null when no row stands out.
     */
    private fun mouthFromColours(region: List<Int>, zc: Float, w: Float, e0: Float): Float? {
        val c = colors ?: return null
        val lo = chin + e0 * 0.08f
        val hi = chin + e0 * 0.5f
        val strip = region.filter {
            abs(surface.x(it) - cx) < w * 0.1f && surface.z(it) > zc && surface.y(it) in lo..hi
        }
        if (strip.size < 40) return null
        // Skin colour comes from the cheeks, because the strip itself is mostly mouth.
        val cheeks = region.filter {
            val dx = abs(surface.x(it) - cx)
            dx > w * 0.18f && dx < w * 0.32f && surface.z(it) > zc && surface.y(it) in lo..hi
        }
        if (cheeks.size < 40) return null
        fun channel(shift: Int) = cheeks.map { (c[it] shr shift) and 255 }.sorted()[cheeks.size / 2]
        val sr = channel(16); val sg = channel(8); val sb = channel(0)
        val bins = 14
        val sum = FloatArray(bins)
        val count = IntArray(bins)
        val step = (hi - lo) / bins
        for (i in strip) {
            val k = ((surface.y(i) - lo) / step).toInt().coerceIn(0, bins - 1)
            val d = abs(((c[i] shr 16) and 255) - sr) + abs(((c[i] shr 8) and 255) - sg) + abs((c[i] and 255) - sb)
            sum[k] += d.toFloat(); count[k]++
        }
        var best = -1
        var bestScore = 0f
        for (k in 0 until bins) {
            if (count[k] < 6) continue
            // Average with the neighbours so a single dark speck does not win.
            var a = 0f; var n = 0
            for (j in (k - 1)..(k + 1)) if (j in 0 until bins) { a += sum[j]; n += count[j] }
            val score = a / n
            if (score > bestScore) { bestScore = score; best = k }
        }
        return if (best >= 0 && bestScore > 30f) lo + step * (best + 0.5f) else null
    }

    private fun jointIndex(joints: List<Joint>, name: String) = joints.indexOfFirst { it.name == name }
}
