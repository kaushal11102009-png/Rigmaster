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
        val mesh = PreviewMesh.build(g, ids, w)
        val sk = Skeleton(joints)
        sk.pose(emptyList(), emptyList())
        val out = FloatArray(mesh.count * 3)
        mesh.skin(sk, out)
        for (i in out.indices) assertEquals(mesh.rest[i], out[i], 1e-3f)
    }

    @Test
    fun walkingMovesTheLegsAndLoops() {
        val (g, joints) = rigged()
        val walk = BodyClips.build(joints, g.hi[1] - g.lo[1]).first { it.name == "Walk" }
        val (ids, w) = RigEngine.surfaceWeights(g, joints)
        val mesh = PreviewMesh.build(g, ids, w)
        val sk = Skeleton(joints)
        val a = FloatArray(mesh.count * 3)
        val b = FloatArray(mesh.count * 3)
        val c = FloatArray(mesh.count * 3)
        sk.pose(listOf(walk), listOf(0f)); mesh.skin(sk, a)
        sk.pose(listOf(walk), listOf(walk.seconds / 4)); mesh.skin(sk, b)
        sk.pose(listOf(walk), listOf(walk.seconds)); mesh.skin(sk, c)
        var moved = 0f
        var loopGap = 0f
        for (i in a.indices) { moved = maxOf(moved, Math.abs(a[i] - b[i])); loopGap = maxOf(loopGap, Math.abs(a[i] - c[i])) }
        assertTrue("legs should move, moved=$moved", moved > (g.hi[1] - g.lo[1]) * 0.03f)
        assertTrue("walk should loop, gap=$loopGap", loopGap < (g.hi[1] - g.lo[1]) * 0.01f)
    }
}
