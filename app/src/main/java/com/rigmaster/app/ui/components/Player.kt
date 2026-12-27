package com.rigmaster.app.ui.components

import android.media.AudioAttributes
import android.media.MediaPlayer
import androidx.compose.runtime.*

/** One small audio player for previews. [toggle] starts a file or a link, or stops it when it is already playing. */
class Preview {
    private val player = MediaPlayer()
    var playing by mutableStateOf<String?>(null)
        private set

    fun toggle(source: String) {
        if (playing == source) { stop(); return }
        runCatching {
            player.reset()
            player.setAudioAttributes(AudioAttributes.Builder().setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).setUsage(AudioAttributes.USAGE_MEDIA).build())
            player.setDataSource(source)
            player.setOnPreparedListener { it.start() }
            player.setOnCompletionListener { playing = null }
            player.setOnErrorListener { _, _, _ -> playing = null; true }
            player.prepareAsync()
            playing = source
        }.onFailure { playing = null }
    }

    fun stop() { runCatching { player.stop() }; player.reset(); playing = null }
    fun release() { runCatching { player.release() } }
}

@Composable
fun rememberPreview(): Preview {
    val p = remember { Preview() }
    DisposableEffect(Unit) { onDispose { p.release() } }
    return p
}
