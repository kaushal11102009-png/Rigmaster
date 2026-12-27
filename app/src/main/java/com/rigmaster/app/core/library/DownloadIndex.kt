package com.rigmaster.app.core.library

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** One model file saved on the phone, and the library it came from. */
data class DownloadedModel(
    val source: String, val id: String, val name: String, val file: String,
    val bytes: Long, val triangles: Long, val thumb: String?, val time: Long
)

/** Remembers which library each downloaded model came from (library/downloads.json next to the files). */
object DownloadIndex {
    private fun dir(filesDir: File) = File(filesDir, "library")
    private fun indexFile(filesDir: File) = File(dir(filesDir), "downloads.json")

    fun label(source: String): String = when (source.lowercase()) {
        "grab3d" -> "Grab3D"
        "mint" -> "Mint CC0"
        "toxsam" -> "Free CC0 (ToxSam)"
        "link" -> "Pasted links"
        "mine" -> "My Uploads"
        else -> source.replaceFirstChar { it.uppercase() }
    }

    private fun readIndex(filesDir: File): List<DownloadedModel> = runCatching {
        val a = JSONArray(indexFile(filesDir).readText())
        (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { o ->
            DownloadedModel(
                o.getString("source"), o.getString("id"), o.getString("name"), o.getString("file"),
                o.optLong("bytes"), o.optLong("tris"), if (o.isNull("thumb")) null else o.optString("thumb"), o.optLong("time")
            )
        }
    }.getOrDefault(emptyList())

    private fun writeIndex(filesDir: File, items: List<DownloadedModel>) {
        val a = JSONArray()
        for (m in items) a.put(
            JSONObject().put("source", m.source).put("id", m.id).put("name", m.name).put("file", m.file)
                .put("bytes", m.bytes).put("tris", m.triangles).put("thumb", m.thumb ?: JSONObject.NULL).put("time", m.time)
        )
        dir(filesDir).mkdirs()
        val tmp = File(dir(filesDir), "downloads.json.tmp")
        tmp.writeText(a.toString())
        if (!tmp.renameTo(indexFile(filesDir))) { tmp.copyTo(indexFile(filesDir), true); tmp.delete() }
    }

    @Synchronized
    fun record(filesDir: File, m: DownloadedModel) {
        val rest = readIndex(filesDir).filter { it.file != m.file }
        writeIndex(filesDir, rest + m)
    }

    @Synchronized
    fun remove(filesDir: File, file: String) {
        File(dir(filesDir), file).delete()
        writeIndex(filesDir, readIndex(filesDir).filter { it.file != file })
    }

    /** Newest first. Files saved by an older version (no index entry) are listed with the library read from their name. */
    @Synchronized
    fun list(filesDir: File): List<DownloadedModel> {
        val known = readIndex(filesDir).filter { File(dir(filesDir), it.file).exists() }
        val names = known.map { it.file }.toSet()
        val extra = (dir(filesDir).listFiles() ?: emptyArray())
            .filter { it.isFile && it.name.endsWith(".glb", true) && it.name !in names }
            .map {
                val base = it.name.removeSuffix(".glb")
                DownloadedModel(base.substringBefore('-', "other"), base, base.substringAfter('-', base).replace('_', ' '), it.name, it.length(), 0, null, it.lastModified())
            }
        return (known + extra).sortedByDescending { it.time }
    }
}
