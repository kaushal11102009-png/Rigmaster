package com.rigmaster.app.core.library

import org.json.JSONArray

/** Reads the Mint free CC0 catalog (one JSON array, one object per model). */
object MintParser {
    const val CATALOG = "https://raw.githubusercontent.com/mintdotgg/free-3d-models/main/catalog.json"
    private const val SITE = "https://mint.gg"

    /** Makes a link absolute and https; returns null when there is nothing usable. */
    fun absolute(url: String?): String? {
        val u = url?.trim().orEmpty()
        if (u.isEmpty() || u == "null") return null
        return when {
            u.startsWith("https://") -> u
            u.startsWith("http://") -> "https://" + u.removePrefix("http://")
            u.startsWith("//") -> "https:$u"
            u.startsWith("/") -> SITE + u
            else -> "https://$u"
        }
    }

    fun parse(text: String): List<LibraryModel> {
        val a = JSONArray(text)
        val out = ArrayList<LibraryModel>(a.length())
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            val slug = o.optString("slug").trim()
            val glb = absolute(o.optString("glbUrl")) ?: continue
            if (slug.isEmpty()) continue
            val tris = o.optLong("triangles")
            val category = o.optString("categoryName").ifBlank { o.optString("category") }
            val style = o.optString("style")
            out += LibraryModel(
                source = "Mint",
                id = slug,
                name = o.optString("name").ifBlank { slug.replace('-', ' ') },
                summary = o.optString("description").replace(Regex("\\s+"), " ").trim().take(160),
                category = category,
                tags = listOf(style, o.optString("category")).filter { it.isNotBlank() },
                lightweight = tris in 1..30000,
                triangles = tris,
                sizeBytes = o.optLong("glbBytes"),
                thumbnailUrl = absolute(o.optString("imageUrl")) ?: absolute(o.optString("image")),
                glbUrl = glb,
                rigged = false,
                license = "CC0"
            )
        }
        return out
    }
}
