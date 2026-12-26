package com.rigmaster.app.core.files

import android.content.ContentValues
import android.content.Context
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.rigmaster.app.core.history.OutputNote
import java.io.File

/** Saves a file the app made where the person can find it: Download/RigMaster. */
object FileSaver {
    fun saveGlb(context: Context, name: String, bytes: ByteArray): OutputNote {
        val safe = name.replace(Regex("[^A-Za-z0-9._ -]"), "_")
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safe)
                put(MediaStore.Downloads.MIME_TYPE, "model/gltf-binary")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/RigMaster")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("Could not create the file.")
            try {
                context.contentResolver.openOutputStream(uri, "w")!!.use { it.write(bytes) }
                context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            } catch (e: Exception) {
                context.contentResolver.delete(uri, null, null)
                throw e
            }
            return OutputNote("glb", "Download/RigMaster/$safe", uri.toString(), bytes.size.toLong())
        }
        val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "RigMaster").apply { mkdirs() }
        val f = File(dir, safe)
        f.writeBytes(bytes)
        return OutputNote("glb", f.absolutePath, android.net.Uri.fromFile(f).toString(), bytes.size.toLong())
    }
}
