package com.rigmaster.app.core.library

import android.content.Context
import java.io.File

/** Mint free 3D models (CC0). The list is about 4 MB, so it is saved on the phone and refreshed once a day. */
object MintSource : ModelSource {
    override val name = "Mint CC0"
    override val key = "mint"
    private const val MAX_AGE_MS = 24L * 60 * 60 * 1000

    private fun cacheFile(c: Context) = File(c.filesDir, "library/mint-models.json")

    override suspend fun list(context: Context, refresh: Boolean): CatalogResult {
        val cache = cacheFile(context)
        val fresh = cache.exists() && System.currentTimeMillis() - cache.lastModified() < MAX_AGE_MS
        if (fresh && !refresh) runCatching { return CatalogResult(ModelListJson.read(cache.readText()), true, null) }
        return try {
            val models = MintParser.parse(Http.getText(MintParser.CATALOG))
            require(models.isNotEmpty()) { "The list was empty." }
            cache.parentFile?.mkdirs()
            cache.writeText(ModelListJson.write(models))
            CatalogResult(models, false, null)
        } catch (e: Exception) {
            if (cache.exists()) CatalogResult(ModelListJson.read(cache.readText()), true, "No internet, showing the saved list.")
            else throw IllegalStateException("Could not load the Mint list: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}
