package com.rigmaster.app

import com.rigmaster.app.core.model.ModelType
import com.rigmaster.app.core.rigging.RigEngine
import com.rigmaster.app.core.rigging.RigInspector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class RigInspectorTest {
    private val input = File("build/test.glb").readBytes()

    @Test
    fun plainModelIsNotRigged() {
        val info = RigInspector.inspect(input)
        assertFalse(info.rigged)
        assertEquals("No rig", info.summary())
    }

    @Test
    fun ownExportIsReportedAsHealthyRig() {
        val g = RigEngine.read(input)
        val rigged = RigEngine.export(g, RigEngine.fit(g, ModelType.HUMAN))
        val info = RigInspector.inspect(rigged)
        assertTrue(info.rigged)
        assertTrue(info.summary(), info.healthy)
        assertTrue(info.bones >= 20)
        assertTrue(info.hasHumanoidNames)
    }

    @Test
    fun riggedFileIsOnlyReadAgainWhenAsked() {
        val g = RigEngine.read(input)
        val rigged = RigEngine.export(g, RigEngine.fit(g, ModelType.HUMAN))
        val refused = runCatching { RigEngine.read(rigged) }.exceptionOrNull()
        assertTrue(refused?.message, refused?.message?.contains("already has a rig") == true)
        val again = RigEngine.read(rigged, true)
        val second = RigEngine.export(again, RigEngine.fit(again, ModelType.HUMAN))
        assertTrue(RigInspector.inspect(second).healthy)
    }
}
