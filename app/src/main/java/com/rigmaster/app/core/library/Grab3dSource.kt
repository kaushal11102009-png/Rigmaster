package com.rigmaster.app.core.library

import android.content.Context
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Grab3D (CC0 models). The list is cached on the phone and refreshed once a day. */
object Grab3dSource : ModelSource {
    override val name = "Grab3D"
    override val key = "grab3d"
    private const val LIST_URL = "${Grab3dParser.BASE}/api/v1/models.json"
    private const val MAX_AGE_MS = 24L * 60 * 60 * 1000

    private fun cacheFile(c: Context) = File(c.filesDir, "library/grab3d-models.json")

    override suspend fun list(context: Context, refresh: Boolean): CatalogResult {
        val cache = cacheFile(context)
        val fresh = cache.exists() && System.currentTimeMillis() - cache.lastModified() < MAX_AGE_MS
        if (fresh && !refresh) {
            runCatching { return CatalogResult(Grab3dParser.parse(cache.readText()), true, null) }
        }
        return try {
            val text = Http.getText(LIST_URL)
            val models = Grab3dParser.parse(text)
            require(models.isNotEmpty()) { "The list was empty." }
            cache.parentFile?.mkdirs()
            cache.writeText(text)
            CatalogResult(models, false, null)
        } catch (e: Exception) {
            if (cache.exists()) {
                val models = Grab3dParser.parse(cache.readText())
                CatalogResult(models, true, "No internet, showing the saved list.")
            } else throw IllegalStateException("Could not load Grab3D: ${e.message ?: e.javaClass.simpleName}")
        }
    }
}

object Http {
    private fun open(url: String): HttpURLConnection {
        require(url.startsWith("https://")) { "Only https links are allowed." }
        return (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 30000
            setRequestProperty("User-Agent", "OptimusX/0.1 (Android)")
        }
    }

    /** Same, with extra request headers (an API key). The key is never put in an error message. */
    fun getText(url: String, headers: Map<String, String>): String {
        val c = open(url)
        try {
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            val code = c.responseCode
            if (code == 401 || code == 403) error("The service rejected this key ($code).")
            if (code !in 200..299) error("Server answered $code.")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    fun getText(url: String): String {
        val c = open(url)
        try {
            if (c.responseCode !in 200..299) error("Server answered ${c.responseCode}.")
            return c.inputStream.bufferedReader().use { it.readText() }
        } finally { c.disconnect() }
    }

    /** Sends [body] as JSON and returns the answer text. Fails with the server's own message on an error status. */
    fun postJson(url: String, body: String, timeoutMs: Int = 20000): String {
        val c = open(url)
        try {
            c.connectTimeout = timeoutMs
            c.readTimeout = timeoutMs
            c.requestMethod = "POST"
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val ok = c.responseCode in 200..299
            val text = (if (ok) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (!ok) error("Server answered ${c.responseCode}: ${text.take(200)}")
            return text
        } finally { c.disconnect() }
    }

    fun getBytes(url: String, limit: Long): ByteArray {
        val c = open(url)
        try {
            if (c.responseCode !in 200..299) error("Server answered ${c.responseCode}.")
            require(c.contentLengthLong <= limit) { "The file is larger than ${limit / 1024 / 1024} MB." }
            return c.inputStream.use { it.readBytes() }
        } finally { c.disconnect() }
    }

    /** Downloads to [target] and reports progress 0..1 (or -1 when the size is unknown). */
    fun download(url: String, target: File, limit: Long, progress: (Float) -> Unit) {
        val c = open(url)
        try {
            if (c.responseCode !in 200..299) error("Server answered ${c.responseCode}.")
            val total = c.contentLengthLong
            require(total <= limit) { "The file is larger than ${limit / 1024 / 1024} MB." }
            val part = File(target.parentFile, target.name + ".part")
            part.parentFile?.mkdirs()
            var done = 0L
            c.inputStream.use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        require(done <= limit) { "The file is larger than ${limit / 1024 / 1024} MB." }
                        progress(if (total > 0) done.toFloat() / total else -1f)
                    }
                }
            }
            if (total > 0) require(done == total) { "Download was cut off." }
            if (!part.renameTo(target)) { part.copyTo(target, true); part.delete() }
        } finally { c.disconnect() }
    }
}

/** Downloads a library model into the app's private folder and checks it really is a GLB. */
object LibraryDownloader {
    private const val LIMIT = 100L * 1024 * 1024

    fun fileFor(context: Context, m: LibraryModel) = File(context.filesDir, "library/${m.source}-${m.id.replace(Regex("[^A-Za-z0-9._-]"), "_")}.glb")

    fun download(context: Context, m: LibraryModel, progress: (Float) -> Unit): File {
        if (m.source == MyModels.SOURCE) {
            val own = File(context.filesDir, "library/${m.id}")
            check(own.exists() && isGlb(own)) { "Your uploaded model is missing. Open it again on the Home page." }
            return own
        }
        val target = fileFor(context, m)
        if (target.exists() && isGlb(target)) { record(context, m, target); return target }
        target.delete()
        Http.download(m.glbUrl, target, LIMIT, progress)
        if (!isGlb(target)) { target.delete(); error("The downloaded file is not a valid GLB.") }
        record(context, m, target)
        return target
    }

    private fun record(context: Context, m: LibraryModel, f: File) = runCatching {
        DownloadIndex.record(context.filesDir, DownloadedModel(m.source, m.id, m.name, f.name, f.length(), m.triangles, m.thumbnailUrl, System.currentTimeMillis()))
    }

    fun isGlb(f: File): Boolean = f.length() > 20 && f.inputStream().use { s ->
        val h = ByteArray(4); s.read(h) == 4 && String(h, Charsets.US_ASCII) == "glTF"
    }
}
