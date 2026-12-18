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
