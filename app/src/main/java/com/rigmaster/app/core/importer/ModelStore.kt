package com.rigmaster.app.core.importer

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.rigmaster.app.core.rigging.Geometry
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max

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
    /** Width, height, depth in model units (glTF uses metres). */
    val size: FloatArray,
    val geometry: Geometry,
    val drawMeshes: List<DrawMesh>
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

        // Reads everything the viewer needs now, so a bad file fails here with a message.
        val (geometry, drawMeshes) = DrawMeshes.load(bytes)
        return LoadedModel(
            name, bytes, meshes.length(), vertices, triangles,
            gltf.optJSONArray("materials")?.length() ?: 0,
            gltf.optJSONArray("images")?.length() ?: 0,
            joints.size, weights, FloatArray(3) { geometry.hi[it] - geometry.lo[it] }, geometry, drawMeshes
        )
    }

}
