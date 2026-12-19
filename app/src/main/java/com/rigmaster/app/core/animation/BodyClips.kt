package com.rigmaster.app.core.animation

import com.rigmaster.app.core.rigging.Joint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Body animations for the measured humanoid rig, made from joint angles (no files, no network).
 * The rig rests with every bone rotation at zero, facing +Z with +Y up and the model's left on +X, so
 * a turn about X swings a limb forward/back, and a turn about Z lifts an arm sideways.
 */
object BodyClips {
    private const val FPS = 30f
    private const val TAU = (2 * PI).toFloat()

    /** True when the rig has the bones these clips drive. */
    fun available(joints: List<Joint>): Boolean {
        val names = joints.map { it.name }.toSet()
        return listOf("Hips", "LeftUpperLeg", "RightUpperLeg", "LeftKnee", "LeftUpperArm", "RightUpperArm", "Spine").all { it in names }
    }

    /** One moment of a pose: turns by bone name plus how far the hips moved (in model heights). */
    private class Pose {
        val q = HashMap<String, FloatArray>()
        var dx = 0f; var dy = 0f; var dz = 0f
        fun turn(bone: String, x: Float = 0f, y: Float = 0f, z: Float = 0f) {
            val add = Quat.euler(x, y, z)
            q[bone] = q[bone]?.let { Quat.multiply(it, add) } ?: add
        }
        /** Lifts both arms sideways by z and lets the collarbones follow, so the shirt does not bunch up. */
        fun raiseArms(z: Float, x: Float = 0f) {
            both("UpperArm", x = x, z = z)
            both("Shoulder", z = 0.2f * (z - 0.1f).coerceAtLeast(0f))
        }
        /** Same turn on the left and right bone; z and y mirror, x does not. */
        fun both(bone: String, x: Float = 0f, y: Float = 0f, z: Float = 0f) {
            turn("Left$bone", x, y, z)
            turn("Right$bone", x, -y, -z)
        }
    }

    private fun smooth(t: Float, a: Float, b: Float): Float {
        val k = ((t - a) / (b - a)).coerceIn(0f, 1f)
        return k * k * (3 - 2 * k)
    }

    private class Def(val name: String, val seconds: Float, val loop: Boolean, val pose: (Float, Pose) -> Unit)

    private val defs = listOf(
        Def("Idle", 3.2f, true) { t, p ->
            val a = t / 3.2f * TAU
            p.turn("Spine", x = 0.02f * sin(a)); p.turn("Chest", x = 0.025f * sin(a), y = 0.02f * sin(a / 1f + 1f))
            p.turn("Head", x = -0.03f * sin(a), y = 0.07f * sin(a))
            p.both("UpperArm", z = 0.07f + 0.015f * sin(a)); p.both("Elbow", x = -0.12f)
            p.dy = 0.002f * sin(a)
        },
        Def("Walk", 1.0f, true) { t, p -> gait(t / 1.0f * TAU, p, 0.45f, 0.65f, 0.5f, 0.01f, 0.04f, 0.07f, 0.3f) },
        Def("Run", 0.62f, true) { t, p -> gait(t / 0.62f * TAU, p, 0.8f, 1.2f, 0.85f, 0.03f, 0.14f, 0.15f, 1.3f) },
        Def("Wave", 2.6f, true) { t, p ->
            val env = smooth(t, 0f, 0.4f) * (1 - smooth(t, 2.2f, 2.6f))
            val s = sin(TAU * 3f * t)
            p.turn("RightUpperArm", z = -1.75f * env, x = -0.1f * env); p.turn("RightShoulder", z = -0.3f * env)
            p.turn("RightElbow", z = -(0.5f + 0.35f * s) * env)
            p.turn("RightWrist", z = -0.3f * env * s)
            p.turn("LeftUpperArm", z = 0.07f); p.turn("LeftElbow", x = -0.12f)
            p.turn("Spine", z = 0.03f * env); p.turn("Head", y = -0.15f * env, z = 0.05f * env)
        },
        Def("Cheer", 1.6f, true) { t, p ->
            val a = t / 1.6f * TAU
            val bounce = abs(sin(a))
            p.raiseArms(1.95f + 0.15f * sin(2 * a), -0.1f)
            p.both("Elbow", x = -0.25f)
            p.turn("Hips", z = 0.05f * sin(a)); p.turn("Spine", z = -0.05f * sin(a))
            p.turn("Head", x = -0.1f, y = 0.15f * sin(a))
            p.both("UpperLeg", x = -0.15f * bounce); p.both("Knee", x = 0.35f * (1 - bounce) + 0.1f)
            p.dy = 0.03f * bounce
        },
        Def("Jump", 1.4f, false) { t, p ->
            val air = smooth(t, 0.4f, 0.48f) * (1 - smooth(t, 0.98f, 1.06f))
            val crouch = smooth(t, 0f, 0.3f) * (1 - smooth(t, 0.3f, 0.42f)) + 0.7f * smooth(t, 0.98f, 1.1f) * (1 - smooth(t, 1.1f, 1.4f))
            val u = ((t - 0.44f) / 0.58f).coerceIn(0f, 1f)
            p.dy = 0.22f * 4 * u * (1 - u) - 0.1f * crouch
            p.both("UpperLeg", x = -0.55f * crouch - 0.45f * air)
            p.both("Knee", x = 1.05f * crouch + 0.7f * air)
            p.both("Ankle", x = 0.25f * crouch)
            p.turn("Spine", x = 0.3f * crouch); p.turn("Chest", x = 0.1f * crouch)
            p.raiseArms(0.07f + 1.9f * air, 0.8f * crouch)
            p.both("Elbow", x = -0.3f * air)
            p.turn("Head", x = -0.15f * crouch)
        },
        Def("Backflip", 1.9f, false) { t, p ->
            val crouch = smooth(t, 0f, 0.35f) * (1 - smooth(t, 0.35f, 0.47f)) + 0.8f * smooth(t, 1.3f, 1.42f) * (1 - smooth(t, 1.42f, 1.9f))
            val u = ((t - 0.45f) / 0.85f).coerceIn(0f, 1f)
            val spin = smooth(u, 0f, 1f)
            val tuck = sin(PI.toFloat() * u).let { it * it }
            p.dy = 0.4f * 4 * u * (1 - u) - 0.1f * crouch
            p.turn("Hips", x = -TAU * spin)
            p.both("UpperLeg", x = -0.5f * crouch - 1.5f * tuck)
            p.both("Knee", x = 1.0f * crouch + 2.0f * tuck)
            p.turn("Spine", x = 0.3f * crouch + 0.5f * tuck)
            p.raiseArms(0.07f + 1.1f * (1 - tuck) * smooth(u, 0f, 0.2f) * (1 - smooth(u, 0.4f, 0.6f)), 0.9f * crouch - 1.6f * tuck)
            p.both("Elbow", x = -0.6f * tuck)
        }
    )

    /** Walking and running share one gait; the numbers set how big it is. */
    private fun gait(a: Float, p: Pose, legSwing: Float, kneeBend: Float, armSwing: Float, bounce: Float, lean: Float, twist: Float, elbow: Float) {
        for (side in intArrayOf(1, -1)) {
            val name = if (side == 1) "Left" else "Right"
            val ph = if (side == 1) a else a + PI.toFloat()
            val sw = sin(ph)
            val cw = cos(ph)
            val knee = 0.06f + kneeBend * max(0f, cw)
            p.turn("${name}UpperLeg", x = -legSwing * sw)
            p.turn("${name}Knee", x = knee)
            p.turn("${name}Ankle", x = 0.5f * (legSwing * sw - knee))
            // The arm swings against the leg on the same side.
            p.turn("${name}UpperArm", x = armSwing * sw, z = 0.08f * side)
            p.turn("${name}Elbow", x = -(elbow * 0.6f + elbow * 0.4f * max(0f, -sw)))
        }
        p.dy = bounce * cos(2 * a)
        p.dx = 0.008f * sin(a)
        p.turn("Hips", y = twist * sin(a), z = 0.03f * cos(a))
        p.turn("Spine", x = lean * 0.6f, y = -twist * 0.9f * sin(a))
        p.turn("Chest", x = lean * 0.4f, y = -twist * 0.7f * sin(a))
        p.turn("Head", x = -lean * 0.8f, y = twist * 0.8f * sin(a))
    }

    fun names(): List<String> = defs.map { it.name }

    fun build(joints: List<Joint>, height: Float): List<AnimClip> {
        if (!available(joints)) return emptyList()
        val index = HashMap<String, Int>()
        for ((i, j) in joints.withIndex()) index[j.name] = i
        val hips = index["Hips"]!!
        val hipsParent = joints[hips].parent
        val restHips = floatArrayOf(
            joints[hips].x - (if (hipsParent >= 0) joints[hipsParent].x else 0f),
            joints[hips].y - (if (hipsParent >= 0) joints[hipsParent].y else 0f),
            joints[hips].z - (if (hipsParent >= 0) joints[hipsParent].z else 0f)
        )
        return defs.map { d ->
            val frames = (d.seconds * FPS).toInt() + 1
            val rot = HashMap<Int, FloatArray>()
            val trans = FloatArray(frames * 3)
            for (f in 0 until frames) {
                val t = min(f / FPS, d.seconds)
                val pose = Pose()
                d.pose(if (d.loop && f == frames - 1) 0f else t, pose)
                for ((bone, q) in pose.q) {
                    val j = index[bone] ?: continue
                    rot.getOrPut(j) { FloatArray(frames * 4).also { arr -> for (k in 0 until frames) arr[k * 4 + 3] = 1f } }
                        .let { q.copyInto(it, f * 4) }
                }
                trans[f * 3] = restHips[0] + pose.dx * height
                trans[f * 3 + 1] = restHips[1] + pose.dy * height
                trans[f * 3 + 2] = restHips[2] + pose.dz * height
            }
            val tracks = ArrayList<JointTrack>()
            for ((j, r) in rot) tracks.add(JointTrack(j, r, if (j == hips) trans else null))
            if (hips !in rot) tracks.add(JointTrack(hips, null, trans))
            AnimClip(d.name, FPS, frames, tracks, d.loop)
        }
    }
}
