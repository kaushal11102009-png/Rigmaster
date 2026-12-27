package com.rigmaster.app.core.audio

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

class AudioItem(val file: File, val category: String, val name: String, val seconds: Int)

/** Music and sound effects the person imports, and voice lines made in the app. Kept in the app's private folder. */
object AudioStore {
    val categories = listOf("music" to "Music", "sfx" to "Sound Effects", "voice" to "Voices")

    fun dir(c: Context, category: String) = File(c.filesDir, "audio/$category")

    fun list(c: Context, category: String): List<AudioItem> =
        (dir(c, category).listFiles() ?: emptyArray()).filter { it.isFile }.sortedByDescending { it.lastModified() }.map {
            AudioItem(it, category, it.nameWithoutExtension, seconds(it))
        }

    private fun seconds(f: File): Int = runCatching {
        val m = MediaMetadataRetriever()
        try { m.setDataSource(f.path); (m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLong() ?: 0L).div(1000).toInt() } finally { m.release() }
    }.getOrDefault(0)

    /** Copies a picked audio file in. Fails if the phone cannot read it as audio. */
    fun import(c: Context, uri: Uri, category: String): AudioItem {
        val raw = c.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null } ?: "audio"
        val clean = raw.replace(Regex("[^\\p{L}\\p{N} ._-]"), "_")
        val target = File(dir(c, category), clean).also { it.parentFile?.mkdirs() }
        c.contentResolver.openInputStream(uri)?.use { i -> target.outputStream().use { o -> i.copyTo(o) } } ?: error("Could not read that file.")
        if (seconds(target) <= 0) { target.delete(); error("That file is not playable audio.") }
        return AudioItem(target, category, target.nameWithoutExtension, seconds(target))
    }

    fun mmss(s: Int) = "%d:%02d".format(s / 60, s % 60)
}
