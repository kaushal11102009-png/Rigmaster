package com.rigmaster.app.core.relay

import android.content.Context
import com.rigmaster.app.core.animation.BodyClips
import com.rigmaster.app.core.files.FileSaver
import com.rigmaster.app.core.history.ModelNote
import com.rigmaster.app.core.history.OutputNote
import com.rigmaster.app.core.library.LibraryDownloader
import com.rigmaster.app.core.library.LibraryModel
import com.rigmaster.app.core.library.LibrarySources
import com.rigmaster.app.core.library.ModelRanking
import com.rigmaster.app.core.pipeline.RigPipeline
import com.rigmaster.app.core.rigging.MouthInterior
import com.rigmaster.app.core.rigging.RigEngine
import com.rigmaster.app.core.rigging.RigInspector
import com.rigmaster.app.core.video.PreviewBuilder
import com.rigmaster.app.core.video.Segment
import com.rigmaster.app.core.video.VideoMaker
import com.rigmaster.app.core.video.VideoSpec
import com.rigmaster.app.core.video.VideoTiming
import com.rigmaster.app.ui.screens.face.FaceClips
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** Where a running request reports to: the History page and (through the runner) Claude. */
interface Reporter {
    fun step(text: String)
    fun progress(p: Float)
    fun model(n: ModelNote)
    fun output(o: OutputNote)
    fun cancelled(): Boolean
}

class JobCancelled : RuntimeException("Cancelled by Claude.")

/**
 * Does one request from Claude start to finish: find the model, download it, rig it, check the rig,
 * and (for a video) record the animation. Nothing is reported as done unless the rig check passed
 * and the video file was really written.
 */
object JobExecutor {
    suspend fun run(context: Context, req: JobRequest, r: Reporter): JSONObject {
        val mouthBefore = MouthInterior.enabled
        MouthInterior.enabled = true
        try {
            return work(context, req, r)
        } finally {
            MouthInterior.enabled = mouthBefore
        }
    }

    private fun checkCancel(r: Reporter) { if (r.cancelled()) throw JobCancelled() }

    private suspend fun work(context: Context, req: JobRequest, r: Reporter): JSONObject {
        r.step("Looking for the model")
        val candidates = resolve(context, req)
        r.step("Found ${candidates.size} possible model(s): " + candidates.joinToString { it.name })
        r.progress(0.05f)

        val problems = ArrayList<String>()
        var chosen: LibraryModel? = null
        var prepared: com.rigmaster.app.core.pipeline.Prepared? = null
        var glb: ByteArray? = null
        var info: com.rigmaster.app.core.rigging.RigInfo? = null
        for ((i, m) in candidates.withIndex()) {
            checkCancel(r)
            r.step("Trying model ${i + 1} of ${candidates.size}: ${m.name} (${m.source})")
            val base = ModelNote(m.name, m.source, m.id, m.glbUrl, m.license, downloaded = false, rigged = false)
            r.model(base)
            try {
                val file = withContext(Dispatchers.IO) { LibraryDownloader.download(context, m) { } }
                r.model(base.copy(downloaded = true))
                r.step("Downloaded ${file.length() / 1024} KB")
                r.progress(0.15f)
                checkCancel(r)
                val bytes = withContext(Dispatchers.IO) { file.readBytes() }
                val p = withContext(Dispatchers.Default) { RigPipeline.prepare(bytes, req.modelType) }
                r.step("Skeleton fitted: ${p.joints.size} joints" + if (p.warnings.isNotEmpty()) " (warnings: ${p.warnings.joinToString("; ")})" else "")
                r.progress(0.25f)
                checkCancel(r)
                val (file2, rigInfo) = withContext(Dispatchers.Default) {
                    val height = p.geometry.hi[1] - p.geometry.lo[1]
                    val clips = (if (p.joints.any { it.face }) FaceClips.build(p.joints, FaceClips.headHeight(p.geometry.hi[1], p.joints)) else emptyList()) +
                        (if (BodyClips.available(p.joints)) BodyClips.build(p.joints, height) else emptyList())
                    val out = RigEngine.export(p.geometry, p.joints, clips)
                    out to RigInspector.inspect(out)
                }
                require(rigInfo.healthy) { "The rig check failed: ${rigInfo.summary()}" }
                r.step("Rig check passed: ${rigInfo.summary()}")
                r.model(base.copy(downloaded = true, rigged = true, note = rigInfo.summary()))
                chosen = m; prepared = p; glb = file2; info = rigInfo
                break
            } catch (e: JobCancelled) {
                throw e
            } catch (e: Exception) {
                problems += "${m.name}: ${e.message ?: e.javaClass.simpleName}"
                r.step("${m.name} could not be used: ${e.message ?: e.javaClass.simpleName}")
                r.model(base.copy(note = "Not used: ${e.message ?: e.javaClass.simpleName}"))
            } catch (e: OutOfMemoryError) {
                problems += "${m.name}: not enough memory"
                r.step("${m.name} could not be used: not enough memory")
                r.model(base.copy(note = "Not used: not enough memory"))
            }
        }
        val model = chosen ?: throw IllegalStateException("No model could be rigged. " + problems.joinToString(" | "))
        val rig = prepared!!
        val rigFile = glb!!
        val rigInfo = info!!
        val warnings = ArrayList(rig.warnings)
        val result = JSONObject()
            .put("model", JSONObject().put("name", model.name).put("source", model.source).put("id", model.id).put("license", model.license).put("url", model.glbUrl))
            .put("rig", JSONObject().put("joints", rig.joints.size).put("check", rigInfo.summary()))
        if (problems.isNotEmpty()) warnings += "Skipped before this model: " + problems.joinToString(" | ")

        if (req.saveGlb) {
            val saved = FileSaver.saveGlb(context, model.name.replace(' ', '_') + "_Rigged.glb", rigFile)
            r.output(saved)
            r.step("Saved the rigged GLB: ${saved.where}")
            result.put("rigged_glb", JSONObject().put("where", saved.where).put("bytes", saved.bytes))
        }
        if (req.kind == "rig") {
            result.put("warnings", JSONArray(warnings))
            r.progress(1f)
            return result
        }

        // ---- video ----
        checkCancel(r)
        val height = rig.geometry.hi[1] - rig.geometry.lo[1]
        val faceNames = FaceClips.build(rig.joints, FaceClips.headHeight(rig.geometry.hi[1], rig.joints)).map { it.name }
        var face = req.face
        if (face != null) {
            if (faceNames.isEmpty()) { warnings += "This rig has no face bones, so the face animation was skipped."; face = null }
            else face = VideoTiming.match(face, faceNames)
                ?: throw IllegalArgumentException("Unknown face animation '${req.face}'. Available: ${faceNames.joinToString()}.")
        }
        var turntable = req.turntable
        val segments: List<Segment>
        if (BodyClips.available(rig.joints)) {
            segments = req.animations.map { Segment(it, face) }
        } else {
            segments = listOf(Segment(null, null))
            turntable = true
            warnings += "This rig has no body animations (only human rigs do), so the video is a turntable of the still model."
        }
        val (w, h) = VideoSpec.size(req.vertical, req.hd)
        val spec = VideoSpec(w, h, req.seconds, req.background, req.faceView, segments, turntable)
        r.step("Building the preview")
        r.progress(0.3f)
        val previews = withContext(Dispatchers.Default) {
            PreviewBuilder.build(rig.geometry, rig.joints, withBody = !req.faceView, withFace = req.faceView)
        }
        checkCancel(r)
        r.step("Recording ${req.seconds} s video (${w}x$h)")
        val video = withContext(Dispatchers.Default) {
            VideoMaker.render(context, rig.geometry, rig.joints, previews, spec) { p ->
                if (r.cancelled()) throw JobCancelled()
                r.progress(0.35f + 0.65f * p)
            }
        }
        val out = OutputNote("video", video.description, video.uri?.toString(), video.bytes)
        r.output(out)
        r.step("Video saved: ${video.description}")
        result.put(
            "video", JSONObject().put("where", video.description).put("bytes", video.bytes).put("width", w).put("height", h)
                .put("seconds", req.seconds).put("fps", spec.fps)
                .put("animations", JSONArray(if (BodyClips.available(rig.joints)) req.animations else emptyList<String>()))
                .put("face_animation", face ?: JSONObject.NULL).put("background", req.backgroundName)
                .put("turntable", turntable).put("face_close_up", req.faceView)
        )
        result.put("warnings", JSONArray(warnings))
        r.progress(1f)
        return result
    }

    private suspend fun resolve(context: Context, req: JobRequest): List<LibraryModel> {
        req.modelUrl?.let { url ->
            return listOf(
                LibraryModel(
                    "Link", Integer.toHexString(url.hashCode()), url.substringBefore('?').substringAfterLast('/').removeSuffix(".glb").ifBlank { "model" },
                    "Direct link", "", emptyList(), false, 0L, 0L, null, url, false, "Unknown (from a link)"
                )
            )
        }
        val sources = LibrarySources.byKey(req.modelSource)
        val all = ArrayList<LibraryModel>()
        val problems = ArrayList<String>()
        for (s in sources) {
            try {
                all += withContext(Dispatchers.IO) { s.list(context, false).models }
            } catch (e: Exception) {
                problems += "${s.name}: ${e.message ?: e.javaClass.simpleName}"
            }
        }
        if (all.isEmpty()) throw IllegalStateException("Could not load the model lists. " + problems.joinToString(" | "))
        val found = ModelRanking.candidates(all, req.modelQuery, req.modelId).take(3)
        if (found.isEmpty()) throw IllegalStateException("No model matches '${req.modelId ?: req.modelQuery}' in ${sources.joinToString { it.name }}.")
        return found
    }
}
