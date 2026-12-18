package com.rigmaster.app.core.importer

import android.graphics.BitmapFactory
import com.rigmaster.app.core.rigging.Geometry

/** Android side of VertexColors: decodes the texture (PNG, JPEG or WebP) at reduced size. */
object TextureColors {
    fun sample(g: Geometry): List<IntArray>? = try {
        VertexColors.sample(g) { bytes ->
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var step = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / step > 1024) step *= 2
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = step })
            bitmap?.let {
                val pixels = IntArray(it.width * it.height)
                it.getPixels(pixels, 0, it.width, 0, 0, it.width, it.height)
                val result = VertexColors.Pixels(pixels, it.width, it.height)
                it.recycle()
                result
            }
        }
    } catch (e: Exception) {
        null
    } catch (e: OutOfMemoryError) {
        null
    }
}
