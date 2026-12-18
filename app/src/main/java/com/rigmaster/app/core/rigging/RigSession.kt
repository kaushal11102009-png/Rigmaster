package com.rigmaster.app.core.rigging

import com.rigmaster.app.core.model.ModelType

/** The rig being worked on; shared by the analysis, fitting and export screens. */
object RigSession {
    var type = ModelType.HUMAN
    /** True when the user chose to build a new rig on a model that already has one. */
    var reRig = false
    var geometry: Geometry? = null
    var joints: List<Joint> = emptyList()
    /** The joints exactly as fitted automatically, for Reset. */
    var fitted: List<Joint> = emptyList()

    fun clear() {
        geometry = null
        reRig = false
        joints = emptyList()
        fitted = emptyList()
        FaceSettings.values.clear()
    }
}
