package com.rigmaster.app.core.settings

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue

/** The person's own text size. Medium is a little larger than the system default so every screen reads clearly. */
object TextScale {
    const val SMALL = 1.0f
    const val MEDIUM = 1.15f
    const val LARGE = 1.3f
    private const val PREFS = "ui"
    private const val KEY = "text_scale"

    var value by mutableFloatStateOf(MEDIUM)
        private set

    fun load(c: Context) {
        value = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getFloat(KEY, MEDIUM).coerceIn(SMALL, LARGE)
    }

    fun set(c: Context, v: Float) {
        value = v.coerceIn(SMALL, LARGE)
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putFloat(KEY, value).apply()
    }

    fun label(v: Float = value) = when {
        v < 1.07f -> "Small"
        v < 1.22f -> "Medium"
        else -> "Large"
    }
}

/** Video options chosen on the Mesh Tools page. */
object VideoPrefs {
    fun mouthInVideo(c: Context) = c.getSharedPreferences("ui", Context.MODE_PRIVATE).getBoolean("mouth_video", false)
    fun setMouthInVideo(c: Context, on: Boolean) { c.getSharedPreferences("ui", Context.MODE_PRIVATE).edit().putBoolean("mouth_video", on).apply() }
}
