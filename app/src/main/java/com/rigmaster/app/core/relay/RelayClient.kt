package com.rigmaster.app.core.relay

import android.content.Context
import com.rigmaster.app.core.library.Http
import org.json.JSONObject

/** The saved address and secret of the relay, and whether to answer requests. */
object RelaySettings {
    class Value(val base: String?, val token: String, val enabled: Boolean) {
        val ready get() = base != null && RelayUrls.tokenOk(token)
        val appBase get() = RelayUrls.app(base!!, token)
    }

    private fun prefs(c: Context) = c.getSharedPreferences("relay", Context.MODE_PRIVATE)

    fun load(c: Context): Value {
        val p = prefs(c)
        return Value(RelayUrls.normalize(p.getString("url", "") ?: ""), p.getString("token", "") ?: "", p.getBoolean("enabled", false))
    }

    fun rawUrl(c: Context) = prefs(c).getString("url", "") ?: ""

    fun save(c: Context, url: String, token: String, enabled: Boolean) {
        prefs(c).edit().putString("url", url.trim()).putString("token", token.trim()).putBoolean("enabled", enabled).apply()
    }

    /** 32 random letters and digits, made on the phone. */
    fun newToken(): String {
        val chars = "abcdefghijkmnpqrstuvwxyz23456789"
        val r = java.security.SecureRandom()
        return (1..32).map { chars[r.nextInt(chars.length)] }.joinToString("")
    }
}

/** Talks to the relay server. Every call can throw: the caller decides what a failure means. */
object RelayClient {
    fun ping(appBase: String): JSONObject = JSONObject(Http.postJson("$appBase/ping", "{}"))

    /** The AIs that have used the connector link: name, last time (ms) and how many times. */
    class Ai(val name: String, val lastSeen: Long, val connects: Int)

    fun clients(answer: JSONObject): List<Ai> {
        val a = answer.optJSONArray("clients") ?: return emptyList()
        return (0 until a.length()).map { a.getJSONObject(it) }
            .map { Ai(it.optString("name"), it.optLong("last_seen"), it.optInt("connects")) }
    }

    fun poll(appBase: String, version: String): JSONObject =
        JSONObject(Http.postJson("$appBase/poll", JSONObject().put("version", version).toString()))

    fun update(appBase: String, patch: JSONObject): JSONObject = JSONObject(Http.postJson("$appBase/update", patch.toString()))
}
