package com.rigmaster.app.core.animation

import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** Motion of one joint: local rotation (x, y, z, w per frame) and/or local translation (x, y, z per frame). */
class JointTrack(val joint: Int, val rotations: FloatArray?, val translations: FloatArray?)

/** A named animation of a rig. Values are the joint's local transform at each frame. */
class AnimClip(val name: String, val fps: Float, val frames: Int, val tracks: List<JointTrack>, val loop: Boolean) {
    val seconds get() = (frames - 1) / fps
}

object Quat {
    val identity get() = floatArrayOf(0f, 0f, 0f, 1f)

    fun aroundX(radians: Float): FloatArray = floatArrayOf(sin(radians / 2), 0f, 0f, cos(radians / 2))
    fun aroundY(radians: Float): FloatArray = floatArrayOf(0f, sin(radians / 2), 0f, cos(radians / 2))
    fun aroundZ(radians: Float): FloatArray = floatArrayOf(0f, 0f, sin(radians / 2), cos(radians / 2))

    /** Turn by z, then y, then x (all around the fixed axes of the parent). */
    fun euler(x: Float, y: Float, z: Float): FloatArray = multiply(aroundZ(z), multiply(aroundY(y), aroundX(x)))

    fun multiply(a: FloatArray, b: FloatArray) = floatArrayOf(
        a[3] * b[0] + a[0] * b[3] + a[1] * b[2] - a[2] * b[1],
        a[3] * b[1] - a[0] * b[2] + a[1] * b[3] + a[2] * b[0],
        a[3] * b[2] + a[0] * b[1] - a[1] * b[0] + a[2] * b[3],
        a[3] * b[3] - a[0] * b[0] - a[1] * b[1] - a[2] * b[2]
    )

    fun inverse(a: FloatArray) = floatArrayOf(-a[0], -a[1], -a[2], a[3])

    fun normalize(a: FloatArray): FloatArray {
        val l = sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2] + a[3] * a[3])
        return if (l < 1e-9f) floatArrayOf(0f, 0f, 0f, 1f) else floatArrayOf(a[0] / l, a[1] / l, a[2] / l, a[3] / l)
    }

    fun rotate(q: FloatArray, v: FloatArray): FloatArray {
        val x = q[0]; val y = q[1]; val z = q[2]; val w = q[3]
        val dot = x * v[0] + y * v[1] + z * v[2]
        val uu = x * x + y * y + z * z
        val cx = y * v[2] - z * v[1]
        val cy = z * v[0] - x * v[2]
        val cz = x * v[1] - y * v[0]
        val k = w * w - uu
        return floatArrayOf(2 * dot * x + k * v[0] + 2 * w * cx, 2 * dot * y + k * v[1] + 2 * w * cy, 2 * dot * z + k * v[2] + 2 * w * cz)
    }
}
