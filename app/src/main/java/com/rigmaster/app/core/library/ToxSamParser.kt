package com.rigmaster.app.core.library

import org.json.JSONArray
import org.json.JSONObject

/**
 * Reads the ToxSam "open-source-3D-assets" registry: data/projects.json lists the collections (each with its licence)
 * and data/assets/<id>.json lists the models, every one a direct GLB link on raw.githubusercontent.com.
 */
object ToxSamParser {
    const val BASE = "https://raw.githubusercontent.com/ToxSam/open-source-3D-assets/main/data"

    /**
     * Collections whose every GLB link was checked against the models repository. The registry also lists
     * seven more collections (and most of "lunar-year") whose files are no longer in that repository,
     * so they are left out instead of showing models that cannot be downloaded.
     */
    val VERIFIED = setOf(
        "pm-abm", "pm-aero-system", "pm-avatar-garden", "pm-avatar-show", "pm-ca-world",
        "pm-christmas", "pm-chromatic-chaos", "pm-cryptoavatars-retro-booth", "pm-crystal-crossroads", "pm-momuspark"
    )

    class Project(val id: String, val name: String, val license: String, val file: String)

    fun projects(json: String, verified: Set<String> = VERIFIED): List<Project> {
        val a = JSONArray(json)
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.mapNotNull { o ->
            if (!o.optBoolean("is_public", true)) return@mapNotNull null
            val id = o.optString("id").ifBlank { return@mapNotNull null }
            if (id !in verified) return@mapNotNull null
            val file = o.optString("asset_data_file").ifBlank { return@mapNotNull null }
            // The file name comes from a remote list: only plain relative names under data/ are followed.
            if (file.startsWith("/") || file.contains("..") || file.contains("://")) return@mapNotNull null
            Project(id, o.optString("name", id), o.optString("license", "").ifBlank { "unknown" }, file)
        }
    }

    fun assets(project: Project, json: String): List<LibraryModel> {
        val a = JSONArray(json)
        val out = ArrayList<LibraryModel>(a.length())
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            parseOne(project, o)?.let { out.add(it) }
        }
        return out
    }

    fun parseOne(project: Project, o: JSONObject): LibraryModel? {
        if (!o.optBoolean("is_public", true) || o.optBoolean("is_draft", false)) return null
        if (!o.optString("format").equals("GLB", true)) return null
        val url = o.optString("model_file_url").replaceFirst("http://", "https://")
        if (!url.startsWith("https://") || !url.substringBefore('?').endsWith(".glb", true)) return null
        val id = o.optString("id").ifBlank { return null }
        val meta = o.optJSONObject("metadata")
        val traits = LinkedHashMap<String, String>()
        meta?.optJSONArray("attributes")?.let { at ->
            for (i in 0 until at.length()) {
                val t = at.optJSONObject(i) ?: continue
                val k = t.optString("trait_type"); val v = t.opt("value")?.toString().orEmpty()
                if (k.isNotBlank() && v.isNotBlank() && v != "null") traits[k] = v
            }
        }
        val size = meta?.optLong("file_size", 0L) ?: 0L
        val name = o.optString("name").ifBlank { id }.replace('_', ' ').trim()
        val thumb = o.optString("thumbnail_url").replaceFirst("http://", "https://").takeIf { it.startsWith("https://") }
        val description = o.optString("description").takeIf { it.isNotBlank() && !it.startsWith("3D model from") }
        return LibraryModel(
            source = "ToxSam",
            id = id,
            name = name,
            summary = description ?: listOfNotNull(project.name, traits["Type"] ?: traits["Category"]).joinToString(" • "),
            category = traits["Category"] ?: project.name,
            tags = (traits.values + project.name).distinct(),
            lightweight = size in 1..3_000_000L,
            triangles = 0L,
            sizeBytes = size,
            thumbnailUrl = thumb,
            glbUrl = url,
            rigged = false,
            license = project.license
        )
    }
}
