package com.rigmaster.app.core.ai

/** An outside service the app can use with the person's own key. Keys are entered on the phone, never built into the app. */
class AiProvider(
    val id: String,
    val label: String,
    val purpose: String,
    /** A read-only address that answers 200 for a good key and 401/403 for a bad one. */
    val testUrl: String,
    val headerName: String,
    val headerPrefix: String
) {
    fun headers(key: String): Map<String, String> = mapOf(headerName to headerPrefix + key.trim())
}

object AiProviders {
    val all = listOf(
        AiProvider("elevenlabs", "ElevenLabs", "Voice for videos (text to speech)", "https://api.elevenlabs.io/v1/models", "xi-api-key", ""),
        AiProvider("tripo", "Tripo AI", "Makes a 3D model when no library has one", "https://api.tripo3d.ai/v2/openapi/user/balance", "Authorization", "Bearer "),
        AiProvider("mistral", "Mistral", "Plans videos and writes scripts", "https://api.mistral.ai/v1/models", "Authorization", "Bearer "),
        AiProvider("groq", "Groq", "Fast free-tier AI for planning", "https://api.groq.com/openai/v1/models", "Authorization", "Bearer ")
    )

    fun byId(id: String) = all.firstOrNull { it.id == id }

    /** Only the end of a key is ever shown on screen. */
    fun mask(key: String): String = "••••••••" + key.takeLast(4.coerceAtMost(key.length / 3))
}
