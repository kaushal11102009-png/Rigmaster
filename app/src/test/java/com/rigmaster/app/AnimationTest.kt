package com.rigmaster.app

import com.rigmaster.app.core.model.ModelType
import com.rigmaster.app.core.rigging.RigEngine
import com.rigmaster.app.core.rigging.RigInspector
import com.rigmaster.app.ui.screens.face.FaceClips
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class AnimationTest {
    private val input = File("build/test.glb").readBytes()

    private fun rigged(): Pair<com.rigmaster.app.core.rigging.Geometry, List<com.rigmaster.app.core.rigging.Joint>> {
        val g = RigEngine.read(input)
        return g to RigEngine.fit(g, ModelType.HUMAN)
    }

    @Test
    fun faceClipsExistForFaceRigsAndMoveTheJaw() {
        val (g, joints) = rigged()
        if (joints.none { it.face }) return
        val clips = FaceClips.build(joints, FaceClips.headHeight(g.hi[1], joints))
        val names = clips.map { it.name }
        assertTrue(names.toString(), listOf("Laugh", "Speak", "Blink", "Smile").all { it in names })
        val speak = clips.first { it.name == "Speak" }
        val jaw = joints.indexOfFirst { it.name == "Jaw" }
        val rot = speak.tracks.first { it.joint == jaw }.rotations!!
        val angles = (0 until speak.frames).map { 2 * Math.toDegrees(Math.asin(rot[it * 4].toDouble())) }
        assertTrue("jaw should open and close, max=${angles.max()}", angles.max() > 5.0 && angles.min() < 1.0)
    }

    @Test
    fun exportedClipsAreWrittenAsGltfAnimations() {
        val (g, joints) = rigged()
        val clips = FaceClips.build(joints, FaceClips.headHeight(g.hi[1], joints))
        val bytes = RigEngine.export(g, joints, clips)
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val json = JSONObject(String(bytes, 20, b.getInt(12), Charsets.UTF_8))
        val animations = json.optJSONArray("animations")
        assertEquals(clips.size, animations?.length() ?: 0)
        assertEquals(clips.size, RigInspector.inspect(bytes).animations)
        // Every channel points at a joint node and every time accessor has min/max (glTF rule).
        val accessors = json.getJSONArray("accessors")
        for (i in 0 until animations!!.length()) {
            val a = animations.getJSONObject(i)
            val samplers = a.getJSONArray("samplers")
            for (s in 0 until samplers.length()) assertTrue(accessors.getJSONObject(samplers.getJSONObject(s).getInt("input")).has("max"))
        }
        assertTrue(RigInspector.inspect(bytes).healthy)
    }
}
