package com.rigmaster.app.core.model

/**
 * Core data classes for RIG MASTER
 */

data class ImportedModel(
    val name: String,
    val path: String,
    val format: String,
    val sizeBytes: Long,
    val vertexCount: Int = 0,
    val faceCount: Int = 0,
    val hasSkeleton: Boolean = false,
    val hasSkinWeights: Boolean = false,
    val meshCount: Int = 1,
    val materialCount: Int = 0
)

enum class ModelType(val displayName: String) {
    HUMAN("Human"),
    ANIMAL("Animal"),
    QUADRUPED("Quadruped"),
    BIRD("Bird"),
    FISH("Fish"),
    INSECT("Insect"),
    ROBOT("Robot"),
    OTHER("Other")
}

data class Bone(
    val name: String,
    val parentName: String? = null,
    var position: Vec3 = Vec3(),
    var rotation: Vec3 = Vec3(),
    var length: Float = 1f
)

data class Vec3(
    var x: Float = 0f,
    var y: Float = 0f,
    var z: Float = 0f
)

data class Skeleton(
    val type: ModelType,
    val bones: List<Bone>,
    val rootBoneName: String = "Root"
)

data class AnalysisReport(
    val meshesOk: Boolean = true,
    val materialsOk: Boolean = true,
    val bonesFound: Int = 0,
    val hierarchyOk: Boolean = true,
    val skinWeightsOk: Boolean = true,
    val detectedType: ModelType? = null,
    val confidence: Float = 0f,
    val vertexCount: Int = 0,
    val faceCount: Int = 0
)
