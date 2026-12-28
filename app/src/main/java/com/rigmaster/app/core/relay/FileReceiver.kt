package com.rigmaster.app.core.relay

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Base64
import com.rigmaster.app.core.history.HistoryLog
import com.rigmaster.app.core.history.OutputNote
import com.rigmaster.app.core.library.Http
import org.json.JSONObject
import java.io.File

/**
 * Files Claude sends to the phone (for example a video it rendered): fetched piece by piece from the relay,
 * put back together byte for byte, saved in the phone's public folders, and written into History.
 */
object FileReceiver {
    private fun kindOf(name: String): Triple<String, String, Uri?> {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "mp4" -> Triple("video/mp4", Environment.DIRECTORY_MOVIES, if (Build.VERSION.SDK_INT >= 29) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else null)
            "webm" -> Triple("video/webm", Environment.DIRECTORY_MOVIES, if (Build.VERSION.SDK_INT >= 29) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else null)
            "mp3" -> Triple("audio/mpeg", Environment.DIRECTORY_MUSIC, if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI else null)
            "wav" -> Triple("audio/wav", Environment.DIRECTORY_MUSIC, if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.EXTERNAL_CONTENT_URI else null)
            "png" -> Triple("image/png", Environment.DIRECTORY_PICTURES, if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else null)
            "jpg", "jpeg" -> Triple("image/jpeg", Environment.DIRECTORY_PICTURES, if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else null)
            else -> Triple("model/gltf-binary", Environment.DIRECTORY_DOWNLOADS, if (Build.VERSION.SDK_INT >= 29) MediaStore.Downloads.EXTERNAL_CONTENT_URI else null)
        }
    }

    /** Receives every file that is complete on the relay. Returns how many were saved. */
    fun receiveAll(app: Context, appBase: String): Int {
        val list = JSONObject(Http.postJson("$appBase/files", "{}")).optJSONArray("files") ?: return 0
        var saved = 0
        for (i in 0 until list.length()) {
            val f = list.getJSONObject(i)
            val id = f.optString("id")
            val name = f.optString("name").ifBlank { "claude-$id.mp4" }
            val hid = "f-$id"
            HistoryLog.start(hid, f.optString("ai").ifBlank { "Claude" }, "file", f.optString("topic").ifBlank { name }, name)
            try {
                HistoryLog.step(hid, "Receiving $name from Claude")
                val tmp = File(app.cacheDir, "recv-$id.bin")
                tmp.outputStream().use { out ->
                    for (p in 1..f.optInt("parts")) {
                        val b64 = JSONObject(Http.postJson("$appBase/file_part", JSONObject().put("id", id).put("part", p).toString(), 60_000)).optString("content")
                        out.write(Base64.decode(b64, Base64.DEFAULT))
                    }
                }
                val out = save(app, tmp, name)
                tmp.delete()
                HistoryLog.output(hid, out)
                HistoryLog.finish(hid, "done")
                Http.postJson("$appBase/file_done", JSONObject().put("id", id).toString())
                saved++
            } catch (e: Exception) {
                HistoryLog.finish(hid, "failed", e.message ?: e.javaClass.simpleName)
                // Leave it on the relay so the next round tries again.
                throw e
            }
        }
        return saved
    }

    private fun save(app: Context, src: File, name: String): OutputNote {
        val (mime, dir, collection) = kindOf(name)
        val size = src.length()
        if (collection != null) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$dir/OptimusX")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = app.contentResolver.insert(collection, values) ?: error("Could not create the file on the phone.")
            try {
                app.contentResolver.openOutputStream(uri)!!.use { o -> src.inputStream().use { it.copyTo(o) } }
                app.contentResolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                app.contentResolver.delete(uri, null, null)
                throw e
            }
            return OutputNote(if (mime.startsWith("video")) "video" else "file", "$dir/OptimusX/$name", uri.toString(), size)
        }
        val d = File(app.getExternalFilesDir(dir), "OptimusX").apply { mkdirs() }
        val target = File(d, name)
        src.copyTo(target, true)
        return OutputNote(if (mime.startsWith("video")) "video" else "file", target.absolutePath, Uri.fromFile(target).toString(), size)
    }
}
