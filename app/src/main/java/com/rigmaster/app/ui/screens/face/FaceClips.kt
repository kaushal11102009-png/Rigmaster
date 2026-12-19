package com.rigmaster.app.ui.screens.face

import com.rigmaster.app.core.animation.AnimClip
import com.rigmaster.app.core.animation.JointTrack
import com.rigmaster.app.core.animation.Quat
import com.rigmaster.app.core.rigging.Joint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Face animations made from the same expressions as the Face Rig screen, played over time. */
object FaceClips {
    private const val FPS = 30f

    /** Models without a mouth interior stretch their painted lips when the jaw opens wide, so the clips open it less. */
    private const val JAW_LIMIT = 0.6f

    private class Shape(val expression: Expression, val amount: Float, val jawAmount: Float)

    /** Smooth 0..1 in, hold, out. */
    private fun envelope(t: Float, total: Float, fade: Float): Float {
        val a = (t / fade).coerceIn(0f, 1f)
        val b = ((total - t) / fade).coerceIn(0f, 1f)
        val m = minOf(a, b)
        return m * m * (3 - 2 * m)
    }

    /** Same head height the Face Rig preview uses, from the top of the model down to just below the chin. */
    fun headHeight(top: Float, joints: List<Joint>): Float {
        val tip = joints.firstOrNull { it.name == "JawTip" } ?: return 0f
        return top - (tip.y - (top - tip.y) * 0.03f)
    }

    fun build(joints: List<Joint>, headHeight: Float): List<AnimClip> {
        if (joints.none { it.face }) return emptyList()
        fun expr(name: String) = Expression.all.first { it.name == name }
        val clips = ArrayList<AnimClip>()

        // Held expressions: ease in, hold, ease out.
        for (e in Expression.all) {
            if (e.name in setOf("Talk", "Laugh", "Blink")) continue
            clips.add(make(joints, headHeight, e.name, 1.6f, false) { t, total -> Shape(e, envelope(t, total, 0.4f), envelope(t, total, 0.4f)) })
        }
        // Blink: two quick blinks.
        clips.add(make(joints, headHeight, "Blink", 2.4f, true) { t, _ ->
            fun pulse(c: Float) = (1f - abs(t - c) / 0.09f).coerceAtLeast(0f)
            Shape(expr("Blink"), maxOf(pulse(0.5f), pulse(1.7f)), 0f)
        })
        // Laugh: the jaw bounces about four times a second while the cheeks stay up.
        clips.add(make(joints, headHeight, "Laugh", 2.6f, false) { t, total ->
            val env = envelope(t, total, 0.35f)
            val bounce = 0.55f + 0.45f * abs(sin(2 * PI * 4f * t)).toFloat()
            Shape(expr("Laugh"), env, env * bounce)
        })
        // Speak: syllables of different size, so it does not look like a machine.
        val syllables = floatArrayOf(0.7f, 1.0f, 0.5f, 0.85f, 0.4f, 0.95f, 0.65f, 0.8f, 0.5f, 1.0f, 0.6f, 0.75f)
        clips.add(make(joints, headHeight, "Speak", 3.0f, true) { t, total ->
            val env = envelope(t, total, 0.15f)
            val k = (t * 4.2f)
            val size = syllables[k.toInt() % syllables.size]
            val open = size * sin(PI * (k - k.toInt())).toFloat().coerceAtLeast(0f)
            Shape(expr("Talk"), env * (0.4f + 0.6f * open), env * open)
        })
        return clips
    }

    private fun make(
        joints: List<Joint>, headHeight: Float, name: String, seconds: Float, loop: Boolean,
        shape: (Float, Float) -> Shape
    ): AnimClip {
        val frames = (seconds * FPS).toInt() + 1
        val jaw = joints.indexOfFirst { it.name == "Jaw" }
        val faceJoints = joints.indices.filter { joints[it].face }
        val trans = HashMap<Int, FloatArray>()
        for (j in faceJoints) trans[j] = FloatArray(frames * 3)
        val jawRot = FloatArray(frames * 4)
        val used = HashSet<Int>()
        for (f in 0 until frames) {
            val t = f / FPS
            val s = shape(t, seconds)
            val deltas = s.expression.moveDeltas(joints, headHeight, s.amount)
            val q = if (jaw >= 0) Quat.aroundX(s.expression.jawRadians(s.jawAmount) * JAW_LIMIT) else floatArrayOf(0f, 0f, 0f, 1f)
            q.copyInto(jawRot, f * 4)
            for (j in faceJoints) {
                val p = joints[j].parent.let { if (it >= 0) joints[it] else null }
                val rx = joints[j].x - (p?.x ?: 0f)
                val ry = joints[j].y - (p?.y ?: 0f)
                val rz = joints[j].z - (p?.z ?: 0f)
                val d = deltas[j]
                if (abs(d[0]) + abs(d[1]) + abs(d[2]) > 1e-7f) used.add(j)
                trans[j]!![f * 3] = rx + d[0]
                trans[j]!![f * 3 + 1] = ry + d[1]
                trans[j]!![f * 3 + 2] = rz + d[2]
            }
        }
        val tracks = ArrayList<JointTrack>()
        for (j in used) tracks.add(JointTrack(j, null, trans[j]))
        if (jaw >= 0) tracks.add(JointTrack(jaw, jawRot, null))
        return AnimClip(name, FPS, frames, tracks, loop)
    }
}
