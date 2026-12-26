package com.rigmaster.app.core.library

import android.content.Context
import java.io.File

/** Free CC0 models from the ToxSam registry (Polygonal Mind collections). Cached on the phone for a day. */
object ToxSamSource : ModelSource {
    override val name = "Free CC0 (ToxSam)"
    override val key = "toxsam"
    private const val MAX_AGE_MS = 24L * 60 * 60 * 1000

    private fun cacheFile(c: Context) = File(c.filesDir, "library/toxsam-models.json")

    override suspend fun list(context: Context, refresh: Boolean): CatalogResult {
        val cache = cacheFile(context)
        val fresh = cache.exists() && System.currentTimeMillis() - cache.lastModified() < MAX_AGE_MS
        if (fresh && !refresh) runCatching { return CatalogResult(ModelListJson.read(cache.readText()), true, null) }
        return try {
            val projects = ToxSamParser.projects(Http.getText("${ToxSamParser.BASE}/projects.json"))
            val models = ArrayList<LibraryModel>()
            for (p in projects) {
                // One broken collection file must not hide the others.
                runCatching { models += ToxSamParser.assets(p, Http.getText("${ToxSamParser.BASE}/${p.file}")) }
            }
            require(models.isNotEmpty()) { "The list was empty." }
            cache.parentFile?.mkdirs()
            cache.writeText(ModelListJson.write(models))
            CatalogResult(models, false, null)
        } catch (e: Exception) {
            if (cache.exists()) CatalogResult(ModelListJson.read(cache.readText()), true, "No internet, showing the saved list.")
            else throw IllegalStateException("Could not load the free CC0 list: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
