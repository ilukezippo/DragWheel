package io.github.ilukezippo.dragwheel

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.effect.ScaleAndRotateTransformation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Video and music tools, done by Android's own media encoders (Media3 Transformer): MP4 (H.264 + AAC) and M4A. */
@androidx.annotation.OptIn(UnstableApi::class)
object MediaTools {

    fun uriOf(s: Src): Uri = when (s) {
        is Src.OnDisk -> Uri.fromFile(s.file)
        is Src.Shared -> s.uri
    }

    /** Length in milliseconds, and the picture size of a video (0 × 0 for music). */
    data class Info(val durationMs: Long, val width: Int, val height: Int, val rotation: Int)

    fun info(ctx: Context, s: Src): Info {
        val r = MediaMetadataRetriever()
        try {
            when (s) {
                is Src.OnDisk -> r.setDataSource(s.file.path)
                is Src.Shared -> r.setDataSource(ctx, s.uri)
            }
            fun num(k: Int) = r.extractMetadata(k)?.toLongOrNull() ?: 0L
            return Info(
                num(MediaMetadataRetriever.METADATA_KEY_DURATION),
                num(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt(),
                num(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt(),
                num(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION).toInt(),
            )
        } finally {
            r.release()
        }
    }

    /** What to do to the file. */
    data class Edit(
        val startMs: Long? = null,
        val endMs: Long? = null,
        val height: Int? = null,               // smaller picture (e.g. 720 for 720p)
        val bitrate: Int? = null,              // video bits per second
        val rotate: Float = 0f,                // degrees, clockwise
        val flipH: Boolean = false,
        val flipV: Boolean = false,
        val removeAudio: Boolean = false,
        val audioOnly: Boolean = false,        // keep only the sound (M4A)
    )

    /** Make the new file (in the cache), then save it next to the original or over it. */
    suspend fun run(ctx: Context, s: Src, edit: Edit, label: String, progress: (Float) -> Unit): Done {
        val ext = if (edit.audioOnly || s.kind == Kind.AUDIO) "m4a" else "mp4"
        val mime = if (ext == "m4a") "audio/mp4" else "video/mp4"
        val tmp = File(ctx.cacheDir, "media-${System.nanoTime()}.$ext")
        try {
            export(ctx, s, edit, tmp, progress)
            val name = if (s.ext == ext) "${s.baseName} ($label).$ext" else "${s.baseName}.$ext"
            val o = Storage.write(ctx, s, name, mime) { out -> tmp.inputStream().use { it.copyTo(out) } }
            val note = if (s.size > 0) "${humanSize(s.size)} → ${humanSize(o.file?.length() ?: tmp.length())}" else null
            return Done(listOf(o), note)
        } finally {
            tmp.delete()
        }
    }

    private suspend fun export(ctx: Context, s: Src, e: Edit, out: File, progress: (Float) -> Unit) {
        val item = MediaItem.Builder().setUri(uriOf(s)).apply {
            if (e.startMs != null || e.endMs != null) setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder().apply {
                    e.startMs?.let { setStartPositionMs(it) }
                    e.endMs?.let { setEndPositionMs(it) }
                }.build()
            )
        }.build()

        val video = mutableListOf<Effect>()
        if (e.rotate != 0f || e.flipH || e.flipV) video += ScaleAndRotateTransformation.Builder()
            .setRotationDegrees(-e.rotate)            // Media3 turns anticlockwise
            .setScale(if (e.flipH) -1f else 1f, if (e.flipV) -1f else 1f)
            .build()
        e.height?.let { video += Presentation.createForHeight(it) }

        val edited = EditedMediaItem.Builder(item)
            .setRemoveAudio(e.removeAudio)
            .setRemoveVideo(e.audioOnly || s.kind == Kind.AUDIO)
            .setEffects(Effects(emptyList<AudioProcessor>(), video))
            .build()

        withContext(Dispatchers.Main) {                // Transformer works on a thread with a Looper
            val tb = Transformer.Builder(ctx).setAudioMimeType(MimeTypes.AUDIO_AAC)
            if (!(e.audioOnly || s.kind == Kind.AUDIO)) tb.setVideoMimeType(MimeTypes.VIDEO_H264)
            e.bitrate?.let { b ->
                tb.setEncoderFactory(
                    DefaultEncoderFactory.Builder(ctx)
                        .setRequestedVideoEncoderSettings(VideoEncoderSettings.Builder().setBitrate(b).build())
                        .build()
                )
            }
            suspendCancellableCoroutine { cont ->
                val transformer = tb.addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (cont.isActive) cont.resume(Unit)
                    }
                    override fun onError(composition: Composition, exportResult: ExportResult, exception: ExportException) {
                        if (cont.isActive) cont.resumeWithException(Exception(readable(exception)))
                    }
                }).build()
                transformer.start(edited, out.path)
                val holder = ProgressHolder()
                val ticker = kotlinx.coroutines.MainScope().launch {
                    while (cont.isActive) {
                        if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) progress(holder.progress / 100f)
                        delay(250)
                    }
                }
                cont.invokeOnCancellation { transformer.cancel(); ticker.cancel() }
            }
        }
    }

    private fun readable(e: ExportException): String = when (e.errorCode) {
        ExportException.ERROR_CODE_DECODER_INIT_FAILED, ExportException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED ->
            "This phone can't read this video's format"
        ExportException.ERROR_CODE_ENCODER_INIT_FAILED, ExportException.ERROR_CODE_ENCODING_FORMAT_UNSUPPORTED ->
            "This phone can't make a video of that size"
        ExportException.ERROR_CODE_IO_FILE_NOT_FOUND -> "The file isn't there any more"
        else -> e.message ?: "Couldn't make the video (${e.errorCodeName})"
    }

    /** Compression presets: picture height and bitrate. */
    val COMPRESS = listOf(
        Triple("1080p (good)", 1080, 6_000_000),
        Triple("720p (smaller)", 720, 2_500_000),
        Triple("480p (smallest)", 480, 1_000_000),
    )
}
