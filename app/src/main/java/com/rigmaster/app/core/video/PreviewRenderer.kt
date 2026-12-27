package com.rigmaster.app.core.video

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Shader
import com.rigmaster.app.core.animation.PreviewMesh
import com.rigmaster.app.core.animation.Skeleton
import com.rigmaster.app.core.rigging.Geometry
import com.rigmaster.app.core.rigging.Joint
import com.rigmaster.app.core.rigging.RigEngine
import com.rigmaster.app.ui.screens.face.FaceClips
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** The body view and the finer face view of one rigged model, ready to be drawn on any Canvas. */
class PreviewSet(val body: PreviewRenderer?, val face: PreviewRenderer?)

object PreviewBuilder {
    /** Builds the textured preview meshes. Heavy: call it off the main thread. */
    fun build(geometry: Geometry, joints: List<Joint>, withBody: Boolean = true, withFace: Boolean = true): PreviewSet {
        val (ids, w) = RigEngine.surfaceWeights(geometry, joints)
        val built = if (withBody) PreviewMesh.build(geometry, joints, ids, w) else null
        // Face view shows only the head, so it can afford a much finer copy of it (sharper painted detail).
        val faceBuilt = if (withFace) PreviewMesh.build(geometry, joints, ids, w, maxTriangles = 80_000, headDetail = 0.65f, headOnly = true) else null
        val pictures = HashMap<ByteArray, Bitmap?>()
        built?.let { pictures.putAll(decodeTextures(it)) }
        faceBuilt?.let { for ((k, v) in decodeTextures(it)) if (!pictures.containsKey(k)) pictures[k] = v }
        return PreviewSet(built?.let { PreviewRenderer(it, pictures) }, faceBuilt?.let { PreviewRenderer(it, pictures) })
    }
}


/** Skins the preview mesh and paints it far to near; textured layers use the model's own picture. */
class PreviewRenderer(val mesh: PreviewMesh, bitmaps: Map<ByteArray, Bitmap?>) {
    private class Slot(val layer: PreviewMesh.Layer, val bitmap: Bitmap?) {
        val n = layer.count
        val sx = FloatArray(n)
        val sy = FloatArray(n)
        val depth = FloatArray(n)
        val tris = layer.triangles.size / 3
        val keys = LongArray(tris)
        val verts = FloatArray(tris * 6)
        val tex = FloatArray(if (bitmap != null && layer.uv != null) tris * 6 else 0)
        val colours = IntArray(if (tex.isEmpty()) tris * 3 else 0)
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
            if (bitmap != null) shader = BitmapShader(bitmap, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        }
    }

    private val slots = mesh.layers.map { Slot(it, it.image?.let { img -> bitmaps[img] }) }
    private val shadow = android.graphics.Paint().apply { color = 0x22061542; isAntiAlias = true }
    private val light = floatArrayOf(0.35f, 0.55f, 0.75f).let { l -> val n = sqrt(l[0] * l[0] + l[1] * l[1] + l[2] * l[2]); floatArrayOf(l[0] / n, l[1] / n, l[2] / n) }

    /** Synchronized: the on-screen preview and a video recording must never draw with the same mesh at once. */
    @Synchronized fun draw(
        canvas: android.graphics.Canvas, w: Float, h: Float, yaw: Float, faceView: Boolean,
        floor: Float, top: Float, joints: List<com.rigmaster.app.core.rigging.Joint>, skeleton: Skeleton,
        shadowOn: Boolean = true
    ) {
        mesh.skin(skeleton)
        val a = Math.toRadians(yaw.toDouble())
        val s = sin(a).toFloat()
        val c = cos(a).toFloat()
        val height = top - floor
        val centreX: Float
        val centreY: Float
        val scale: Float
        if (faceView) {
            val hh = FaceClips.headHeight(top, joints).takeIf { it > 0f } ?: height * 0.25f
            centreY = top - hh / 2
            centreX = joints.firstOrNull { it.name == "JawTip" }?.x ?: 0f
            scale = min(w / (hh * 1.2f), h / (hh * 1.3f))
        } else {
            centreY = floor + height * 0.65f
            centreX = joints.firstOrNull { it.name == "Hips" }?.x ?: 0f
            scale = min(w / (height * 0.9f), h / (height * 1.4f))
        }
        if (!faceView && shadowOn) {
            val gy = h / 2 - (floor - centreY) * scale
            canvas.drawOval(w / 2 - height * scale * 0.22f, gy - 8f, w / 2 + height * scale * 0.22f, gy + 8f, shadow)
        }
        for (slot in slots) {
            val posed = slot.layer.posed
            var minD = Float.MAX_VALUE
            var maxD = -Float.MAX_VALUE
            for (i in 0 until slot.n) {
                val x = posed[i * 3] - centreX
                val y = posed[i * 3 + 1]
                val z = posed[i * 3 + 2]
                // Seen from the front (+Z), the model's left (+X) is on the left of the screen.
                slot.sx[i] = w / 2 - (x * c - z * s) * scale
                slot.sy[i] = h / 2 - (y - centreY) * scale
                val d = x * s + z * c
                slot.depth[i] = d
                minD = min(minD, d); maxD = max(maxD, d)
            }
            val range = max(maxD - minD, 1e-6f)
            val t = slot.layer.triangles
            for (k in 0 until slot.tris) {
                val d = (slot.depth[t[k * 3]] + slot.depth[t[k * 3 + 1]] + slot.depth[t[k * 3 + 2]]) / 3f
                slot.keys[k] = (((d - minD) / range * 1_000_000f).toLong() shl 32) or k.toLong()
            }
            java.util.Arrays.sort(slot.keys)
            val textured = slot.tex.isNotEmpty()
            val bw = slot.bitmap?.width ?: 1
            val bh = slot.bitmap?.height ?: 1
            val uv = slot.layer.uv
            for (n in 0 until slot.tris) {
                val k = (slot.keys[n] and 0xFFFFFFFFL).toInt()
                for (m in 0..2) {
                    val v = t[k * 3 + m]
                    slot.verts[(n * 3 + m) * 2] = slot.sx[v]
                    slot.verts[(n * 3 + m) * 2 + 1] = slot.sy[v]
                    if (textured && uv != null) {
                        slot.tex[(n * 3 + m) * 2] = uv[v * 2] * bw
                        slot.tex[(n * 3 + m) * 2 + 1] = uv[v * 2 + 1] * bh
                    }
                }
                if (!textured) {
                    val a0 = t[k * 3]; val b0 = t[k * 3 + 1]; val c0 = t[k * 3 + 2]
                    val ux = posed[b0 * 3] - posed[a0 * 3]; val uy = posed[b0 * 3 + 1] - posed[a0 * 3 + 1]; val uz = posed[b0 * 3 + 2] - posed[a0 * 3 + 2]
                    val vx = posed[c0 * 3] - posed[a0 * 3]; val vy = posed[c0 * 3 + 1] - posed[a0 * 3 + 1]; val vz = posed[c0 * 3 + 2] - posed[a0 * 3 + 2]
                    var nx = uy * vz - uz * vy; var ny = uz * vx - ux * vz; var nz = ux * vy - uy * vx
                    val len = sqrt(nx * nx + ny * ny + nz * nz)
                    val shade = if (len < 1e-12f) 0.8f else {
                        nx /= len; ny /= len; nz /= len
                        0.55f + 0.45f * kotlin.math.abs(nx * light[0] + ny * light[1] + nz * light[2])
                    }
                    for (m in 0..2) {
                        val v = t[k * 3 + m]
                        val col = slot.layer.colors?.get(v) ?: slot.layer.fill
                        slot.colours[n * 3 + m] = (255 shl 24) or (((col shr 16 and 255) * shade).toInt() shl 16) or
                            (((col shr 8 and 255) * shade).toInt() shl 8) or ((col and 255) * shade).toInt()
                    }
                }
            }
            canvas.drawVertices(
                android.graphics.Canvas.VertexMode.TRIANGLES, slot.tris * 6, slot.verts, 0,
                if (textured) slot.tex else null, 0, if (textured) null else slot.colours, 0, null, 0, 0, slot.paint
            )
        }
    }
}

/** Decodes each distinct texture once, at most 2048 pixels on the long side. */
internal fun decodeTextures(mesh: PreviewMesh): Map<ByteArray, Bitmap?> {
    val out = HashMap<ByteArray, Bitmap?>()
    for (layer in mesh.layers) {
        val img = layer.image ?: continue
        if (out.containsKey(img)) continue
        out[img] = try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(img, 0, img.size, bounds)
            var step = 1
            while (max(bounds.outWidth, bounds.outHeight) / step > 2048) step *= 2
            BitmapFactory.decodeByteArray(img, 0, img.size, BitmapFactory.Options().apply { inSampleSize = step })
        } catch (e: Exception) { null }
    }
    return out
}
