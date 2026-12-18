package com.rigmaster.app.core.library

import org.json.JSONArray
import org.json.JSONObject

/**
 * Reads the Grab3D static API (models.json). The exact layout of "files" and "media" is read
 * by what each entry contains, so small layout differences do not break the list.
 */
object Grab3dParser {
    const val BASE = "https://grab3d.com"

    fun parse(json: String): List<LibraryModel> {
        val root = JSONTokenerSafe.parse(json)
        val array: JSONArray = when (root) {
            is JSONArray -> root
            is JSONObject -> root.optJSONArray("models") ?: root.optJSONArray("items") ?: root.optJSONArray("data")
                ?: throw IllegalArgumentException("models.json has no model list.")
            else -> throw IllegalArgumentException("models.json is not a list.")
        }
        val out = ArrayList<LibraryModel>(array.length())
        for (i in 0 until array.length()) {
            val o = array.optJSONObject(i) ?: continue
            parseOne(o)?.let { out.add(it) }
        }
        return out
    }

    fun parseOne(o: JSONObject): LibraryModel? {
        val slug = o.optString("slug").ifBlank { return null }
        val glb = pickGlb(slug, o) ?: return null
        val specs = o.optJSONObject("specs")
        val tier = o.optString("tier")
        return LibraryModel(
            source = "Grab3D",
            id = slug,
            name = text(o.opt("name")).ifBlank { slug.replace('-', ' ') },
            summary = text(o.opt("summary")),
            category = text(o.opt("categoryName")).ifBlank { text(o.opt("category")) },
            tags = strings(o.opt("tags")),
            lightweight = tier.contains("light", true) || glb.light,
            triangles = specs?.let { firstNumber(it, "triangles", "tris", "triangleCount", "faces") } ?: 0L,
            sizeBytes = glb.size,
            thumbnailUrl = thumbnail(o.opt("media")),
            glbUrl = glb.url,
            rigged = o.opt("rigged").let { it is JSONObject || (it is Boolean && it) },
            license = text(o.opt("license")).ifBlank { "CC0-1.0" }
        )
    }

    private class Glb(val url: String, val light: Boolean, val size: Long)

    /** Picks the lightweight GLB when there is one, otherwise the full GLB. */
    private fun pickGlb(slug: String, o: JSONObject): Glb? {
        val found = ArrayList<Glb>()
        fun add(e: Any?, key: String?) {
            when (e) {
                is JSONArray -> for (i in 0 until e.length()) add(e.opt(i), null)
                is JSONObject -> {
                    val url = firstString(e, "url", "href", "download", "downloadUrl", "path")
                    val file = firstString(e, "file", "filename", "name")
                    val format = firstString(e, "format", "type", "ext", "extension")
                    val ref = url ?: file
                    val isGlb = format.equals("glb", true) || (ref?.substringBefore('?')?.endsWith(".glb", true) == true) ||
                        (key.equals("glb", true))
                    if (isGlb && ref != null) {
                        val variant = firstString(e, "variant", "tier", "quality") ?: ""
                        found.add(Glb(resolve(slug, ref), variant.contains("light", true) || ref.contains("light", true),
                            firstNumber(e, "size", "bytes", "sizeBytes") ?: 0L))
                    } else {
                        // Nested layout such as {"glb": {...}} or {"glb": [...]}
                        val keys = e.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val v = e.opt(k)
                            if (v is JSONObject || v is JSONArray) add(v, k)
                            else if (k.equals("glb", true) && v is String) found.add(
                                Glb(resolve(slug, v), v.contains("light", true), 0L)
                            )
                        }
                    }
                }
                is String -> if (e.substringBefore('?').endsWith(".glb", true) || key.equals("glb", true))
                    found.add(Glb(resolve(slug, e), e.contains("light", true), 0L))
            }
        }
        add(o.opt("files"), null)
        return found.firstOrNull { it.light } ?: found.firstOrNull()
    }

    private fun resolve(slug: String, ref: String): String = when {
        ref.startsWith("http://") || ref.startsWith("https://") -> ref.replaceFirst("http://", "https://")
        ref.startsWith("//") -> "https:$ref"
        ref.startsWith("/") -> BASE + ref
        ref.contains('/') -> "$BASE/$ref"
        else -> "$BASE/dl/$slug/$ref"
    }

    private fun thumbnail(media: Any?): String? {
        val urls = ArrayList<Pair<String, String?>>()
        fun walk(e: Any?, key: String?) {
            when (e) {
                is JSONObject -> e.keys().forEach { walk(e.opt(it), it) }
                is JSONArray -> for (i in 0 until e.length()) walk(e.opt(i), key)
                is String -> if (Regex("\\.(webp|jpg|jpeg|png)(\\?.*)?$", RegexOption.IGNORE_CASE).containsMatchIn(e)) urls.add(e to key)
            }
        }
        walk(media, null)
        val best = urls.firstOrNull { it.second?.contains("thumb", true) == true } ?: urls.firstOrNull()
        return best?.first?.let { resolve("", it) }
    }

    private fun text(v: Any?): String = when (v) {
        is String -> v
        is JSONObject -> v.optString("en").ifBlank { v.keys().asSequence().firstNotNullOfOrNull { k -> v.optString(k).ifBlank { null } } ?: "" }
        else -> ""
    }

    private fun strings(v: Any?): List<String> = (v as? JSONArray)?.let { a ->
        (0 until a.length()).mapNotNull { a.optString(it).takeIf { s -> s.isNotBlank() } }
    } ?: emptyList()

    private fun firstString(o: JSONObject, vararg keys: String): String? =
        keys.firstNotNullOfOrNull { k -> (o.opt(k) as? String)?.takeIf { it.isNotBlank() } }

    private fun firstNumber(o: JSONObject, vararg keys: String): Long? =
        keys.firstNotNullOfOrNull { k -> (o.opt(k) as? Number)?.toLong() }
}

private object JSONTokenerSafe {
    fun parse(json: String): Any = org.json.JSONTokener(json).nextValue()
}
