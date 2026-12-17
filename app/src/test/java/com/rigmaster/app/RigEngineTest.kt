package com.rigmaster.app

import com.rigmaster.app.core.model.ModelType
import com.rigmaster.app.core.rigging.RigEngine
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class RigEngineTest {
    // Created by tools/make_test_glb.py before the tests run.
    private val input = File("build/test.glb").readBytes()

    @Test
    fun humanoidJointsFollowTheMesh() {
        val joints = RigEngine.fit(RigEngine.read(input), ModelType.HUMAN).associateBy { it.name }
        assertTrue(joints.getValue("LeftHand").x > 0.8f)
        assertTrue(joints.getValue("RightHand").x < -0.8f)
        assertEquals(0.11f, joints.getValue("LeftKnee").x, 0.04f)
        assertEquals(1.42f, joints.getValue("LeftHand").y, 0.1f)
    }

    @Test
    fun exportedFileHasSkinAndNormalisedWeights() {
        for (type in ModelType.values()) {
            val g = RigEngine.read(input)
            val joints = RigEngine.fit(g, type)
            val out = RigEngine.export(g, joints)
            if (type == ModelType.HUMAN) File("build/rigged.glb").writeBytes(out)
            val b = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
            assertEquals(out.size, b.getInt(8))
            val length = b.getInt(12)
            val json = JSONObject(String(out, 20, length))
            assertEquals(joints.size, json.getJSONArray("skins").getJSONObject(0).getJSONArray("joints").length())
            val attr = json.getJSONArray("meshes").getJSONObject(0).getJSONArray("primitives")
                .getJSONObject(0).getJSONObject("attributes")
            val accessor = json.getJSONArray("accessors").getJSONObject(attr.getInt("WEIGHTS_0"))
            val view = json.getJSONArray("bufferViews").getJSONObject(accessor.getInt("bufferView"))
            val start = 28 + length + view.getInt("byteOffset")
            for (v in 0 until accessor.getInt("count")) {
                val sum = (0..3).sumOf { b.getFloat(start + (v * 4 + it) * 4).toDouble() }
                assertEquals(1.0, sum, 1e-4)
            }
        }
    }
}
