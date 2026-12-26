package com.rigmaster.app.core.relay

import android.content.Context
import com.rigmaster.app.core.history.HistoryLog
import com.rigmaster.app.core.history.HistoryStore
import com.rigmaster.app.core.history.ModelNote
import com.rigmaster.app.core.history.OutputNote
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicBoolean

/** Progress (0..1) of the job being worked on, for the Jobs page. Both Claude's and the person's own jobs report here. */
object JobProgress {
    val current = MutableStateFlow<Pair<String, Float>?>(null)
}

/** Runs a video or rig request that the person made on this phone, the same way a request from Claude runs. */
object LocalJobs {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cancelFlag = AtomicBoolean(false)
    val running = MutableStateFlow<String?>(null)

    /** Returns the History id, or throws IllegalArgumentException with a sentence for the person when the request is wrong. */
    fun start(context: Context, kind: String, topic: String, params: JSONObject): String {
        check(running.value == null) { "Another job is still running on this phone." }
        val id = HistoryStore.newId("l-")
        val req = JobRequest.parse(JSONObject().put("id", id).put("kind", kind).put("topic", topic).put("params", params))
        val hid = id
        HistoryLog.start(hid, "you", kind, req.topic, req.summary)
        running.value = hid
        cancelFlag.set(false)
        JobProgress.current.value = hid to 0f
        val app = context.applicationContext
        scope.launch {
            val reporter = object : Reporter {
                override fun step(text: String) { HistoryLog.step(hid, text) }
                override fun progress(p: Float) { JobProgress.current.value = hid to p }
                override fun model(n: ModelNote) { HistoryLog.model(hid, n) }
                override fun output(o: OutputNote) { HistoryLog.output(hid, o) }
                override fun cancelled() = cancelFlag.get()
            }
            try {
                JobExecutor.run(app, req, reporter)
                HistoryLog.finish(hid, "done")
            } catch (e: JobCancelled) {
                HistoryLog.finish(hid, "cancelled")
            } catch (e: Exception) {
                HistoryLog.finish(hid, "failed", e.message ?: e.javaClass.simpleName)
            } catch (e: OutOfMemoryError) {
                HistoryLog.finish(hid, "failed", "The phone ran out of memory. Try a smaller model, 720p or a shorter video.")
            } finally {
                running.value = null
                JobProgress.current.value = null
            }
        }
        return hid
    }

    fun cancel() = cancelFlag.set(true)
}
