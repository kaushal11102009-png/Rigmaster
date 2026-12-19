package com.rigmaster.app

import com.rigmaster.app.core.animation.BodyClips
import com.rigmaster.app.core.animation.PreviewMesh
import com.rigmaster.app.core.animation.Skeleton
import com.rigmaster.app.core.model.ModelType
import com.rigmaster.app.core.rigging.RigEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class BodyAnimationTest {
    private val input = File("build/test.glb").readBytes()

    private fun rigged(): Pair<com.rigmaster.app.core.rigging.Geometry, List<com.rigmaster.app.core.rigging.Joint>> {
        val g = RigEngine.read(input)
        return g to RigEngine.fit(g, ModelType.HUMAN)
    }

    @Test
    fun bodyClipsExistForHumanRigs() {
        val (g, joints) = rigged()
        assertTrue(BodyClips.available(joints))
        val clips = BodyClips.build(joints, g.hi[1] - g.lo[1])
        assertEquals(BodyClips.names(), clips.map { it.name })
        for (c in clips) assertTrue(c.name, c.tracks.isNotEmpty() && c.frames > 10)
    }

    @Test
    fun restPoseKeepsThePreviewWhereTheModelIs() {
        val (g, joints) = rigged()
        val (ids, w) = RigEngine.surfaceWeights(g, joints)
        val mesh = PreviewMesh.build(g, joints, ids, w)
        val sk = Skeleton(joints)
        sk.pose(emptyList(), emptyList())
        mesh.skin(sk)
        for (l in mesh.layers) for (i in l.posed.indices) assertEquals(l.rest[i], l.posed[i], 1e-3f)
    }

    @Test
    fun walkingMovesTheLegsAndLoops() {
        val (g, joints) = rigged()
        val walk = BodyClips.build(joints, g.hi[1] - g.lo[1]).first { it.name == "Walk" }
        val (ids, w) = RigEngine.surfaceWeights(g, joints)
        val mesh = PreviewMesh.build(g, joints, ids, w)
        val sk = Skeleton(joints)
        sk.pose(listOf(walk), listOf(0f)); mesh.skin(sk); val a = mesh.layers.flatMap { it.posed.toList() }.toFloatArray()
        sk.pose(listOf(walk), listOf(walk.seconds / 4)); mesh.skin(sk); val b = mesh.layers.flatMap { it.posed.toList() }.toFloatArray()
        sk.pose(listOf(walk), listOf(walk.seconds)); mesh.skin(sk); val c = mesh.layers.flatMap { it.posed.toList() }.toFloatArray()
        var moved = 0f
        var loopGap = 0f
        for (i in a.indices) { moved = maxOf(moved, Math.abs(a[i] - b[i])); loopGap = maxOf(loopGap, Math.abs(a[i] - c[i])) }
        assertTrue("legs should move, moved=$moved", moved > (g.hi[1] - g.lo[1]) * 0.03f)
        assertTrue("walk should loop, gap=$loopGap", loopGap < (g.hi[1] - g.lo[1]) * 0.01f)
    }

    @Test
    fun exportKeepsEveryAccessorInsideTheBuffer() {
        val (g, joints) = rigged()
        val out = RigEngine.export(g, joints, BodyClips.build(joints, g.hi[1] - g.lo[1]))
        val buf = java.nio.ByteBuffer.wrap(out).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val jsonLen = buf.getInt(12)
        val json = org.json.JSONObject(String(out, 20, jsonLen))
        val binLen = buf.getInt(20 + jsonLen)
        val views = json.getJSONArray("bufferViews")
        for (i in 0 until views.length()) {
            val v = views.getJSONObject(i)
            assertTrue("view $i", v.optInt("byteOffset") + v.getInt("byteLength") <= binLen)
        }
        val accessors = json.getJSONArray("accessors")
        val meshes = json.getJSONArray("meshes")
        for (m in 0 until meshes.length()) {
            val prims = meshes.getJSONObject(m).getJSONArray("primitives")
            for (p in 0 until prims.length()) {
                val prim = prims.getJSONObject(p)
                val attrs = prim.getJSONObject("attributes")
                for (k in attrs.keys()) assertTrue(attrs.getInt(k) < accessors.length())
                if (prim.has("indices")) assertTrue(prim.getInt("indices") < accessors.length())
                if (prim.has("material")) assertTrue(prim.getInt("material") < json.getJSONArray("materials").length())
            }
        }
    }
}
