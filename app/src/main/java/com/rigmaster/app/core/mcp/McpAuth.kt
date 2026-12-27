package com.rigmaster.app.core.mcp

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.rigmaster.app.core.ai.SecureKeys
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Signs the app in to a remote MCP server with the standard browser sign-in (OAuth with PKCE), the same way
 * Claude's Connectors page does. The sign-in happens on the service's own page; the app never sees a password.
 */
object McpAuth {
    const val REDIRECT = "optimusx://oauth"

    /** A public page that tells servers who this app is (client ID metadata document); served by the Cloudflare relay. */
    const val CLIENT_DOC = "https://rigmaster-relay.kaushal11102009.workers.dev/oauth/client.json"
    private const val PREFS = "mcp_pending"

    /** What the screen shows after the browser sends the person back. */
    var result by mutableStateOf<String?>(null)

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun b64(b: ByteArray) = Base64.encodeToString(b, Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
    private fun random(n: Int) = b64(ByteArray(n).also { SecureRandom().nextBytes(it) })
    private fun key(server: String) = "mcp:" + Uri.parse(server).host

    private fun json(url: String): JSONObject? = runCatching {
        val r = Net.request(url, headers = mapOf("Accept" to "application/json"))
        if (r.code in 200..299) JSONObject(r.body) else null
    }.getOrNull()

    private fun wellKnown(url: String, name: String): List<String> {
        val u = Uri.parse(url); val base = "${u.scheme}://${u.authority}"
        val path = (u.path ?: "").trimEnd('/')
        return listOfNotNull(if (path.isNotEmpty()) "$base/.well-known/$name$path" else null, "$base/.well-known/$name")
    }

    /** Finds the sign-in endpoints, registers this app, and returns the address to open in the browser. */
    fun begin(context: Context, server: String): String {
        val resource = wellKnown(server, "oauth-protected-resource").firstNotNullOfOrNull { json(it) }
        val issuer = resource?.optJSONArray("authorization_servers")?.optString(0)?.takeIf { it.isNotBlank() }
            ?: Uri.parse(server).let { "${it.scheme}://${it.authority}" }
        val meta = (wellKnown(issuer, "oauth-authorization-server") + wellKnown(issuer, "openid-configuration")).firstNotNullOfOrNull { json(it) }
            ?: error("This server does not publish its sign-in details ($issuer).")
        val authEndpoint = meta.optString("authorization_endpoint").ifBlank { error("The server has no sign-in page address.") }
        val tokenEndpoint = meta.optString("token_endpoint").ifBlank { error("The server has no token address.") }
        // Servers that read the app's public page need no registration; others get the app registered automatically.
        val reg = meta.optString("registration_endpoint")
        val clientId = if (meta.optBoolean("client_id_metadata_document_supported") || reg.isBlank()) CLIENT_DOC else {
            val r = Net.request(
                reg, "POST", mapOf("Content-Type" to "application/json", "Accept" to "application/json"),
                JSONObject().put("client_name", "Optimus X").put("redirect_uris", JSONArray().put(REDIRECT))
                    .put("grant_types", JSONArray().put("authorization_code").put("refresh_token")).put("response_types", JSONArray().put("code"))
                    .put("token_endpoint_auth_method", "none").toString()
            )
            if (r.code !in 200..299) error("The server refused to register this app (${r.code}): ${r.body.take(160)}")
            JSONObject(r.body).getString("client_id")
        }
        val verifier = random(48); val state = random(16)
        val challenge = b64(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val scopes = meta.optJSONArray("scopes_supported")?.let { a -> (0 until a.length()).map { a.getString(it) } }.orEmpty()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(
            "pending", JSONObject().put("server", server).put("client", clientId).put("token", tokenEndpoint).put("verifier", verifier).put("state", state).toString()
        ).apply()
        return authEndpoint + (if (authEndpoint.contains("?")) "&" else "?") + "response_type=code&client_id=${enc(clientId)}&redirect_uri=${enc(REDIRECT)}" +
            "&code_challenge=${enc(challenge)}&code_challenge_method=S256&state=${enc(state)}&resource=${enc(server)}" +
            (if (scopes.isNotEmpty()) "&scope=${enc(scopes.joinToString(" "))}" else "")
    }

    /** Called when the browser sends the person back to the app. Returns the server address that is now signed in. */
    fun finish(context: Context, data: Uri): String {
        val p = JSONObject(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("pending", null) ?: error("No sign-in was waiting."))
        data.getQueryParameter("error")?.let { error("The sign-in was not allowed: $it") }
        check(data.getQueryParameter("state") == p.getString("state")) { "The sign-in answer did not match. Try again." }
        val code = data.getQueryParameter("code") ?: error("The server sent no sign-in code.")
        val r = Net.request(
            p.getString("token"), "POST", mapOf("Content-Type" to "application/x-www-form-urlencoded", "Accept" to "application/json"),
            "grant_type=authorization_code&code=${enc(code)}&redirect_uri=${enc(REDIRECT)}&client_id=${enc(p.getString("client"))}" +
                "&code_verifier=${enc(p.getString("verifier"))}&resource=${enc(p.getString("server"))}"
        )
        if (r.code !in 200..299) error("The server did not give a token (${r.code}): ${r.body.take(160)}")
        val t = JSONObject(r.body)
        val saved = JSONObject().put("access", t.getString("access_token")).put("refresh", t.optString("refresh_token"))
            .put("expires", System.currentTimeMillis() + t.optLong("expires_in", 3600) * 1000).put("client", p.getString("client")).put("token_endpoint", p.getString("token"))
        SecureKeys.save(context, key(p.getString("server")), saved.toString())
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("pending").apply()
        return p.getString("server")
    }

    fun signedIn(context: Context, server: String) = SecureKeys.has(context, key(server))

    fun signOut(context: Context, server: String) { SecureKeys.delete(context, key(server)) }

    /** A valid access token, refreshed when it is about to run out. */
    fun token(context: Context, server: String): String {
        val s = JSONObject(SecureKeys.get(context, key(server)) ?: error("Not signed in."))
        if (System.currentTimeMillis() < s.getLong("expires") - 60000) return s.getString("access")
        val refresh = s.optString("refresh").ifBlank { error("The sign-in ran out. Sign in again.") }
        val r = Net.request(
            s.getString("token_endpoint"), "POST", mapOf("Content-Type" to "application/x-www-form-urlencoded", "Accept" to "application/json"),
            "grant_type=refresh_token&refresh_token=${enc(refresh)}&client_id=${enc(s.getString("client"))}"
        )
        if (r.code !in 200..299) error("The sign-in ran out. Sign in again.")
        val t = JSONObject(r.body)
        s.put("access", t.getString("access_token")).put("expires", System.currentTimeMillis() + t.optLong("expires_in", 3600) * 1000)
        t.optString("refresh_token").takeIf { it.isNotBlank() }?.let { s.put("refresh", it) }
        SecureKeys.save(context, key(server), s.toString())
        return s.getString("access")
    }
}
