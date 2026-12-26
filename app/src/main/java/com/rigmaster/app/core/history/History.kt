package com.rigmaster.app.core.history

import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A model that was downloaded and/or rigged for one piece of work. */
data class ModelNote(
    val name: String,
    val source: String,
    val id: String,
    val url: String,
    val license: String,
    val downloaded: Boolean,
    val rigged: Boolean,
    val note: String = ""
) {
    fun toJson() = JSONObject().put("name", name).put("source", source).put("id", id).put("url", url)
        .put("license", license).put("downloaded", downloaded).put("rigged", rigged).put("note", note)

    companion object {
        fun fromJson(o: JSONObject) = ModelNote(
            o.optString("name"), o.optString("source"), o.optString("id"), o.optString("url"), o.optString("license"),
            o.optBoolean("downloaded"), o.optBoolean("rigged"), o.optString("note")
        )
    }
}

/** A file the app made. [uri] opens it (for videos), [where] is the readable place. */
data class OutputNote(val type: String, val where: String, val uri: String?, val bytes: Long) {
    fun toJson() = JSONObject().put("type", type).put("where", where).put("uri", uri ?: JSONObject.NULL).put("bytes", bytes)

    companion object {
        fun fromJson(o: JSONObject) = OutputNote(o.optString("type"), o.optString("where"), if (o.isNull("uri")) null else o.optString("uri"), o.optLong("bytes"))
    }
}

data class StepNote(val time: Long, val text: String)

/**
 * One line of the History page: a request from Claude or something done by hand.
 * [origin] is "claude" or "you"; [kind] is "video", "rig" or "download".
 */
data class HistoryEntry(
    val id: String,
    val createdAt: Long,
    val finishedAt: Long,
    val origin: String,
    val kind: String,
    val topic: String,
    val status: String,
    val request: String,
    val models: List<ModelNote>,
    val steps: List<StepNote>,
    val outputs: List<OutputNote>,
    val error: String?
) {
    val finished get() = status == "done" || status == "failed" || status == "cancelled"

    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("createdAt", createdAt).put("finishedAt", finishedAt).put("origin", origin).put("kind", kind)
        .put("topic", topic).put("status", status).put("request", request)
        .put("models", JSONArray().also { a -> models.forEach { a.put(it.toJson()) } })
        .put("steps", JSONArray().also { a -> steps.forEach { a.put(JSONObject().put("time", it.time).put("text", it.text)) } })
        .put("outputs", JSONArray().also { a -> outputs.forEach { a.put(it.toJson()) } })
        .put("error", error ?: JSONObject.NULL)

    companion object {
        fun fromJson(o: JSONObject): HistoryEntry {
            fun <T> list(key: String, f: (JSONObject) -> T): List<T> {
                val a = o.optJSONArray(key) ?: return emptyList()
                return (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(f) }
            }
            return HistoryEntry(
                o.getString("id"), o.optLong("createdAt"), o.optLong("finishedAt"), o.optString("origin", "you"), o.optString("kind"),
                o.optString("topic"), o.optString("status"), o.optString("request"),
                list("models") { ModelNote.fromJson(it) },
                list("steps") { StepNote(it.optLong("time"), it.optString("text")) },
                list("outputs") { OutputNote.fromJson(it) },
                if (o.isNull("error")) null else o.optString("error")
            )
        }

        fun parseAll(text: String): List<HistoryEntry> {
            val a = JSONArray(text)
            return (0 until a.length()).mapNotNull { i -> runCatching { fromJson(a.getJSONObject(i)) }.getOrNull() }
        }
    }
}

/** The saved history, newest first. Kept in a file in the app's private folder and capped so it never grows without end. */
object HistoryStore {
    const val LIMIT = 300
    private val lock = Any()
    private var file: File? = null
    val entries = MutableStateFlow<List<HistoryEntry>>(emptyList())

    fun init(target: File) = synchronized(lock) {
        if (file == target) return@synchronized // already loaded in this process (the screen may be recreated)
        file = target
        entries.value = runCatching { if (target.exists()) HistoryEntry.parseAll(target.readText()) else emptyList() }.getOrDefault(emptyList())
            // A job that was running when the app was closed can never finish: say so instead of showing it as running.
            .map { if (it.finished) it else it.copy(status = "failed", error = it.error ?: "The app was closed before this finished.", finishedAt = System.currentTimeMillis()) }
        save()
    }

    /** Adds the entry, or replaces the one with the same id. */
    fun put(entry: HistoryEntry) = synchronized(lock) {
        val now = entries.value
        val list = if (now.any { it.id == entry.id }) now.map { if (it.id == entry.id) entry else it } else listOf(entry) + now
        entries.value = list.sortedByDescending { it.createdAt }.take(LIMIT)
        save()
    }

    fun get(id: String): HistoryEntry? = entries.value.firstOrNull { it.id == id }

    fun update(id: String, change: (HistoryEntry) -> HistoryEntry) = synchronized(lock) {
        val cur = get(id) ?: return@synchronized
        put(change(cur))
    }

    fun clear() = synchronized(lock) {
        entries.value = emptyList()
        save()
    }

    private fun save() {
        val target = file ?: return
        try {
            val tmp = File(target.parentFile, target.name + ".tmp")
            tmp.writeText(JSONArray().also { a -> entries.value.forEach { a.put(it.toJson()) } }.toString())
            if (!tmp.renameTo(target)) { target.writeText(tmp.readText()); tmp.delete() }
        } catch (_: Exception) {
            // History is a convenience: a full disk must never stop the real work.
        }
    }

    fun newId(prefix: String) = prefix + java.lang.Long.toString(System.currentTimeMillis(), 36) + (1000 + (Math.random() * 9000).toInt())
}

/** Small helpers so callers read like a story. */
object HistoryLog {
    fun start(id: String, origin: String, kind: String, topic: String, request: String): HistoryEntry {
        val now = System.currentTimeMillis()
        val e = HistoryEntry(id, now, 0L, origin, kind, topic, "running", request, emptyList(), listOf(StepNote(now, "Started")), emptyList(), null)
        HistoryStore.put(e)
        return e
    }

    fun step(id: String, text: String) = HistoryStore.update(id) { it.copy(steps = it.steps + StepNote(System.currentTimeMillis(), text)) }

    fun model(id: String, note: ModelNote) = HistoryStore.update(id) { e ->
        // The same model reported again (downloaded, then rigged) is one line, not two.
        val same = e.models.indexOfFirst { it.source == note.source && it.id == note.id }
        e.copy(models = if (same < 0) e.models + note else e.models.mapIndexed { i, m ->
            if (i == same) note.copy(downloaded = m.downloaded || note.downloaded, rigged = m.rigged || note.rigged, note = note.note.ifBlank { m.note }) else m
        })
    }

    fun output(id: String, out: OutputNote) = HistoryStore.update(id) { it.copy(outputs = it.outputs + out) }

    fun finish(id: String, status: String, error: String? = null) = HistoryStore.update(id) {
        it.copy(status = status, error = error, finishedAt = System.currentTimeMillis(),
            steps = it.steps + StepNote(System.currentTimeMillis(), if (status == "done") "Finished" else if (status == "cancelled") "Cancelled" else "Failed: ${error ?: "unknown error"}"))
    }
}
