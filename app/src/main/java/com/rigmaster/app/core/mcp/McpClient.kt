package com.rigmaster.app.core.mcp

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Plain HTTPS requests that also give back the status code and headers (the app's Http helper hides them). */
object Net {
    class Reply(val code: Int, val body: String, val headers: Map<String, String>)

    fun request(url: String, method: String = "GET", headers: Map<String, String> = emptyMap(), body: String? = null, timeoutMs: Int = 30000): Reply {
        require(url.startsWith("https://")) { "Only https links are allowed." }
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = timeoutMs; c.readTimeout = timeoutMs
            c.requestMethod = method; c.instanceFollowRedirects = true
            c.setRequestProperty("User-Agent", "OptimusX/0.1 (Android)")
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) { c.doOutput = true; c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) } }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            val h = c.headerFields.filterKeys { it != null }.mapKeys { it.key.lowercase() }.mapValues { it.value.joinToString(",") }
            return Reply(code, text, h)
        } finally { c.disconnect() }
    }
}

class McpTool(val name: String, val description: String, val properties: List<String> = emptyList(), val required: List<String> = emptyList())

/** A small client for a remote MCP server over HTTP (Streamable HTTP). */
class McpClient(private val url: String, private val token: String) {
    private var session: String? = null
    private var nextId = 1

    private fun post(payload: JSONObject): Net.Reply {
        val h = mutableMapOf(
            "Authorization" to "Bearer $token", "Content-Type" to "application/json",
            "Accept" to "application/json, text/event-stream", "MCP-Protocol-Version" to "2025-06-18"
        )
        session?.let { h["Mcp-Session-Id"] = it }
        return Net.request(url, "POST", h, payload.toString(), 60000)
    }

    /** The answer may be plain JSON or a small event stream; this picks the JSON message with our id. */
    private fun parse(r: Net.Reply, id: Int): JSONObject {
        if (r.code == 401 || r.code == 403) error("The server did not accept the sign-in (${r.code}). Sign in again.")
        if (r.code !in 200..299) error("The server answered ${r.code}: ${r.body.take(160)}")
        val candidates = if (r.headers["content-type"]?.contains("event-stream") == true)
            r.body.lines().filter { it.startsWith("data:") }.map { it.removePrefix("data:").trim() }
        else listOf(r.body)
        for (c in candidates.reversed()) {
            val o = runCatching { JSONObject(c) }.getOrNull() ?: continue
            if (o.optInt("id", -1) == id) {
                o.optJSONObject("error")?.let { error(it.optString("message", "The server returned an error.")) }
                return o.optJSONObject("result") ?: JSONObject()
            }
        }
        error("The server's answer could not be read.")
    }

    private fun rpc(method: String, params: JSONObject = JSONObject()): JSONObject {
        val id = nextId++
        val r = post(JSONObject().put("jsonrpc", "2.0").put("id", id).put("method", method).put("params", params))
        r.headers["mcp-session-id"]?.let { session = it }
        return parse(r, id)
    }

    fun initialize(): String {
        val res = rpc("initialize", JSONObject().put("protocolVersion", "2025-06-18").put("capabilities", JSONObject())
            .put("clientInfo", JSONObject().put("name", "Optimus X").put("version", "0.1")))
        runCatching { post(JSONObject().put("jsonrpc", "2.0").put("method", "notifications/initialized")) }
        return res.optJSONObject("serverInfo")?.optString("name").orEmpty()
    }

    fun tools(): List<McpTool> {
        val out = mutableListOf<McpTool>()
        var cursor: String? = null
        do {
            val res = rpc("tools/list", JSONObject().apply { cursor?.let { put("cursor", it) } })
            val a: JSONArray = res.optJSONArray("tools") ?: JSONArray()
            for (i in 0 until a.length()) {
                val t = a.getJSONObject(i); val sc = t.optJSONObject("inputSchema")
                val props = sc?.optJSONObject("properties")?.keys()?.asSequence()?.toList().orEmpty()
                val req = sc?.optJSONArray("required")?.let { r -> (0 until r.length()).map { r.getString(it) } }.orEmpty()
                out += McpTool(t.getString("name"), t.optString("description"), props, req)
            }
            cursor = res.optString("nextCursor").takeIf { it.isNotBlank() }
        } while (cursor != null && out.size < 300)
        return out
    }

    /** Runs one tool and returns all of its text answers joined. */
    fun call(name: String, args: JSONObject = JSONObject()): String {
        val res = rpc("tools/call", JSONObject().put("name", name).put("arguments", args))
        val c = res.optJSONArray("content") ?: JSONArray()
        return (0 until c.length()).mapNotNull { c.getJSONObject(it).optString("text").takeIf { t -> t.isNotBlank() } }.joinToString("\n")
    }
}
