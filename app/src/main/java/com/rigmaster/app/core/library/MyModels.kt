package com.rigmaster.app.core.library

import java.io.File

/** The person's own models (for example their video character), kept in the same list as downloads under "My Uploads". */
object MyModels {
    const val SOURCE = "mine"

    private fun safe(name: String) = name.removeSuffix(".glb").replace(Regex("[^A-Za-z0-9._-]"), "_").take(60).ifBlank { "model" }

    /** Saves a copy of a GLB the person opened, so Claude can use it by name later. The original is untouched. */
    fun save(filesDir: File, name: String, bytes: ByteArray): File? {
        if (bytes.size < 20 || String(bytes, 0, 4, Charsets.US_ASCII) != "glTF") return null
        val id = safe(name)
        val file = File(File(filesDir, "library"), "$SOURCE-$id.glb")
        file.parentFile?.mkdirs()
        file.writeBytes(bytes)
        DownloadIndex.record(filesDir, DownloadedModel(SOURCE, id, name.removeSuffix(".glb"), file.name, file.length(), 0, null, System.currentTimeMillis()))
        return file
    }

    fun list(filesDir: File): List<DownloadedModel> = DownloadIndex.list(filesDir).filter { it.source == SOURCE }

    /** The best match for the words, or the newest upload when no name fits. */
    fun pick(items: List<DownloadedModel>, query: String?): DownloadedModel? {
        if (items.isEmpty()) return null
        val words = query.orEmpty().lowercase().split(Regex("\\s+")).filter { it.length > 1 }
        val hit = items.firstOrNull { m -> words.isNotEmpty() && words.all { m.name.lowercase().contains(it) } }
            ?: items.firstOrNull { m -> words.any { m.name.lowercase().contains(it) } }
        return hit ?: items.first()
    }
}
