package com.rigmaster.app.core.ai

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** A voice the person saved by its ElevenLabs id. */
class SavedVoice(val id: String, val name: String)

/** Saved voices and the default one, plus the text-to-speech call. Only the key stored on this phone is used. */
object VoiceStore {
    private const val PREFS = "voices"

    private fun p(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun saved(c: Context): List<SavedVoice> = runCatching {
        val a = JSONArray(p(c).getString("list", "[]"))
        (0 until a.length()).map { SavedVoice(a.getJSONObject(it).getString("id"), a.getJSONObject(it).optString("name")) }
    }.getOrDefault(emptyList())

    fun save(c: Context, id: String, name: String) {
        val rest = saved(c).filter { it.id != id }
        val a = JSONArray()
        (listOf(SavedVoice(id, name)) + rest).forEach { a.put(JSONObject().put("id", it.id).put("name", it.name)) }
        p(c).edit().putString("list", a.toString()).apply()
    }

    fun remove(c: Context, id: String) {
        val a = JSONArray()
        saved(c).filter { it.id != id }.forEach { a.put(JSONObject().put("id", it.id).put("name", it.name)) }
        p(c).edit().putString("list", a.toString()).apply()
        if (defaultId(c) == id) p(c).edit().remove("default").apply()
    }

    fun defaultId(c: Context): String? = p(c).getString("default", null)
    fun setDefault(c: Context, id: String) { p(c).edit().putString("default", id).apply() }

    /** Voice ids are letters and digits only. */
    fun validId(id: String) = id.length in 10..40 && id.all { it.isLetterOrDigit() }

    /** Reads one voice by id (works for library voices too). Needs the key's Voices: Read right. */
    fun lookup(key: String, id: String): SavedVoice {
        require(validId(id)) { "A voice id has only letters and digits." }
        val o = JSONObject(com.rigmaster.app.core.library.Http.getText("https://api.elevenlabs.io/v1/voices/$id", mapOf("xi-api-key" to key)))
        return SavedVoice(o.getString("voice_id"), o.optString("name", id))
    }

    /** Makes speech from [text] and writes an mp3 to [target]. Costs characters from the person's ElevenLabs credits. */
    fun speak(key: String, voiceId: String, text: String, target: File) {
        require(validId(voiceId)) { "A voice id has only letters and digits." }
        val c = URL("https://api.elevenlabs.io/v1/text-to-speech/$voiceId?output_format=mp3_44100_128").openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 20000; c.readTimeout = 60000
            c.requestMethod = "POST"; c.doOutput = true
            c.setRequestProperty("xi-api-key", key.trim())
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(JSONObject().put("text", text).put("model_id", "eleven_multilingual_v2").put("language_code", "hi").toString().toByteArray()) }
            val code = c.responseCode
            if (code !in 200..299) {
                val msg = c.errorStream?.bufferedReader()?.use { it.readText() }.orEmpty()
                error(if (code == 401) "The key cannot make speech: turn Text to Speech: Access on for this key." else "ElevenLabs answered $code: ${msg.take(160)}")
            }
            target.parentFile?.mkdirs()
            c.inputStream.use { i -> target.outputStream().use { o -> i.copyTo(o) } }
            check(target.length() > 1000) { "The audio file came back empty." }
        } finally { c.disconnect() }
    }

    /** I (capital i) and l (small L) look the same in many fonts, so every mix of them is a possible id. */
    fun variants(id: String): List<String> {
        val spots = id.indices.filter { id[it] == 'I' || id[it] == 'l' }.take(6)
        if (spots.isEmpty()) return listOf(id)
        return (0 until (1 shl spots.size)).map { m ->
            val c = id.toCharArray()
            spots.forEachIndexed { i, pos -> c[pos] = if ((m shr i) and 1 == 1) 'I' else 'l' }
            String(c)
        }.distinct().sortedBy { if (it == id) 0 else 1 }
    }

    /**
     * Finds the real voice without needing the Voices: Read right: the voice id is tried with a one-word
     * test line (about 2 credits). Returns the id that works, or null when none does.
     */
    fun verifyBySpeaking(key: String, id: String, scratch: File): String? {
        var last: Exception? = null
        for (v in variants(id)) {
            try { speak(key, v, "हाँ", scratch); scratch.delete(); return v } catch (e: Exception) {
                last = e
                if (e.message?.contains("Text to Speech") == true) throw e
            }
        }
        scratch.delete()
        return null
    }
}
