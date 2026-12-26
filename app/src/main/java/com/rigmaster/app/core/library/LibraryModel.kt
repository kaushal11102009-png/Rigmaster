package com.rigmaster.app.core.library

/** One downloadable model in a free model library. */
data class LibraryModel(
    val source: String,
    val id: String,
    val name: String,
    val summary: String,
    val category: String,
    val tags: List<String>,
    val lightweight: Boolean,
    val triangles: Long,
    val sizeBytes: Long,
    val thumbnailUrl: String?,
    val glbUrl: String,
    val rigged: Boolean,
    val license: String
)

/** A place models can come from. More sources can be added next to Grab3D. */
interface ModelSource {
    val name: String
    /** Short code a request from Claude can use, such as "grab3d". */
    val key: String
    suspend fun list(context: android.content.Context, refresh: Boolean): CatalogResult
}

data class CatalogResult(val models: List<LibraryModel>, val fromCache: Boolean, val note: String?)

object LibrarySearch {
    /** Case-insensitive search over name, tags, category and summary. Every word must match. */
    fun filter(
        all: List<LibraryModel>, query: String, lightweightOnly: Boolean, riggedOnly: Boolean, category: String?
    ): List<LibraryModel> {
        val words = query.lowercase().split(Regex("\\s+")).filter { it.isNotBlank() }
        return all.asSequence()
            .filter { !lightweightOnly || it.lightweight }
            .filter { !riggedOnly || it.rigged }
            .filter { category == null || it.category.equals(category, true) }
            .mapNotNull { m ->
                val name = m.name.lowercase()
                val tags = m.tags.joinToString(" ").lowercase()
                val rest = (m.category + " " + m.summary).lowercase()
                var score = 0
                for (w in words) {
                    score += when {
                        name == w -> 12
                        name.startsWith(w) -> 8
                        name.contains(w) -> 6
                        tags.contains(w) -> 4
                        rest.contains(w) -> 2
                        else -> return@mapNotNull null
                    }
                }
                m to score
            }
            .sortedWith(compareByDescending<Pair<LibraryModel, Int>> { it.second }.thenBy { it.first.name })
            .map { it.first }
            .toList()
    }
}

/** Where the saved copy of a model list is kept: our own simple format, the same for every source. */
object ModelListJson {
    fun write(models: List<LibraryModel>): String = org.json.JSONArray().also { a ->
        for (m in models) a.put(
            org.json.JSONObject().put("source", m.source).put("id", m.id).put("name", m.name).put("summary", m.summary)
                .put("category", m.category).put("tags", org.json.JSONArray(m.tags)).put("light", m.lightweight)
                .put("tris", m.triangles).put("size", m.sizeBytes).put("thumb", m.thumbnailUrl ?: org.json.JSONObject.NULL)
                .put("glb", m.glbUrl).put("rigged", m.rigged).put("license", m.license)
        )
    }.toString()

    fun read(text: String): List<LibraryModel> {
        val a = org.json.JSONArray(text)
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }.map { o ->
            LibraryModel(
                o.getString("source"), o.getString("id"), o.getString("name"), o.optString("summary"), o.optString("category"),
                o.optJSONArray("tags")?.let { t -> (0 until t.length()).map { t.getString(it) } } ?: emptyList(),
                o.optBoolean("light"), o.optLong("tris"), o.optLong("size"),
                if (o.isNull("thumb")) null else o.optString("thumb"), o.getString("glb"), o.optBoolean("rigged"), o.optString("license")
            )
        }
    }
}

/** Orders search results so the models most likely to rig well come first. */
object ModelRanking {
    fun candidates(all: List<LibraryModel>, query: String?, id: String?): List<LibraryModel> {
        if (id != null) return all.filter { it.id.equals(id, true) }
        val found = LibrarySearch.filter(all, query.orEmpty(), lightweightOnly = false, riggedOnly = false, category = null)
        // Stable sort: already rigged models last (they cannot be re-rigged), lightweight ones first.
        return found.sortedWith(compareBy<LibraryModel> { it.rigged }.thenBy { !it.lightweight })
    }
}
