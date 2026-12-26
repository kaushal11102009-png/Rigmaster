package com.rigmaster.app.core.video

/** One stretch of the video: which body clip and (optionally) which face clip play in it. */
class Segment(val body: String?, val face: String?)

/** Everything that decides how the video looks. Sizes must be even (H.264). */
class VideoSpec(
    val width: Int,
    val height: Int,
    val seconds: Int,
    val background: Int,
    val faceView: Boolean,
    val segments: List<Segment>,
    /** Slowly turns the model around while the clips play. */
    val turntable: Boolean,
    val fps: Int = 30
) {
    init {
        require(width > 0 && height > 0 && width % 2 == 0 && height % 2 == 0) { "Video size must be even." }
        require(seconds in 1..MAX_SECONDS) { "Video length must be 1 to $MAX_SECONDS seconds." }
        require(segments.isNotEmpty()) { "Pick at least one animation segment." }
    }

    companion object {
        const val MAX_SECONDS = 60
        const val TURN_DEGREES_PER_SECOND = 30f

        /** (width, height) for a format and a resolution name, both even. */
        fun size(vertical: Boolean, hd: Boolean): Pair<Int, Int> {
            val short = if (hd) 1080 else 720
            val long = if (hd) 1920 else 1280
            return if (vertical) short to long else long to short
        }
    }
}

/** Small pure helpers, kept apart from the Android code so they are unit tested. */
object VideoTiming {
    /** Finds the name ignoring letter case; null when there is no such clip. */
    fun match(name: String, names: Collection<String>): String? = names.firstOrNull { it.equals(name.trim(), ignoreCase = true) }

    /**
     * Which segment plays at second [t], and how far into its own clip it is.
     * The segments share the video length equally.
     */
    fun segmentAt(t: Float, seconds: Int, count: Int): Pair<Int, Float> {
        val length = seconds.toFloat() / count
        val index = (t / length).toInt().coerceIn(0, count - 1)
        return index to (t - index * length)
    }
}
