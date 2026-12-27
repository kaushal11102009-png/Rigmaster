package com.rigmaster.app.core.video

import com.rigmaster.app.core.animation.PreviewMesh
import com.rigmaster.app.core.importer.DrawMeshes
import com.rigmaster.app.core.rigging.Joint
import com.rigmaster.app.core.rigging.RigEngine
import kotlin.math.max

/** An object (for example a mango) glued to one bone, so it moves with the hand through every animation. */
object PropMesh {
    /** [sizeRatio] is the prop's largest side as a share of the character's height. */
    fun build(glb: ByteArray, joints: List<Joint>, boneName: String, characterHeight: Float, sizeRatio: Float = 0.13f): PreviewRenderer {
        val bone = joints.indexOfFirst { it.name == boneName }
        require(bone >= 0) { "This rig has no $boneName bone to hold the object." }
        val g = RigEngine.read(glb)
        val meshes = DrawMeshes.build(g).filter { it.positions.isNotEmpty() && it.indices.isNotEmpty() }
        require(meshes.isNotEmpty()) { "The object has no shape to draw." }
        val lo = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE)
        val hi = floatArrayOf(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        for (m in meshes) for (i in 0 until m.positions.size / 3) for (a in 0..2) {
            val v = m.positions[i * 3 + a]
            if (v < lo[a]) lo[a] = v
            if (v > hi[a]) hi[a] = v
        }
        val size = max(hi[0] - lo[0], max(hi[1] - lo[1], hi[2] - lo[2]))
        require(size > 1e-6f) { "The object has no size." }
        val scale = characterHeight * sizeRatio / size
        val hand = joints[bone]
        // Held a little above and in front of the hand joint.
        val target = floatArrayOf(hand.x, hand.y + characterHeight * 0.02f, hand.z + characterHeight * 0.045f)
        val layers = meshes.map { m ->
            val n = m.positions.size / 3
            val rest = FloatArray(n * 3) { k -> (m.positions[k] - (lo[k % 3] + hi[k % 3]) / 2) * scale + target[k % 3] }
            val ids = ShortArray(n * 4)
            val weights = FloatArray(n * 4)
            for (i in 0 until n) { ids[i * 4] = bone.toShort(); weights[i * 4] = 1f }
            val c = m.color
            val fill = (255 shl 24) or ((c[0] * 255).toInt() shl 16) or ((c[1] * 255).toInt() shl 8) or (c[2] * 255).toInt()
            PreviewMesh.Layer(rest, ids, weights, m.uvs, null, fill, m.image, m.indices)
        }
        val mesh = PreviewMesh(layers)
        return PreviewRenderer(mesh, decodeTextures(mesh))
    }
}
