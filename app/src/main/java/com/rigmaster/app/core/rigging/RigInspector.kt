package com.rigmaster.app.core.rigging

import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/** What a GLB already contains in the way of a rig, read from the file itself. */
data class RigInfo(
    val skins: Int,
    val bones: Int,
    val skinnedVertices: Long,
    /** Vertices whose weights do not add up to 1 (or are all zero). */
    val badWeightVertices: Long,
    val unweightedVertices: Long,
    val animations: Int,
    val hasHumanoidNames: Boolean,
    val faceBones: Int
) {
    val rigged get() = skins > 0
    val healthy get() = rigged && badWeightVertices == 0L && unweightedVertices == 0L && skinnedVertices > 0

    /** One short sentence for the viewer. */
    fun summary(): String = when {
        !rigged -> "No rig"
        skinnedVertices == 0L -> "Skeleton found, but no skin weights."
        healthy -> "Rigged: $bones bones, weights OK" + (if (faceBones > 0) ", $faceBones face bones" else "") +
            (if (animations > 0) ", $animations animation(s)" else "")
        else -> "Rigged: $bones bones, but $unweightedVertices vertices have no weight and $badWeightVertices have wrong weights."
    }
}

object RigInspector {
    fun inspect(glb: ByteArray): RigInfo {
        val b = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN)
        val jsonLength = b.getInt(12)
        val json = JSONObject(String(glb, 20, jsonLength, Charsets.UTF_8))
        val binStart = 20 + jsonLength + 8
        val skins = json.optJSONArray("skins")
        if (skins == null || skins.length() == 0 || glb.size < binStart) {
            return RigInfo(0, 0, 0, 0, 0, json.optJSONArray("animations")?.length() ?: 0, false, 0)
        }
        val nodes = json.optJSONArray("nodes")
        val names = ArrayList<String>()
        val used = HashSet<Int>()
        for (s in 0 until skins.length()) {
            val list = skins.getJSONObject(s).getJSONArray("joints")
            for (i in 0 until list.length()) {
                val n = list.getInt(i)
                if (used.add(n)) names.add((nodes?.optJSONObject(n)?.optString("name") ?: "").lowercase())
            }
        }
        val accessors = json.optJSONArray("accessors")
        val views = json.optJSONArray("bufferViews")
        val data = ByteBuffer.wrap(glb).order(ByteOrder.LITTLE_ENDIAN)
        var skinned = 0L
        var bad = 0L
        var none = 0L
        val meshes = json.optJSONArray("meshes")
        if (meshes != null && accessors != null && views != null) for (m in 0 until meshes.length()) {
            val prims = meshes.getJSONObject(m).optJSONArray("primitives") ?: continue
            for (p in 0 until prims.length()) {
                val attr = prims.getJSONObject(p).optJSONObject("attributes") ?: continue
                val wi = attr.optInt("WEIGHTS_0", -1)
                if (wi < 0 || !attr.has("JOINTS_0")) continue
                val a = accessors.getJSONObject(wi)
                if (!a.has("bufferView") || a.has("sparse")) continue
                val v = views.getJSONObject(a.getInt("bufferView"))
                val type = a.getInt("componentType")
                val size = when (type) { 5126 -> 4; 5123 -> 2; 5121 -> 1; else -> continue }
                val stride = v.optInt("byteStride", 0).let { if (it > 0) it else size * 4 }
                val start = binStart + v.optInt("byteOffset", 0) + a.optInt("byteOffset", 0)
                val count = a.getInt("count")
                if (start + (count - 1).toLong() * stride + size * 4 > glb.size) continue
                for (i in 0 until count) {
                    var sum = 0f
                    for (k in 0 until 4) {
                        val o = start + i * stride + k * size
                        sum += when (type) {
                            5126 -> data.getFloat(o)
                            5123 -> (data.getShort(o).toInt() and 0xFFFF) / 65535f
                            else -> (data.get(o).toInt() and 0xFF) / 255f
                        }
                    }
                    skinned++
                    if (sum <= 1e-6f) none++ else if (abs(sum - 1f) > 0.02f) bad++
                }
            }
        }
        return RigInfo(
            skins.length(), used.size, skinned, bad, none, json.optJSONArray("animations")?.length() ?: 0,
            names.any { it.contains("hips") || it.contains("pelvis") } && names.any { it.contains("head") },
            names.count { n -> listOf("jaw", "eye", "mouth", "brow", "lip").any { n.contains(it) } }
        )
    }
}
