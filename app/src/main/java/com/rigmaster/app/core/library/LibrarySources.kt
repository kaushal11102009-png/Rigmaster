package com.rigmaster.app.core.library

/** The places models come from, each kept in its own section of the Library. */
object LibrarySources {
    val all: List<ModelSource> get() = listOf(Grab3dSource, MintSource, ToxSamSource)

    /** "any" means every source. */
    fun byKey(key: String): List<ModelSource> = if (key == "any") all else all.filter { it.key == key }
}
