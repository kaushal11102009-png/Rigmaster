package com.rigmaster.app.core.video

import android.content.Context
import com.rigmaster.app.core.animation.AnimClip
import com.rigmaster.app.core.animation.BodyClips
import com.rigmaster.app.core.animation.Skeleton
import com.rigmaster.app.core.rigging.Geometry
import com.rigmaster.app.core.rigging.Joint
import com.rigmaster.app.ui.screens.face.FaceClips

object VideoMaker {
    /** The clip names the app can make for any human rig. */
    fun bodyNames(): List<String> = BodyClips.names()

    fun render(
        context: Context, geometry: Geometry, joints: List<Joint>, previews: PreviewSet,
        spec: VideoSpec, progress: (Float) -> Unit, props: List<PreviewRenderer> = emptyList()
    ): VideoResult {
        val renderer = (if (spec.faceView) previews.face else previews.body) ?: error("The preview for this view was not built.")
        val height = geometry.hi[1] - geometry.lo[1]
        val body = BodyClips.build(joints, height).associateBy { it.name.lowercase() }
        val face = FaceClips.build(joints, FaceClips.headHeight(geometry.hi[1], joints)).associateBy { it.name.lowercase() }
        // Every clip is looked up now, so a wrong name fails before any frame is drawn.
        val chosen = spec.segments.map { s ->
            val b = s.body?.let { body[it.lowercase()] ?: error("This rig has no body animation called '$it'.") }
            val f = s.face?.let { face[it.lowercase()] ?: error("This rig has no face animation called '$it'.") }
            listOfNotNull(b, f)
        }
        val skeleton = Skeleton(joints)
        return VideoExporter.export(context, spec.width, spec.height, spec.fps, spec.seconds, { canvas, t ->
            val (index, local) = VideoTiming.segmentAt(t, spec.seconds, chosen.size)
            val clips: List<AnimClip> = chosen[index]
            skeleton.pose(clips, clips.map { local })
            canvas.drawColor(spec.background)
            val yaw = if (spec.turntable) t * VideoSpec.TURN_DEGREES_PER_SECOND else 0f
            renderer.draw(canvas, spec.width.toFloat(), spec.height.toFloat(), yaw, spec.faceView, geometry.lo[1], geometry.hi[1], joints, skeleton)
            for (p in props) p.draw(canvas, spec.width.toFloat(), spec.height.toFloat(), yaw, spec.faceView, geometry.lo[1], geometry.hi[1], joints, skeleton, shadowOn = false)
        }, progress)
    }
}
