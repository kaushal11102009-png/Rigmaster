package com.rigmaster.app.core.importer

import com.rigmaster.app.core.rigging.Geometry

/** Colour of each vertex, taken from the base colour texture. Used to find the eyes. */
object VertexColors {
    class Pixels(val argb: IntArray, val width: Int, val height: Int)

    fun sample(g: Geometry, decode: (ByteArray) -> Pixels?): List<IntArray>? {
        val meshes = DrawMeshes.build(g)
        if (meshes.size != g.positionList.size) return null
        val cache = HashMap<ByteArray, Pixels?>()
        return meshes.map { m ->
            val count = m.positions.size / 3
            val pixels = m.image?.let { img -> cache.getOrPut(img) { decode(img) } }
            IntArray(count) { v ->
                var r = m.color[0]
                var gr = m.color[1]
                var b = m.color[2]
                if (pixels != null && m.uvs != null) {
                    val u = m.uvs[v * 2] - Math.floor(m.uvs[v * 2].toDouble()).toFloat()
                    val t = m.uvs[v * 2 + 1] - Math.floor(m.uvs[v * 2 + 1].toDouble()).toFloat()
                    val c = pixels.argb[(t * (pixels.height - 1)).toInt() * pixels.width + (u * (pixels.width - 1)).toInt()]
                    r *= (c shr 16 and 255) / 255f
                    gr *= (c shr 8 and 255) / 255f
                    b *= (c and 255) / 255f
                }
                (r.coerceIn(0f, 1f) * 255).toInt() shl 16 or ((gr.coerceIn(0f, 1f) * 255).toInt() shl 8) or (b.coerceIn(0f, 1f) * 255).toInt()
            }
        }
    }
}
