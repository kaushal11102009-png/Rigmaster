package com.rigmaster.app.core.relay

import android.content.Context
import com.rigmaster.app.core.history.HistoryLog
import com.rigmaster.app.core.history.HistoryStore
import com.rigmaster.app.core.history.ModelNote
import com.rigmaster.app.core.history.OutputNote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.coroutineContext

/**
 * Asks the relay every few seconds whether Claude has sent a request, and does it one at a time.
 * It runs while the app is alive; if the phone closes the app, requests simply wait on the relay.
 */
object JobRunner {
    class State(val phase: String, val message: String, val lastContact: Long, val jobId: String?)

    val state = MutableStateFlow(State("off", "Not connected yet.", 0L, null))
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var started = false

    fun start(context: Context) {
        if (started) return
        started = true
        val app = context.applicationContext
        scope.launch { loop(app) }
    }

    private fun version(app: Context) = runCatching { app.packageManager.getPackageInfo(app.packageName, 0).versionName }.getOrNull() ?: "?"

    private suspend fun loop(app: Context) {
        while (coroutineContext.isActive) {
            val s = RelaySettings.load(app)
            if (!s.enabled || !s.ready) {
                state.value = State("off", if (!s.enabled) "Requests from Claude are switched off." else "Enter the server address and the secret first.", 0L, null)
                delay(2000)
                continue
            }
            try {
                val answer = RelayClient.poll(s.appBase, version(app))
                state.value = State("ok", "Connected. Waiting for requests from Claude.", System.currentTimeMillis(), null)
                val job = answer.optJSONObject("job")
                if (job != null) {
                    process(app, s.appBase, job)
                    continue
                }
                runCatching { FileReceiver.receiveAll(app, s.appBase) }
                    .onFailure { state.value = State("error", "A file from Claude could not be saved: ${it.message ?: it.javaClass.simpleName}", state.value.lastContact, null) }
                delay(8000)
            } catch (e: Exception) {
                state.value = State("error", "Cannot reach the relay: ${e.message ?: e.javaClass.simpleName}", state.value.lastContact, null)
                delay(20_000)
            }
        }
    }

    private suspend fun process(app: Context, appBase: String, job: JSONObject) {
        val id = job.optString("id")
        val hid = "c-$id"
        HistoryLog.start(hid, job.optString("ai").ifBlank { "Claude" }, job.optString("kind"), job.optString("topic").ifBlank { "(no topic)" }, job.optJSONObject("params")?.toString()?.take(400).orEmpty())
        state.value = State("busy", "Working on a request from Claude: ${job.optString("topic")}", System.currentTimeMillis(), id)
        val cancelFlag = java.util.concurrent.atomic.AtomicBoolean(false)
        var lastProgressSent = 0L

        fun send(patch: JSONObject): Boolean = try {
            val answer = RelayClient.update(appBase, patch.put("id", id))
            if (answer.optBoolean("cancel")) cancelFlag.set(true)
            true
        } catch (e: Exception) { false }

        fun modelsJson(): JSONArray = JSONArray().also { a -> HistoryStore.get(hid)?.models?.forEach { a.put(it.toJson()) } }

        val reporter = object : Reporter {
            override fun step(text: String) {
                HistoryLog.step(hid, text)
                send(JSONObject().put("status", "running").put("step", text).put("models", modelsJson()))
            }
            override fun progress(p: Float) {
                val now = System.currentTimeMillis()
                if (now - lastProgressSent < 3000 && p < 1f) return
                lastProgressSent = now
                JobProgress.current.value = hid to p
                send(JSONObject().put("status", "running").put("progress", p.toDouble()))
            }
            override fun model(n: ModelNote) = HistoryLog.model(hid, n)
            override fun output(o: OutputNote) = HistoryLog.output(hid, o)
            override fun cancelled() = cancelFlag.get()
        }

        suspend fun sendFinal(patch: JSONObject) {
            repeat(4) { attempt ->
                if (send(JSONObject(patch.toString()))) return
                if (attempt < 3) delay(2500)
            }
            HistoryLog.step(hid, "Could not tell Claude the result (no connection to the relay).")
        }

        try {
            val req = JobRequest.parse(job)
            HistoryStore.update(hid) { it.copy(request = req.summary, topic = req.topic) }
            send(JSONObject().put("status", "running").put("step", "Started on the phone").put("progress", 0.0))
            val result = JobExecutor.run(app, req, reporter)
            HistoryLog.finish(hid, "done")
            sendFinal(JSONObject().put("status", "done").put("progress", 1.0).put("models", modelsJson()).put("result", result))
        } catch (e: JobCancelled) {
            HistoryLog.finish(hid, "cancelled")
            sendFinal(JSONObject().put("status", "cancelled").put("models", modelsJson()))
        } catch (e: IllegalArgumentException) {
            fail(hid, e.message ?: "Invalid request.", ::modelsJson) { sendFinal(it) }
        } catch (e: Exception) {
            fail(hid, e.message ?: e.javaClass.simpleName, ::modelsJson) { sendFinal(it) }
        } catch (e: OutOfMemoryError) {
            fail(hid, "The phone ran out of memory for this model or video size. Try a smaller model, 720p or a shorter video.", ::modelsJson) { sendFinal(it) }
        }
        JobProgress.current.value = null
        state.value = State("ok", "Connected. Waiting for requests from Claude.", System.currentTimeMillis(), null)
    }

    private suspend fun fail(hid: String, message: String, models: () -> JSONArray, send: suspend (JSONObject) -> Unit) {
        HistoryLog.finish(hid, "failed", message)
        send(JSONObject().put("status", "failed").put("error", message).put("models", models()))
    }
}
