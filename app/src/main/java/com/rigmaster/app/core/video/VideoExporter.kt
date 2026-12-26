package com.rigmaster.app.core.video

import android.content.ContentValues
import android.content.Context
import android.graphics.Canvas
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Where the finished video is and how to open it. */
class VideoResult(val uri: Uri?, val description: String, val bytes: Long)

/**
 * Records frames drawn on a Canvas into an H.264 .mp4 in the phone's Movies/RigMaster folder.
 * Frames are drawn one by one at exact times (frame / fps), so the video is smooth whatever the phone's
 * speed, and it needs no library: only MediaCodec and MediaMuxer that Android ships with.
 */
object VideoExporter {
    fun export(
        context: Context, width: Int, height: Int, fps: Int, seconds: Int,
        draw: (Canvas, Float) -> Unit, progress: (Float) -> Unit
    ): VideoResult {
        require(width % 2 == 0 && height % 2 == 0) { "Video size must be even." }
        val format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, (width.toLong() * height * 6).coerceIn(2_000_000L, 20_000_000L).toInt())
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val name = "RigMaster_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
        var uri: Uri? = null
        var file: File? = null
        val descriptor: android.os.ParcelFileDescriptor?
        val muxer: MediaMuxer
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/RigMaster")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            uri = context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("Could not create the video file.")
            descriptor = context.contentResolver.openFileDescriptor(uri, "w") ?: error("Could not open the video file.")
            muxer = MediaMuxer(descriptor.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        } else {
            val dir = File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES), "RigMaster").apply { mkdirs() }
            file = File(dir, name)
            descriptor = null
            muxer = MediaMuxer(file.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        var track = -1
        var muxerStarted = false
        var written = 0
        var failed = true
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val surface = codec.createInputSurface()
            codec.start()
            val info = MediaCodec.BufferInfo()

            fun drain(untilEnd: Boolean) {
                while (true) {
                    val index = codec.dequeueOutputBuffer(info, if (untilEnd) 10_000L else 0L)
                    when {
                        index == MediaCodec.INFO_TRY_AGAIN_LATER -> if (!untilEnd) return
                        index == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            track = muxer.addTrack(codec.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                        index >= 0 -> {
                            val data = codec.getOutputBuffer(index)
                            if (data != null && info.size > 0 && muxerStarted && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                                // The frames were drawn one after another, so their times are simply frame / fps.
                                info.presentationTimeUs = written * 1_000_000L / fps
                                written++
                                data.position(info.offset)
                                data.limit(info.offset + info.size)
                                muxer.writeSampleData(track, data, info)
                            }
                            val end = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                            codec.releaseOutputBuffer(index, false)
                            if (end) return
                        }
                    }
                }
            }

            var useHardware = true
            val total = fps * seconds
            for (frame in 0 until total) {
                // Hardware canvas is faster; a few phones refuse it for encoder surfaces, so fall back to the software one.
                val canvas = (if (useHardware) runCatching { surface.lockHardwareCanvas() }.getOrNull() else null)
                    ?: surface.lockCanvas(null).also { useHardware = false }
                try { draw(canvas, frame / fps.toFloat()) } finally { surface.unlockCanvasAndPost(canvas) }
                drain(false)
                progress((frame + 1f) / total)
            }
            codec.signalEndOfInputStream()
            drain(true)
            failed = false
        } finally {
            try { codec.stop() } catch (_: Exception) {}
            codec.release()
            try { if (muxerStarted) muxer.stop() } catch (_: Exception) { failed = true }
            muxer.release()
            descriptor?.close()
            if (uri != null) {
                if (failed) context.contentResolver.delete(uri, null, null)
                else context.contentResolver.update(uri, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            } else if (failed) file?.delete()
        }
        if (written == 0) error("The phone's video encoder produced no frames.")
        val size = file?.length() ?: context.contentResolver.openAssetFileDescriptor(uri!!, "r")?.use { it.length } ?: 0L
        return VideoResult(uri ?: Uri.fromFile(file), if (uri != null) "Movies/RigMaster/$name" else file!!.absolutePath, size)
    }
}
