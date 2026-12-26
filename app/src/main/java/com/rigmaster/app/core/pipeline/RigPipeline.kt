package com.rigmaster.app.core.pipeline

import com.rigmaster.app.core.importer.TextureColors
import com.rigmaster.app.core.model.ModelType
import com.rigmaster.app.core.rigging.Geometry
import com.rigmaster.app.core.rigging.Joint
import com.rigmaster.app.core.rigging.RigEngine

/** A model with its skeleton fitted: the same steps as the Analysis screen, without any screen. */
class Prepared(val geometry: Geometry, val joints: List<Joint>, val warnings: List<String>)

object RigPipeline {
    /** Reads the GLB (refuses one that already has a rig), samples its colours and fits the skeleton. */
    fun prepare(glb: ByteArray, type: ModelType): Prepared {
        val geometry = RigEngine.read(glb, false)
        geometry.vertexColors = TextureColors.sample(geometry)
        val joints = RigEngine.fit(geometry, type)
        return Prepared(geometry, joints, RigEngine.warnings)
    }
}
