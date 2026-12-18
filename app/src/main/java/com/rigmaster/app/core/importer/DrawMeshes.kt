package com.rigmaster.app.core.importer

import com.rigmaster.app.core.rigging.Geometry
import com.rigmaster.app.core.rigging.RigEngine
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/** One drawable primitive: world-space vertices plus its base colour and texture. */
class DrawMesh(
    val positions: FloatArray,
    val normals: FloatArray,
    val uvs: FloatArray?,
    val indices: IntArray,
    val color: FloatArray,
    val image: ByteArray?,
    val cutoff: Float
)

object DrawMeshes {
    fun build(g: Geometry): List<DrawMesh> {
        val json = g.json
        val data = ByteBuffer.wrap(g.bin).order(ByteOrder.LITTLE_ENDIAN)
        val accessors = json.getJSONArray("accessors")
        val views = json.getJSONArray("bufferViews")

        /** Reads an accessor as numbers; normalised integers become 0..1. */
        fun read(index: Int, size: Int): FloatArray {
            val a = accessors.getJSONObject(index)
            val v = views.getJSONObject(a.getInt("bufferView"))
            val type = a.getInt("componentType")
            val width = when (type) { 5121 -> 1; 5123 -> 2; else -> 4 }
            val start = v.optInt("byteOffset") + a.optInt("byteOffset")
            val stride = v.optInt("byteStride", size * width)
            return FloatArray(a.getInt("count") * size) {
                val at = start + it / size * stride + it % size * width
                when (type) {
                    5121 -> (data.get(at).toInt() and 255) / 255f
                    5123 -> (data.getShort(at).toInt() and 65535) / 65535f
                    else -> data.getFloat(at)
                }
            }
        }

        fun integers(index: Int): IntArray {
            val a = accessors.getJSONObject(index)
            val v = views.getJSONObject(a.getInt("bufferView"))
            val type = a.getInt("componentType")
            val width = when (type) { 5121 -> 1; 5123 -> 2; else -> 4 }
            val start = v.optInt("byteOffset") + a.optInt("byteOffset")
            return IntArray(a.getInt("count")) {
                val at = start + it * width
                when (type) {
                    5121 -> data.get(at).toInt() and 255
                    5123 -> data.getShort(at).toInt() and 65535
                    else -> data.getInt(at)
                }
            }
        }

        fun image(material: JSONObject?): ByteArray? {
            val info = material?.optJSONObject("pbrMetallicRoughness")?.optJSONObject("baseColorTexture") ?: return null
            val texture = json.getJSONArray("textures").getJSONObject(info.getInt("index"))
            // WebP textures are stored by an extension instead of the normal "source".
            val index = when {
                texture.has("source") -> texture.getInt("source")
                texture.optJSONObject("extensions")?.optJSONObject("EXT_texture_webp")?.has("source") == true ->
                    texture.getJSONObject("extensions").getJSONObject("EXT_texture_webp").getInt("source")
                else -> return null
            }
            val source = json.getJSONArray("images").getJSONObject(index)
            if (!source.has("bufferView")) return null
            val v = views.getJSONObject(source.getInt("bufferView"))
            val start = v.optInt("byteOffset")
            return g.bin.copyOfRange(start, start + v.getInt("byteLength"))
        }

        val out = ArrayList<DrawMesh>()
        for (part in g.parts) {
            val primitives = json.getJSONArray("meshes").getJSONObject(part.mesh).getJSONArray("primitives")
            for ((p, positions) in part.primitives.withIndex()) {
                val primitive = primitives.getJSONObject(p)
                val mode = primitive.optInt("mode", 4)
                if (mode !in 4..6) continue
                val attributes = primitive.getJSONObject("attributes")
                val count = positions.size / 3
                var indices = if (primitive.has("indices")) integers(primitive.getInt("indices")) else IntArray(count) { it }
                if (mode != 4) {
                    val strip = indices
                    indices = IntArray(maxOf(0, strip.size - 2) * 3) {
                        val t = it / 3
                        if (mode == 6) strip[if (it % 3 == 0) 0 else t + it % 3] else strip[t + it % 3]
                    }
                }
                require(indices.all { it in 0 until count }) { "The file has broken triangle indices." }

                // Smooth normals from the triangles, so lighting does not depend on the file.
                val normals = FloatArray(positions.size)
                for (i in 0 until indices.size / 3) {
                    val a = indices[i * 3] * 3
                    val b = indices[i * 3 + 1] * 3
                    val c = indices[i * 3 + 2] * 3
                    val ux = positions[b] - positions[a]
                    val uy = positions[b + 1] - positions[a + 1]
                    val uz = positions[b + 2] - positions[a + 2]
                    val vx = positions[c] - positions[a]
                    val vy = positions[c + 1] - positions[a + 1]
                    val vz = positions[c + 2] - positions[a + 2]
                    for (o in intArrayOf(a, b, c)) {
                        normals[o] += uy * vz - uz * vy
                        normals[o + 1] += uz * vx - ux * vz
                        normals[o + 2] += ux * vy - uy * vx
                    }
                }
                for (i in 0 until count) {
                    val o = i * 3
                    val length = sqrt(normals[o] * normals[o] + normals[o + 1] * normals[o + 1] + normals[o + 2] * normals[o + 2])
                    if (length > 0f) for (k in 0..2) normals[o + k] /= length
                }

                val material = if (primitive.has("material")) {
                    json.getJSONArray("materials").getJSONObject(primitive.getInt("material"))
                } else null
                val factor = material?.optJSONObject("pbrMetallicRoughness")?.optJSONArray("baseColorFactor")
                val color = FloatArray(4) { factor?.getDouble(it)?.toFloat() ?: if (factor == null && material == null) 0.7f else 1f }
                val uvs = if (attributes.has("TEXCOORD_0")) read(attributes.getInt("TEXCOORD_0"), 2) else null
                val cutoff = when (material?.optString("alphaMode")) {
                    "MASK" -> material.optDouble("alphaCutoff", 0.5).toFloat()
                    "BLEND" -> 0.1f
                    else -> 0f
                }
                out.add(DrawMesh(positions, normals, uvs, indices, color, image(material), cutoff))
            }
        }
        require(out.isNotEmpty()) { "No triangles to show in this file." }
        return out
    }

    /** Reads the file for viewing; rigged files are allowed. */
    fun load(glb: ByteArray): Pair<Geometry, List<DrawMesh>> {
        val geometry = RigEngine.read(glb, allowRig = true)
        return geometry to build(geometry)
    }
}
