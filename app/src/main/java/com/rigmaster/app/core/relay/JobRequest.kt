package com.rigmaster.app.core.relay

import com.rigmaster.app.core.animation.BodyClips
import com.rigmaster.app.core.model.ModelType
import org.json.JSONArray
import org.json.JSONObject

/** Addresses of the relay (the small server Claude's connector talks to). Pure text handling, so it is tested. */
object RelayUrls {
    const val MIN_TOKEN = 24

    /** Only the server's own address: https, no path, no trailing slash. Null when it is not usable. */
    fun normalize(raw: String): String? {
        var s = raw.trim()
        if (s.isEmpty()) return null
        if (!s.contains("://")) s = "https://$s"
        if (!s.startsWith("https://", ignoreCase = true)) return null
        val host = s.substring(8).substringBefore('/').substringBefore('?')
        if (host.isBlank() || !host.contains('.') || host.any { it.isWhitespace() }) return null
        return "https://" + host.lowercase()
    }

    fun tokenOk(token: String) = token.length >= MIN_TOKEN && token.all { it.isLetterOrDigit() || it == '-' || it == '_' }

    /** The address to paste into Claude when adding the custom connector. */
    fun connector(base: String, token: String) = "$base/mcp/$token"

    /** Splits a pasted connector link (https://host/mcp/SECRET) into server address and secret. Null if it is not one. */
    fun fromLink(raw: String): Pair<String, String>? {
        val s = raw.trim()
        val base = normalize(s) ?: return null
        val token = s.substringAfter("/mcp/", "").substringBefore('/').substringBefore('?').trim()
        return if (tokenOk(token)) base to token else null
    }

    /** "just now", "5 min ago", "3 h ago", "2 days ago". */
    fun ago(thenMs: Long, nowMs: Long): String {
        val m = (nowMs - thenMs).coerceAtLeast(0) / 60000
        return when {
            m < 1 -> "just now"
            m < 60 -> "$m min ago"
            m < 60 * 24 -> "${m / 60} h ago"
            else -> "${m / (60 * 24)} days ago"
        }
    }

    fun app(base: String, token: String) = "$base/app/$token"
}

/** A request from Claude, checked. A bad request is refused with a sentence Claude can act on. */
class JobRequest(
    val id: String,
    val kind: String,
    val topic: String,
    val modelQuery: String?,
    val modelSource: String,
    val modelId: String?,
    val modelUrl: String?,
    val modelType: ModelType,
    val animations: List<String>,
    val animationsGiven: Boolean,
    val face: String?,
    val seconds: Int,
    val vertical: Boolean,
    val hd: Boolean,
    val background: Int,
    val backgroundName: String,
    val faceView: Boolean,
    val turntable: Boolean,
    val saveGlb: Boolean,
    /** Something the character holds in its right hand, searched in the libraries (for example "mango"). */
    val propQuery: String? = null
) {
    /** One line for the History page. */
    val summary: String
        get() = buildString {
            append(if (kind == "video") "Video" else "Rig only")
            append(" • model: ").append(modelUrl ?: modelId ?: modelQuery)
            if (modelSource != "any") append(" (").append(modelSource).append(")")
            if (kind == "video") {
                append(" • ").append(animations.joinToString(" + "))
                face?.let { append(" • face: ").append(it) }
                append(" • ").append(seconds).append(" s • ").append(if (vertical) "vertical" else "wide").append(if (hd) " 1080p" else " 720p")
                append(" • background ").append(backgroundName)
                if (faceView) append(" • face close-up")
                if (turntable) append(" • turntable")
                propQuery?.let { append(" • holds: ").append(it) }
            }
        }

    companion object {
        val SOURCES = listOf("any", "grab3d", "mint", "toxsam", "mine")

        fun parse(job: JSONObject): JobRequest {
            val id = job.optString("id").ifBlank { throw IllegalArgumentException("The request has no id.") }
            val kind = job.optString("kind")
            require(kind == "video" || kind == "rig") { "Unknown request type '$kind'." }
            val p = job.optJSONObject("params") ?: JSONObject()

            fun text(key: String) = p.optString(key, "").trim().takeIf { it.isNotEmpty() && it != "null" }
            val query = text("model_query")
            val mid = text("model_id")
            val url = text("model_url")
            require(query != null || mid != null || url != null) { "Say which model to use: model_query, model_id or model_url." }
            if (url != null) require(url.startsWith("https://") && url.substringBefore('?').endsWith(".glb", ignoreCase = true)) {
                "model_url must be a direct https link to a .glb file."
            }
            val source = (text("model_source") ?: "any").lowercase()
            require(source in SOURCES) { "model_source must be one of ${SOURCES.joinToString()}." }

            val typeName = (text("model_type") ?: "human").uppercase()
            val type = ModelType.values().firstOrNull { it.name == typeName }
                ?: throw IllegalArgumentException("model_type must be one of ${ModelType.values().joinToString { it.name.lowercase() }}.")

            val names = BodyClips.names()
            val given = p.opt("animations")
            val list = when (given) {
                is JSONArray -> (0 until given.length()).map { given.optString(it) }
                is String -> given.split(',')
                else -> emptyList()
            }.map { it.trim() }.filter { it.isNotEmpty() }
            val animations = if (list.isEmpty()) listOf("Idle") else list.map { n ->
                names.firstOrNull { it.equals(n, ignoreCase = true) }
                    ?: throw IllegalArgumentException("Unknown animation '$n'. Available: ${names.joinToString()}.")
            }
            require(animations.size <= 8) { "At most 8 animations in one video." }

            val seconds = p.optInt("seconds", 10)
            require(seconds in 3..60) { "seconds must be 3 to 60." }
            val orientation = (text("orientation") ?: "vertical").lowercase()
            require(orientation == "vertical" || orientation == "wide") { "orientation must be vertical or wide." }
            val resolution = (text("resolution") ?: "720p").lowercase()
            require(resolution == "720p" || resolution == "1080p") { "resolution must be 720p or 1080p." }
            val view = (text("view") ?: "full").lowercase()
            require(view == "full" || view == "face") { "view must be full or face." }
            val camera = (text("camera") ?: "fixed").lowercase()
            require(camera == "fixed" || camera == "turntable") { "camera must be fixed or turntable." }
            val bgName = (text("background") ?: "white").lowercase()
            val bg = colour(bgName) ?: throw IllegalArgumentException("background must be white, green, black or a colour like #1A2B3C.")

            val topic = text("topic") ?: job.optString("topic").trim().ifBlank { null }
                ?: (query ?: mid ?: "model")
            return JobRequest(
                id, kind, topic.take(200), query, source, mid, url, type, animations, list.isNotEmpty(),
                text("face_animation"), seconds, orientation == "vertical", resolution == "1080p", bg, bgName,
                view == "face", camera == "turntable", p.optBoolean("save_rigged_glb", kind == "rig"), text("prop_query")
            )
        }

        /** White, chroma green (for cutting out in an editor), black, or #RRGGBB. */
        fun colour(name: String): Int? = when (name) {
            "white" -> 0xFFFFFFFF.toInt()
            "green" -> 0xFF00B140.toInt()
            "black" -> 0xFF000000.toInt()
            else -> if (Regex("#[0-9a-fA-F]{6}").matches(name)) (0xFF000000L or name.substring(1).toLong(16)).toInt() else null
        }
    }
}
