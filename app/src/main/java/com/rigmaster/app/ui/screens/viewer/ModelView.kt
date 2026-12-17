package com.rigmaster.app.ui.screens.viewer

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import android.util.Log
import android.view.MotionEvent
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.rigmaster.app.core.importer.DrawMesh
import com.rigmaster.app.core.rigging.Geometry
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.hypot
import kotlin.math.max

private const val VERTEX = """
uniform mat4 mvp; uniform mat4 model;
attribute vec3 position; attribute vec3 normal; attribute vec2 uv;
varying vec3 n; varying vec2 t;
void main() { n = mat3(model) * normal; t = uv; gl_Position = mvp * vec4(position, 1.0); }
"""
private const val FRAGMENT = """
precision mediump float;
uniform vec4 color; uniform sampler2D map; uniform float textured; uniform float cut;
varying vec3 n; varying vec2 t;
void main() {
  vec4 c = color;
  if (textured > 0.5) c *= texture2D(map, t);
  if (c.a < cut) discard;
  float light = 0.45 + 0.55 * abs(dot(normalize(n), normalize(vec3(0.3, 0.5, 1.0))));
  gl_FragColor = vec4(c.rgb * light, 1.0);
}
"""

private class Uploaded(val mesh: DrawMesh, val buffers: IntArray, val texture: Int)

private class MeshRenderer(private val geometry: Geometry, private val meshes: List<DrawMesh>) : GLSurfaceView.Renderer {
    @Volatile var yaw = 0f
    @Volatile var pitch = 0f
    @Volatile var zoom = 1f
    @Volatile var panX = 0f
    @Volatile var panY = 0f

    private var program = 0
    private var aspect = 1f
    private var uploaded = emptyList<Uploaded>()

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) = safely {
        program = GLES20.glCreateProgram()
        for ((type, source) in listOf(GLES20.GL_VERTEX_SHADER to VERTEX, GLES20.GL_FRAGMENT_SHADER to FRAGMENT)) {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            GLES20.glAttachShader(program, shader)
        }
        for ((i, name) in listOf("position", "normal", "uv").withIndex()) GLES20.glBindAttribLocation(program, i, name)
        GLES20.glLinkProgram(program)
        uploaded = meshes.map(::upload)
    }

    private fun floats(data: FloatArray) = ByteBuffer.allocateDirect(data.size * 4)
        .order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(data); position(0) }

    private fun upload(mesh: DrawMesh): Uploaded {
        val buffers = IntArray(4)
        GLES20.glGenBuffers(4, buffers, 0)
        listOf(mesh.positions, mesh.normals, mesh.uvs ?: FloatArray(0)).forEachIndexed { i, data ->
            GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buffers[i])
            GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, data.size * 4, floats(data), GLES20.GL_STATIC_DRAW)
        }
        val indices = ByteBuffer.allocateDirect(mesh.indices.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer()
        indices.put(mesh.indices).position(0)
        GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, buffers[3])
        GLES20.glBufferData(GLES20.GL_ELEMENT_ARRAY_BUFFER, mesh.indices.size * 4, indices, GLES20.GL_STATIC_DRAW)
        return Uploaded(mesh, buffers, if (mesh.uvs != null) texture(mesh.image) else 0)
    }

    /** Decodes an embedded PNG/JPG, at most 2048 px, with power-of-two sides so it can repeat. */
    private fun texture(image: ByteArray?): Int {
        if (image == null) return 0
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(image, 0, image.size, options)
        options.inSampleSize = 1
        while (max(options.outWidth, options.outHeight) / options.inSampleSize > 2048) options.inSampleSize *= 2
        options.inJustDecodeBounds = false
        val bitmap = BitmapFactory.decodeByteArray(image, 0, image.size, options) ?: return 0
        fun pot(v: Int) = Integer.highestOneBit(v.coerceIn(1, 2048))
        val scaled = Bitmap.createScaledBitmap(bitmap, pot(bitmap.width), pot(bitmap.height), true)
        val id = IntArray(1)
        GLES20.glGenTextures(1, id, 0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, id[0])
        GLUtils.texImage2D(GLES20.GL_TEXTURE_2D, 0, scaled, 0)
        GLES20.glGenerateMipmap(GLES20.GL_TEXTURE_2D)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR_MIPMAP_LINEAR)
        return id[0]
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        aspect = width.toFloat() / max(height, 1)
    }

    override fun onDrawFrame(gl: GL10?) = safely {
        GLES20.glClearColor(0.84f, 0.89f, 0.98f, 1f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        GLES20.glUseProgram(program)

        val extent = max((0..2).maxOf { geometry.hi[it] - geometry.lo[it] }, 1e-6f)
        val model = FloatArray(16)
        Matrix.setIdentityM(model, 0)
        Matrix.rotateM(model, 0, pitch, 1f, 0f, 0f)
        Matrix.rotateM(model, 0, yaw, 0f, 1f, 0f)
        Matrix.scaleM(model, 0, 1f / extent, 1f / extent, 1f / extent)
        Matrix.translateM(
            model, 0, -(geometry.lo[0] + geometry.hi[0]) / 2, -(geometry.lo[1] + geometry.hi[1]) / 2,
            -(geometry.lo[2] + geometry.hi[2]) / 2
        )
        val view = FloatArray(16)
        Matrix.setLookAtM(view, 0, -panX, -panY, 2f / zoom, -panX, -panY, 0f, 0f, 1f, 0f)
        val projection = FloatArray(16)
        // Keeps the model inside narrow as well as wide viewports.
        val half = 0.02f * 0.32f / minOf(aspect, 1f)
        Matrix.frustumM(projection, 0, -half * aspect, half * aspect, -half, half, 0.02f, 50f)
        val viewModel = FloatArray(16)
        Matrix.multiplyMM(viewModel, 0, view, 0, model, 0)
        val mvp = FloatArray(16)
        Matrix.multiplyMM(mvp, 0, projection, 0, viewModel, 0)

        fun uniform(name: String) = GLES20.glGetUniformLocation(program, name)
        GLES20.glUniformMatrix4fv(uniform("mvp"), 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(uniform("model"), 1, false, model, 0)
        for (u in uploaded) {
            GLES20.glUniform4fv(uniform("color"), 1, u.mesh.color, 0)
            GLES20.glUniform1f(uniform("textured"), if (u.texture != 0) 1f else 0f)
            GLES20.glUniform1f(uniform("cut"), u.mesh.cutoff)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, u.texture)
            for ((i, size) in listOf(3, 3, 2).withIndex()) {
                if (i == 2 && u.mesh.uvs == null) {
                    GLES20.glDisableVertexAttribArray(i)
                    continue
                }
                GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, u.buffers[i])
                GLES20.glEnableVertexAttribArray(i)
                GLES20.glVertexAttribPointer(i, size, GLES20.GL_FLOAT, false, 0, 0)
            }
            GLES20.glBindBuffer(GLES20.GL_ELEMENT_ARRAY_BUFFER, u.buffers[3])
            GLES20.glDrawElements(GLES20.GL_TRIANGLES, u.mesh.indices.size, GLES20.GL_UNSIGNED_INT, 0)
        }
    }

    /** A drawing problem is logged instead of closing the app. */
    private fun safely(block: () -> Unit) {
        try {
            block()
        } catch (e: Throwable) {
            Log.e("RigMaster", "3D view failed", e)
        }
    }
}

@SuppressLint("ViewConstructor", "ClickableViewAccessibility")
private class ModelSurface(context: Context, val renderer: MeshRenderer) : GLSurfaceView(context) {
    private var lastX = 0f
    private var lastY = 0f
    private var span = 0f

    init {
        setEGLContextClientVersion(2)
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    /** One finger rotates; two fingers zoom and pan. */
    override fun onTouchEvent(e: MotionEvent): Boolean {
        parent.requestDisallowInterceptTouchEvent(true)
        val two = e.pointerCount > 1
        val x = if (two) (e.getX(0) + e.getX(1)) / 2 else e.x
        val y = if (two) (e.getY(0) + e.getY(1)) / 2 else e.y
        val distance = if (two) hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)) else 0f
        if (e.actionMasked == MotionEvent.ACTION_MOVE) {
            if (two) {
                if (span > 0f) renderer.zoom = (renderer.zoom * distance / span).coerceIn(0.3f, 10f)
                renderer.panX += (x - lastX) / height / renderer.zoom
                renderer.panY -= (y - lastY) / height / renderer.zoom
            } else {
                renderer.yaw += (x - lastX) * 0.4f
                renderer.pitch = (renderer.pitch + (y - lastY) * 0.4f).coerceIn(-90f, 90f)
            }
            requestRender()
        }
        // When a finger is added or lifted the reference point jumps, so measure again.
        val changed = e.actionMasked == MotionEvent.ACTION_POINTER_DOWN || e.actionMasked == MotionEvent.ACTION_POINTER_UP
        lastX = if (changed && e.actionMasked == MotionEvent.ACTION_POINTER_UP) e.getX(if (e.actionIndex == 0) 1 else 0) else x
        lastY = if (changed && e.actionMasked == MotionEvent.ACTION_POINTER_UP) e.getY(if (e.actionIndex == 0) 1 else 0) else y
        span = if (changed) 0f else distance
        return true
    }
}

@Composable
fun ModelView(geometry: Geometry, meshes: List<DrawMesh>, yaw: Float, pitch: Float, modifier: Modifier = Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { ModelSurface(it, MeshRenderer(geometry, meshes)) },
        update = { view ->
            // Selecting a view button resets the camera to that side.
            view.renderer.yaw = yaw
            view.renderer.pitch = pitch
            view.renderer.zoom = 1f
            view.renderer.panX = 0f
            view.renderer.panY = 0f
            view.requestRender()
        },
        onRelease = { it.onPause() }
    )
}
