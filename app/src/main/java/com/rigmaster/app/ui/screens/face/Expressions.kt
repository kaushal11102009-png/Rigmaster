package com.rigmaster.app.ui.screens.face

import com.rigmaster.app.core.rigging.Joint
import kotlin.math.cos
import kotlin.math.sin

/** A face pose: how far bones move (as a share of head height) and how far the jaw opens. */
class Expression(val name: String, val emoji: String, val jawDegrees: Float, val moves: List<Move>) {
    /** dx is outward from the middle of the face, dy up, dz forward. side: 0 both, 1 left only, -1 right only. */
    class Move(val bone: String, val dx: Float, val dy: Float, val dz: Float = 0f, val side: Int = 0)

    fun jawRadians(amount: Float) = Math.toRadians((jawDegrees * amount).toDouble()).toFloat()

    /** Movement of every bone in model units, jaw rotation included. */
    fun deltas(joints: List<Joint>, headHeight: Float, amount: Float): Array<FloatArray> =
        compute(joints, headHeight, amount, true)

    /** Movement of the bones without the jaw turning (for animation, where the jaw joint itself rotates). */
    fun moveDeltas(joints: List<Joint>, headHeight: Float, amount: Float): Array<FloatArray> =
        compute(joints, headHeight, amount, false)

    private fun compute(joints: List<Joint>, headHeight: Float, amount: Float, withJaw: Boolean): Array<FloatArray> {
        val out = Array(joints.size) { FloatArray(3) }
        val jaw = joints.indexOfFirst { it.name == "Jaw" }
        val angle = Math.toRadians((jawDegrees * amount).toDouble())
        val c = cos(angle).toFloat()
        val s = sin(angle).toFloat()
        for ((i, j) in joints.withIndex()) {
            if (!j.face) continue
            val right = j.name.endsWith("_R")
            val left = j.name.endsWith("_L")
            for (m in moves) {
                if (!j.name.startsWith(m.bone)) continue
                if (m.side == 1 && !left || m.side == -1 && !right) continue
                out[i][0] += (if (right) -1f else 1f) * m.dx * headHeight * amount
                out[i][1] += m.dy * headHeight * amount
                out[i][2] += m.dz * headHeight * amount
            }
            // Bones hanging from the jaw turn with it.
            var parent = i
            var onJaw = false
            while (parent >= 0) { if (parent == jaw) onJaw = true; parent = joints[parent].parent }
            if (withJaw && onJaw && jaw >= 0) {
                val dy = j.y - joints[jaw].y
                val dz = j.z - joints[jaw].z
                out[i][1] += dy * c - dz * s - dy
                out[i][2] += dy * s + dz * c - dz
            }
        }
        return out
    }

    companion object {
        val all = listOf(
            Expression("Smile", "🙂", 0f, listOf(
                Move("MouthCorner", 0.02f, 0.016f), Move("Cheek", 0.004f, 0.012f), Move("EyelidLower", 0f, 0.008f),
                Move("UpperLip", 0f, 0.004f)
            )),
            Expression("Happy", "😄", 5f, listOf(
                Move("MouthCorner", 0.03f, 0.026f), Move("Cheek", 0.006f, 0.02f), Move("EyelidLower", 0f, 0.014f),
                Move("Brow", 0f, 0.012f), Move("UpperLip", 0f, 0.006f), Move("Ear", 0.002f, 0.012f)
            )),
            Expression("Sad", "😞", 0f, listOf(
                Move("MouthCorner", -0.004f, -0.024f), Move("BrowInner", 0.004f, 0.03f), Move("BrowMid", 0f, 0.012f),
                Move("BrowOuter", 0f, -0.012f), Move("EyelidUpper", 0f, -0.012f), Move("LowerLip", 0f, -0.006f), Move("Ear", 0f, -0.016f)
            )),
            Expression("Angry", "😠", 0f, listOf(
                Move("BrowInner", -0.012f, -0.03f), Move("BrowMid", 0f, -0.016f), Move("BrowOuter", 0f, 0.008f),
                Move("EyelidUpper", 0f, -0.016f), Move("MouthCorner", -0.004f, -0.012f), Move("NoseWing", 0f, 0.008f),
                Move("Ear", -0.004f, -0.006f, -0.014f)
            )),
            Expression("Surprised", "😮", 14f, listOf(
                Move("Brow", 0f, 0.04f), Move("EyelidUpper", 0f, 0.022f), Move("EyelidLower", 0f, -0.01f),
                Move("MouthCorner", -0.008f, 0f), Move("Ear", 0.008f, 0.018f, 0.006f)
            )),
            Expression("Wink", "😉", 0f, listOf(
                Move("EyelidUpper", 0f, -0.046f, 0f, 1), Move("EyelidLower", 0f, 0.03f, 0f, 1),
                Move("MouthCorner", 0.02f, 0.016f, 0f, 1), Move("BrowMid", 0f, -0.01f, 0f, 1), Move("Cheek", 0f, 0.012f, 0f, 1)
            )),
            Expression("Blink", "😌", 0f, listOf(
                Move("EyelidUpper", 0f, -0.046f), Move("EyelidLower", 0f, 0.03f)
            )),
            Expression("Talk", "😮", 10f, listOf(
                Move("LowerLip", 0f, -0.008f), Move("MouthCorner", -0.008f, 0f), Move("UpperLip", 0f, 0.004f)
            )),
            Expression("Laugh", "😆", 17f, listOf(
                Move("MouthCorner", 0.03f, 0.028f), Move("Cheek", 0.006f, 0.022f), Move("EyelidLower", 0f, 0.02f),
                Move("EyelidUpper", 0f, -0.01f), Move("Brow", 0f, 0.008f), Move("Ear", 0.003f, 0.016f)
            ))
        )
    }
}
