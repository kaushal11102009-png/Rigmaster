package com.rigmaster.app.core.rigging

import com.rigmaster.app.core.model.Bone
import com.rigmaster.app.core.model.ModelType
import com.rigmaster.app.core.model.Skeleton
import com.rigmaster.app.core.model.Vec3

/**
 * Mathematical skeleton generator.
 * No AI / ML. Uses proportional templates + bounding box fitting.
 *
 * Later stages will improve joint placement using geometry analysis
 * (mesh extremes, symmetry detection, limb segmentation).
 */
object SkeletonGenerator {

    fun generate(
        type: ModelType,
        modelHeight: Float = 1.8f,
        modelWidth: Float = 0.45f,
        modelDepth: Float = 0.25f,
        customLabel: String? = null
    ): Skeleton {
        return when (type) {
            ModelType.HUMAN -> generateHuman(modelHeight, modelWidth)
            ModelType.QUADRUPED, ModelType.ANIMAL -> generateQuadruped(modelHeight, modelWidth, modelDepth)
            ModelType.BIRD -> generateBird(modelHeight, modelWidth)
            ModelType.FISH -> generateFish(modelHeight, modelWidth)
            ModelType.INSECT -> generateInsect(modelHeight, modelWidth)
            ModelType.ROBOT -> generateHuman(modelHeight, modelWidth) // similar hierarchy for now
            ModelType.OTHER -> generateHuman(modelHeight, modelWidth) // fallback, improve later with customLabel
        }
    }

    private fun generateHuman(height: Float, width: Float): Skeleton {
        val h = height
        val w = width

        val bones = listOf(
            Bone("Root", null, Vec3(0f, 0f, 0f)),
            Bone("Hips", "Root", Vec3(0f, h * 0.52f, 0f)),
            Bone("Spine", "Hips", Vec3(0f, h * 0.58f, 0f)),
            Bone("Chest", "Spine", Vec3(0f, h * 0.68f, 0f)),
            Bone("Neck", "Chest", Vec3(0f, h * 0.78f, 0f)),
            Bone("Head", "Neck", Vec3(0f, h * 0.92f, 0f)),

            // Left arm
            Bone("LeftShoulder", "Chest", Vec3(-w * 0.35f, h * 0.72f, 0f)),
            Bone("LeftUpperArm", "LeftShoulder", Vec3(-w * 0.55f, h * 0.70f, 0f)),
            Bone("LeftElbow", "LeftUpperArm", Vec3(-w * 0.75f, h * 0.58f, 0f)),
            Bone("LeftWrist", "LeftElbow", Vec3(-w * 0.90f, h * 0.50f, 0f)),
            Bone("LeftHand", "LeftWrist", Vec3(-w * 1.0f, h * 0.48f, 0f)),

            // Right arm
            Bone("RightShoulder", "Chest", Vec3(w * 0.35f, h * 0.72f, 0f)),
            Bone("RightUpperArm", "RightShoulder", Vec3(w * 0.55f, h * 0.70f, 0f)),
            Bone("RightElbow", "RightUpperArm", Vec3(w * 0.75f, h * 0.58f, 0f)),
            Bone("RightWrist", "RightElbow", Vec3(w * 0.90f, h * 0.50f, 0f)),
            Bone("RightHand", "RightWrist", Vec3(w * 1.0f, h * 0.48f, 0f)),

            // Left leg
            Bone("LeftUpperLeg", "Hips", Vec3(-w * 0.15f, h * 0.50f, 0f)),
            Bone("LeftKnee", "LeftUpperLeg", Vec3(-w * 0.15f, h * 0.28f, 0f)),
            Bone("LeftAnkle", "LeftKnee", Vec3(-w * 0.15f, h * 0.06f, 0f)),
            Bone("LeftFoot", "LeftAnkle", Vec3(-w * 0.15f, 0.02f, w * 0.12f)),

            // Right leg
            Bone("RightUpperLeg", "Hips", Vec3(w * 0.15f, h * 0.50f, 0f)),
            Bone("RightKnee", "RightUpperLeg", Vec3(w * 0.15f, h * 0.28f, 0f)),
            Bone("RightAnkle", "RightKnee", Vec3(w * 0.15f, h * 0.06f, 0f)),
            Bone("RightFoot", "RightAnkle", Vec3(w * 0.15f, 0.02f, w * 0.12f))
        )

        return Skeleton(ModelType.HUMAN, bones, "Root")
    }

    private fun generateQuadruped(height: Float, width: Float, depth: Float): Skeleton {
        val bones = listOf(
            Bone("Root", null, Vec3(0f, height * 0.4f, 0f)),
            Bone("Spine", "Root", Vec3(0f, height * 0.45f, 0f)),
            Bone("Chest", "Spine", Vec3(0f, height * 0.5f, depth * 0.2f)),
            Bone("Neck", "Chest", Vec3(0f, height * 0.55f, depth * 0.4f)),
            Bone("Head", "Neck", Vec3(0f, height * 0.6f, depth * 0.55f)),

            Bone("FrontLeftUpper", "Chest", Vec3(-width * 0.3f, height * 0.45f, depth * 0.25f)),
            Bone("FrontLeftKnee", "FrontLeftUpper", Vec3(-width * 0.3f, height * 0.25f, depth * 0.25f)),
            Bone("FrontLeftFoot", "FrontLeftKnee", Vec3(-width * 0.3f, 0.02f, depth * 0.25f)),

            Bone("FrontRightUpper", "Chest", Vec3(width * 0.3f, height * 0.45f, depth * 0.25f)),
            Bone("FrontRightKnee", "FrontRightUpper", Vec3(width * 0.3f, height * 0.25f, depth * 0.25f)),
            Bone("FrontRightFoot", "FrontRightKnee", Vec3(width * 0.3f, 0.02f, depth * 0.25f)),

            Bone("RearLeftUpper", "Root", Vec3(-width * 0.3f, height * 0.4f, -depth * 0.25f)),
            Bone("RearLeftKnee", "RearLeftUpper", Vec3(-width * 0.3f, height * 0.22f, -depth * 0.25f)),
            Bone("RearLeftFoot", "RearLeftKnee", Vec3(-width * 0.3f, 0.02f, -depth * 0.25f)),

            Bone("RearRightUpper", "Root", Vec3(width * 0.3f, height * 0.4f, -depth * 0.25f)),
            Bone("RearRightKnee", "RearRightUpper", Vec3(width * 0.3f, height * 0.22f, -depth * 0.25f)),
            Bone("RearRightFoot", "RearRightKnee", Vec3(width * 0.3f, 0.02f, -depth * 0.25f)),

            Bone("Tail", "Root", Vec3(0f, height * 0.4f, -depth * 0.5f))
        )
        return Skeleton(ModelType.QUADRUPED, bones)
    }

    private fun generateBird(height: Float, width: Float): Skeleton {
        val bones = listOf(
            Bone("Root", null, Vec3(0f, height * 0.3f, 0f)),
            Bone("Spine", "Root", Vec3(0f, height * 0.4f, 0f)),
            Bone("Chest", "Spine", Vec3(0f, height * 0.5f, 0f)),
            Bone("Neck", "Chest", Vec3(0f, height * 0.6f, 0.05f)),
            Bone("Head", "Neck", Vec3(0f, height * 0.75f, 0.08f)),

            Bone("LeftWingRoot", "Chest", Vec3(-width * 0.2f, height * 0.5f, 0f)),
            Bone("LeftWingMid", "LeftWingRoot", Vec3(-width * 0.5f, height * 0.52f, 0f)),
            Bone("LeftWingTip", "LeftWingMid", Vec3(-width * 0.85f, height * 0.5f, 0f)),

            Bone("RightWingRoot", "Chest", Vec3(width * 0.2f, height * 0.5f, 0f)),
            Bone("RightWingMid", "RightWingRoot", Vec3(width * 0.5f, height * 0.52f, 0f)),
            Bone("RightWingTip", "RightWingMid", Vec3(width * 0.85f, height * 0.5f, 0f)),

            Bone("LeftLeg", "Root", Vec3(-width * 0.1f, height * 0.2f, 0f)),
            Bone("LeftFoot", "LeftLeg", Vec3(-width * 0.1f, 0.02f, 0.05f)),
            Bone("RightLeg", "Root", Vec3(width * 0.1f, height * 0.2f, 0f)),
            Bone("RightFoot", "RightLeg", Vec3(width * 0.1f, 0.02f, 0.05f)),

            Bone("Tail", "Root", Vec3(0f, height * 0.35f, -0.15f))
        )
        return Skeleton(ModelType.BIRD, bones)
    }

    private fun generateFish(height: Float, width: Float): Skeleton {
        val bones = listOf(
            Bone("Root", null, Vec3(0f, height * 0.5f, 0f)),
            Bone("Spine1", "Root", Vec3(0f, height * 0.5f, 0.1f)),
            Bone("Spine2", "Spine1", Vec3(0f, height * 0.5f, 0.2f)),
            Bone("Head", "Spine2", Vec3(0f, height * 0.5f, 0.35f)),
            Bone("Tail1", "Root", Vec3(0f, height * 0.5f, -0.15f)),
            Bone("Tail2", "Tail1", Vec3(0f, height * 0.5f, -0.3f)),
            Bone("TailFin", "Tail2", Vec3(0f, height * 0.5f, -0.45f)),
            Bone("LeftFin", "Spine1", Vec3(-width * 0.4f, height * 0.45f, 0.1f)),
            Bone("RightFin", "Spine1", Vec3(width * 0.4f, height * 0.45f, 0.1f))
        )
        return Skeleton(ModelType.FISH, bones)
    }

    private fun generateInsect(height: Float, width: Float): Skeleton {
        val bones = mutableListOf(
            Bone("Root", null, Vec3(0f, height * 0.3f, 0f)),
            Bone("Thorax", "Root", Vec3(0f, height * 0.4f, 0f)),
            Bone("Head", "Thorax", Vec3(0f, height * 0.5f, 0.15f)),
            Bone("Abdomen", "Root", Vec3(0f, height * 0.3f, -0.15f))
        )
        // 6 legs
        for (side in listOf(-1f, 1f)) {
            for (i in 0..2) {
                val z = 0.1f - i * 0.1f
                val name = if (side < 0) "LeftLeg$i" else "RightLeg$i"
                bones.add(Bone("${name}Upper", "Thorax", Vec3(side * width * 0.3f, height * 0.35f, z)))
                bones.add(Bone("${name}Lower", "${name}Upper", Vec3(side * width * 0.5f, 0.05f, z)))
            }
        }
        return Skeleton(ModelType.INSECT, bones)
    }
}
