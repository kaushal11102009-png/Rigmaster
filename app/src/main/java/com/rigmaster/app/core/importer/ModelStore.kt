package com.rigmaster.app.core.importer

import android.content.Context
import android.net.Uri
import android.opengl.Matrix
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min

/** Everything here is read from the chosen file. */
data class LoadedModel(
    val name: String,
    val bytes: ByteArray,
    val meshes: Int,
    val vertices: Long,
    val triangles: Long,
    val materials: Int,
    val textures: Int,
    val bones: Int,
    val hasSkinWeights: Boolean,
    /** Width, height, depth in model units (glTF uses metres). Null if unknown. */
    val size: FloatArray?
)

object ModelStore {
    private const val MAX_BYTES = 100L * 1024 * 1024

    var current: LoadedModel? = null
        private set

    fun load(context: Context, uri: Uri) {
        var name = "model.glb"
        var length = -1L
        if (uri.scheme == "file") {
            val file = java.io.File(uri.path!!)
            name = file.name
            length = file.length()
        } else context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val s = c.getColumnIndex(OpenableColumns.SIZE)
                if (n >= 0) name = c.getString(n) ?: name
                if (s >= 0 && !c.isNull(s)) length = c.getLong(s)
            }
        }
        require(name.endsWith(".glb", ignoreCase = true)) { "Only .glb files are supported in this version." }
        require(length <= MAX_BYTES) { "File is larger than 100 MB." }
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("Could not open the file.")
        current = parse(name, bytes)
    }

    private fun parse(name: String, bytes: ByteArray): LoadedModel {
        require(bytes.size > 20) { "Not a valid GLB file." }
        val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        require(header.getInt(0) == 0x46546C67 && header.getInt(4) == 2) { "Not a valid GLB 2.0 file." }
        val jsonLength = header.getInt(12)
        require(header.getInt(16) == 0x4E4F534A && jsonLength > 0 && jsonLength <= bytes.size - 20) {
            "Not a valid GLB file."
        }
        val gltf = JSONObject(String(bytes, 20, jsonLength, Charsets.UTF_8))
        val meshes = gltf.optJSONArray("meshes") ?: JSONArray()
        val accessors = gltf.optJSONArray("accessors") ?: JSONArray()
        val nodes = gltf.optJSONArray("nodes") ?: JSONArray()

        var vertices = 0L
        var triangles = 0L
        var weights = false
        for (i in 0 until meshes.length()) {
            val prims = meshes.getJSONObject(i).getJSONArray("primitives")
            for (p in 0 until prims.length()) {
                val prim = prims.getJSONObject(p)
                val attr = prim.getJSONObject("attributes")
                val pos = attr.optInt("POSITION", -1)
                if (pos < 0) continue
                val count = accessors.getJSONObject(pos).getLong("count")
                vertices += count
                val indices = prim.optInt("indices", -1)
                val used = if (indices >= 0) accessors.getJSONObject(indices).getLong("count") else count
                when (prim.optInt("mode", 4)) {
                    4 -> triangles += used / 3
                    5, 6 -> triangles += max(0L, used - 2)
                }
                if (attr.has("JOINTS_0") && attr.has("WEIGHTS_0")) weights = true
            }
        }

        val joints = HashSet<Int>()
        val skins = gltf.optJSONArray("skins") ?: JSONArray()
        for (i in 0 until skins.length()) {
            val list = skins.getJSONObject(i).getJSONArray("joints")
            for (j in 0 until list.length()) joints.add(list.getInt(j))
        }

        return LoadedModel(
            name, bytes, meshes.length(), vertices, triangles,
            gltf.optJSONArray("materials")?.length() ?: 0,
            gltf.optJSONArray("images")?.length() ?: 0,
            joints.size, weights, bounds(gltf, nodes, meshes, accessors)
        )
    }

    /** World-space bounding box of all meshes, using node transforms (rest pose). */
    private fun bounds(gltf: JSONObject, nodes: JSONArray, meshes: JSONArray, accessors: JSONArray): FloatArray? {
        val lo = FloatArray(3) { Float.MAX_VALUE }
        val hi = FloatArray(3) { -Float.MAX_VALUE }

        fun visit(index: Int, parent: FloatArray, depth: Int) {
            if (depth > 256) return
            val node = nodes.getJSONObject(index)
            val world = FloatArray(16)
            Matrix.multiplyMM(world, 0, parent, 0, local(node), 0)
            val mesh = node.optInt("mesh", -1)
            if (mesh >= 0) {
                // Skinned meshes ignore their node transform in glTF.
                val m = if (node.has("skin")) identity() else world
                val prims = meshes.getJSONObject(mesh).getJSONArray("primitives")
                for (p in 0 until prims.length()) {
                    val pos = prims.getJSONObject(p).getJSONObject("attributes").optInt("POSITION", -1)
                    if (pos < 0) continue
                    val a = accessors.getJSONObject(pos)
                    val mn = a.optJSONArray("min") ?: continue
                    val mx = a.optJSONArray("max") ?: continue
                    for (corner in 0 until 8) {
                        val v = FloatArray(4) { 1f }
                        for (k in 0..2) v[k] = (if (corner and (1 shl k) == 0) mn else mx).getDouble(k).toFloat()
                        val out = FloatArray(4)
                        Matrix.multiplyMV(out, 0, m, 0, v, 0)
                        for (k in 0..2) {
                            lo[k] = min(lo[k], out[k])
                            hi[k] = max(hi[k], out[k])
                        }
                    }
                }
            }
            val children = node.optJSONArray("children") ?: return
            for (c in 0 until children.length()) visit(children.getInt(c), world, depth + 1)
        }

        val scenes = gltf.optJSONArray("scenes") ?: return null
        val roots = scenes.getJSONObject(gltf.optInt("scene", 0)).optJSONArray("nodes") ?: return null
        for (i in 0 until roots.length()) visit(roots.getInt(i), identity(), 0)
        return if (lo[0] <= hi[0]) FloatArray(3) { hi[it] - lo[it] } else null
    }

    private fun identity() = FloatArray(16).also { Matrix.setIdentityM(it, 0) }

    private fun local(node: JSONObject): FloatArray {
        node.optJSONArray("matrix")?.let { a -> return FloatArray(16) { a.getDouble(it).toFloat() } }
        val t = node.optJSONArray("translation")
        val r = node.optJSONArray("rotation")
        val s = node.optJSONArray("scale")
        val x = r?.getDouble(0)?.toFloat() ?: 0f
        val y = r?.getDouble(1)?.toFloat() ?: 0f
        val z = r?.getDouble(2)?.toFloat() ?: 0f
        val w = r?.getDouble(3)?.toFloat() ?: 1f
        val sx = s?.getDouble(0)?.toFloat() ?: 1f
        val sy = s?.getDouble(1)?.toFloat() ?: 1f
        val sz = s?.getDouble(2)?.toFloat() ?: 1f
        return floatArrayOf(
            (1 - 2 * (y * y + z * z)) * sx, 2 * (x * y + z * w) * sx, 2 * (x * z - y * w) * sx, 0f,
            2 * (x * y - z * w) * sy, (1 - 2 * (x * x + z * z)) * sy, 2 * (y * z + x * w) * sy, 0f,
            2 * (x * z + y * w) * sz, 2 * (y * z - x * w) * sz, (1 - 2 * (x * x + y * y)) * sz, 0f,
            t?.getDouble(0)?.toFloat() ?: 0f, t?.getDouble(1)?.toFloat() ?: 0f, t?.getDouble(2)?.toFloat() ?: 0f, 1f
        )
    }
}
