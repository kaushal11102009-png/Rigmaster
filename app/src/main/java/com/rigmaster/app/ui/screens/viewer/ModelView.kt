package com.rigmaster.app.ui.screens.viewer

import android.annotation.SuppressLint
import android.opengl.Matrix
import android.view.Choreographer
import android.view.SurfaceView
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.google.android.filament.IndirectLight
import com.google.android.filament.Skybox
import com.google.android.filament.utils.ModelViewer
import com.google.android.filament.utils.Utils
import java.nio.ByteBuffer

private class Holder(val surface: SurfaceView, val viewer: ModelViewer) {
    var base: FloatArray? = null

    /** Turns the model around its centre (Filament's default object position). */
    fun rotate(yaw: Float, pitch: Float) {
        val asset = viewer.asset ?: return
        val start = base ?: return
        val rot = FloatArray(16)
        Matrix.setIdentityM(rot, 0)
        Matrix.translateM(rot, 0, 0f, 0f, -4f)
        Matrix.rotateM(rot, 0, pitch, 1f, 0f, 0f)
        Matrix.rotateM(rot, 0, yaw, 0f, 1f, 0f)
        Matrix.translateM(rot, 0, 0f, 0f, 4f)
        val out = FloatArray(16)
        Matrix.multiplyMM(out, 0, rot, 0, start, 0)
        val tm = viewer.engine.transformManager
        tm.setTransform(tm.getInstance(asset.root), out)
    }
}

@SuppressLint("ClickableViewAccessibility")
@Composable
fun ModelView(bytes: ByteArray, yaw: Float, pitch: Float, modifier: Modifier = Modifier) {
    var holder by remember { mutableStateOf<Holder?>(null) }

    AndroidView(
        modifier = modifier,
        factory = { context ->
            Utils.init()
            val surface = SurfaceView(context)
            val viewer = ModelViewer(surface)
            surface.setOnTouchListener { _, event -> viewer.onTouchEvent(event); true }
            val engine = viewer.engine
            viewer.scene.skybox = Skybox.Builder().color(0.80f, 0.86f, 0.96f, 1f).build(engine)
            viewer.scene.indirectLight = IndirectLight.Builder()
                .irradiance(1, floatArrayOf(1f, 1f, 1f))
                .intensity(30_000f)
                .build(engine)
            val buffer = ByteBuffer.allocateDirect(bytes.size).put(bytes)
            buffer.flip()
            viewer.loadModelGlb(buffer)
            viewer.transformToUnitCube()
            holder = Holder(surface, viewer).also { h ->
                viewer.asset?.let { asset ->
                    val tm = engine.transformManager
                    h.base = tm.getTransform(tm.getInstance(asset.root), FloatArray(16))
                }
            }
            surface
        }
    )

    LaunchedEffect(holder, yaw, pitch) { holder?.rotate(yaw, pitch) }

    DisposableEffect(holder) {
        val choreographer = Choreographer.getInstance()
        val frame = object : Choreographer.FrameCallback {
            override fun doFrame(time: Long) {
                val h = holder ?: return
                choreographer.postFrameCallback(this)
                if (h.surface.isAttachedToWindow) h.viewer.render(time)
            }
        }
        choreographer.postFrameCallback(frame)
        onDispose { choreographer.removeFrameCallback(frame) }
    }
}
