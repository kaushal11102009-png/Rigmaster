package com.rigmaster.app.ui.screens.face

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import com.rigmaster.app.core.importer.DrawMeshes
import com.rigmaster.app.core.rigging.Geometry
import com.rigmaster.app.core.rigging.Joint
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The head of the model as textured triangles that can be bent by the face bones. */
class FacePreview(g: Geometry, joints: List<Joint>) {
    class Layer(val bitmap: Bitmap?, val fill: Int, val points: IntArray, val uv: FloatArray) {
        var order = IntArray(0)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            if (bitmap != null) shader = BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
            else this.color = fill
        }
        val triangles get() = points.size / 3
    }

    val layers = ArrayList<Layer>()
    val surface = g.surface
    val centreX: Float
    val centreY: Float
    val headHeight: Float
    private var verts = FloatArray(0)

    init {
        val tip = joints.first { it.name == "JawTip" }
        val bottom = tip.y - (g.hi[1] - tip.y) * 0.06f
        headHeight = g.hi[1] - bottom
        centreX = tip.x
        centreY = (g.hi[1] + bottom) / 2
        val meshes = DrawMeshes.build(g)
        val maps = surface.pointOf
        val bitmaps = HashMap<ByteArray, Bitmap?>()
        if (meshes.size == maps.size) for ((k, m) in meshes.withIndex()) {
            val pts = ArrayList<Int>()
            val uv = ArrayList<Float>()
            val bitmap = m.image?.let { img ->
                bitmaps.getOrPut(img) {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(img, 0, img.size, bounds)
                    var step = 1
                    while (max(bounds.outWidth, bounds.outHeight) / step > 2048) step *= 2
                    BitmapFactory.decodeByteArray(img, 0, img.size, BitmapFactory.Options().apply { inSampleSize = step })
                }
            }
            for (t in 0 until m.indices.size / 3) {
                val a = m.indices[t * 3]
                val b = m.indices[t * 3 + 1]
                val c = m.indices[t * 3 + 2]
                if (m.positions[a * 3 + 1] < bottom || m.positions[b * 3 + 1] < bottom || m.positions[c * 3 + 1] < bottom) continue
                for (v in intArrayOf(a, b, c)) {
                    pts.add(maps[k][v])
                    if (m.uvs != null && bitmap != null) {
                        uv.add(m.uvs[v * 2] * bitmap.width)
                        uv.add(m.uvs[v * 2 + 1] * bitmap.height)
                    } else { uv.add(0f); uv.add(0f) }
                }
            }
            if (pts.isNotEmpty()) {
                val c = m.color
                val argb = (255 shl 24) or ((c[0] * 255).toInt() shl 16) or ((c[1] * 255).toInt() shl 8) or (c[2] * 255).toInt()
                layers.add(Layer(bitmap, argb, pts.toIntArray(), uv.toFloatArray()))
            }
        }
        setAngle(0f)
    }

    /** Sorts triangles far to near for the view angle (degrees around the vertical axis). */
    fun setAngle(degrees: Float) {
        val a = Math.toRadians(degrees.toDouble())
        val s = sin(a).toFloat()
        val c = cos(a).toFloat()
        for (layer in layers) {
            val depth = FloatArray(layer.triangles) { t ->
                var sum = 0f
                for (k in 0..2) {
                    val p = layer.points[t * 3 + k]
                    sum += (surface.x(p) - centreX) * s + surface.z(p) * c
                }
                sum
            }
            layer.order = (0 until layer.triangles).sortedBy { depth[it] }.toIntArray()
        }
    }

    /** Draws the head. delta holds the movement of every surface point (x, y, z). */
    fun draw(
        canvas: Canvas, width: Float, height: Float, degrees: Float, zoom: Float,
        move: (Int, FloatArray) -> Unit
    ): Float {
        val a = Math.toRadians(degrees.toDouble())
        val s = sin(a).toFloat()
        val c = cos(a).toFloat()
        val scale = min(width / (headHeight * 0.95f), height / (headHeight * 1.05f)) * zoom
        val d = FloatArray(3)
        for (layer in layers) {
            val n = layer.triangles
            if (verts.size < n * 6) verts = FloatArray(n * 6)
            val tex = FloatArray(n * 6)
            for ((slot, t) in layer.order.withIndex()) {
                for (k in 0..2) {
                    val p = layer.points[t * 3 + k]
                    d[0] = 0f; d[1] = 0f; d[2] = 0f
                    move(p, d)
                    val x = surface.x(p) + d[0] - centreX
                    val y = surface.y(p) + d[1]
                    val z = surface.z(p) + d[2]
                    // Seen from the front (+Z), the model's left (+X) is on the left of the screen.
                    val horizontal = x * c - z * s
                    verts[(slot * 3 + k) * 2] = width / 2 - horizontal * scale
                    verts[(slot * 3 + k) * 2 + 1] = height / 2 - (y - centreY) * scale
                    tex[(slot * 3 + k) * 2] = layer.uv[(t * 3 + k) * 2]
                    tex[(slot * 3 + k) * 2 + 1] = layer.uv[(t * 3 + k) * 2 + 1]
                }
            }
            canvas.drawVertices(
                Canvas.VertexMode.TRIANGLES, n * 6, verts, 0, tex, 0, null, 0, null, 0, 0, layer.paint
            )
        }
        return scale
    }

    /** Screen position of a point of the model. */
    fun project(x: Float, y: Float, z: Float, width: Float, height: Float, degrees: Float, scale: Float): Pair<Float, Float> {
        val a = Math.toRadians(degrees.toDouble())
        val horizontal = (x - centreX) * cos(a).toFloat() - z * sin(a).toFloat()
        return (width / 2 - horizontal * scale) to (height / 2 - (y - centreY) * scale)
    }
}
