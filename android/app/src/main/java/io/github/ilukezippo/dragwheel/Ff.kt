package io.github.ilukezippo.dragwheel

import android.content.Context
import com.arthenica.ffmpegkit.FFmpegKit
import com.arthenica.ffmpegkit.FFmpegKitConfig
import com.arthenica.ffmpegkit.ReturnCode
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * FFmpeg on the phone (FFmpegKit, LGPL build): the formats Android can't make itself, the same way the Windows
 * app makes them — MKV, MOV, AVI, WEBM, GIF, MP3, WAV, FLAC, OGG, OPUS, BMP, TIFF…
 */
object Ff {

    /** How FFmpeg reads the file: a path, or Android's "saf:" handle for a shared file. */
    fun input(ctx: Context, s: Src): String = when (s) {
        is Src.OnDisk -> q(s.file.path)
        is Src.Shared -> FFmpegKitConfig.getSafParameterForRead(ctx, s.uri)
    }

    fun q(path: String) = "\"" + path.replace("\"", "\\\"") + "\""

    /** FFmpeg is built for 64-bit ARM phones; elsewhere (an x86 emulator, a Chromebook) it can't load. */
    val ready: Boolean by lazy { runCatching { FFmpegKitConfig.getFFmpegVersion(); true }.getOrDefault(false) }

    fun check() { if (!ready) throw Exception("Video and sound converting isn't available on this phone") }

    /** Run one FFmpeg command; progress from its clock against the length of the file (0 = unknown). */
    suspend fun run(args: String, durationMs: Long, progress: (Float) -> Unit) {
        check()
        val log = StringBuilder()
        suspendCancellableCoroutine { cont ->
            val session = FFmpegKit.executeAsync(
                "-hide_banner -y $args",
                { s ->
                    if (ReturnCode.isSuccess(s.returnCode)) cont.resume(Unit)
                    else if (ReturnCode.isCancel(s.returnCode)) cont.cancel()
                    else cont.resumeWithException(Exception(reason(log.toString())))
                },
                { l -> synchronized(log) { log.append(l.message); if (log.length > 20000) log.delete(0, log.length - 10000) } },
                { st -> if (durationMs > 0) progress((st.time / durationMs).toFloat().coerceIn(0f, 0.99f)) },
            )
            cont.invokeOnCancellation { FFmpegKit.cancel(session.sessionId) }
        }
    }

    /** The useful part of FFmpeg's error, in plain words where we know it. */
    private fun reason(log: String): String {
        val lines = log.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val err = lines.lastOrNull { it.contains("Error", true) || it.contains("Invalid", true) || it.contains("not supported", true) }
        return when {
            err == null -> "FFmpeg couldn't make this file"
            err.contains("does not contain any stream", true) || err.contains("matches no streams", true) ->
                "This file has no sound (or no picture) to take"
            err.contains("Unknown encoder", true) -> "This format isn't available on Android"
            else -> err.take(300)
        }
    }

    // ------------------------------------------------------------------ formats

    /** A format FFmpeg makes: what it's called, its extension, MIME type and the FFmpeg options for it. */
    data class Format(val label: String, val ext: String, val mime: String, val args: String)

    /** Video formats. Copying the picture & sound when the container takes them (fast); otherwise re-encoding. */
    val VIDEO = listOf(
        Format("MKV", "mkv", "video/x-matroska", "-c copy -map 0"),
        Format("MOV", "mov", "video/quicktime", "-c:v copy -c:a aac -b:a 192k -movflags +faststart"),
        Format("WEBM", "webm", "video/webm",
            "-c:v libvpx-vp9 -deadline realtime -cpu-used 8 -row-mt 1 -b:v 0 -crf 34 -c:a libopus -b:a 128k"),
        Format("AVI", "avi", "video/x-msvideo", "-c:v mpeg4 -q:v 4 -c:a libmp3lame -q:a 3"),
        Format("3GP", "3gp", "video/3gpp", "-c:v copy -c:a aac -ac 1 -b:a 96k"),
        Format("GIF", "gif", "image/gif",
            "-an -filter_complex \"fps=12,scale='min(480,iw)':-2:flags=lanczos,split[a][b];[a]palettegen=stats_mode=diff[p];[b][p]paletteuse=dither=bayer\""),
    )

    /** Sound formats (from music, or the sound of a video). */
    val AUDIO = listOf(
        Format("MP3", "mp3", "audio/mpeg", "-vn -c:a libmp3lame -q:a 2"),
        Format("M4A", "m4a", "audio/mp4", "-vn -c:a aac -b:a 192k"),
        Format("WAV", "wav", "audio/wav", "-vn -c:a pcm_s16le"),
        Format("FLAC", "flac", "audio/flac", "-vn -c:a flac"),
        Format("OGG", "ogg", "audio/ogg", "-vn -c:a libvorbis -q:a 5"),
        Format("OPUS", "opus", "audio/opus", "-vn -c:a libopus -b:a 128k"),
    )

    /** Picture formats Android can't write itself. */
    val IMAGE = listOf(
        Format("BMP", "bmp", "image/bmp", "-frames:v 1 -c:v bmp"),
        Format("TIFF", "tiff", "image/tiff", "-frames:v 1 -c:v tiff -compression_algo deflate"),
        Format("ICO", "ico", "image/x-icon", "-frames:v 1 -vf \"scale=256:256:force_original_aspect_ratio=decrease,format=rgba,pad=256:256:(ow-iw)/2:(oh-ih)/2:color=0x00000000\" -c:v png -f ico"),
    )

    /**
     * Convert one file with FFmpeg into a temporary file, then save it next to the original (or over it).
     * When copying the streams fails (the new container can't hold them), it's tried again re-encoded.
     */
    suspend fun convert(ctx: Context, s: Src, f: Format, progress: (Float) -> Unit, extra: String = ""): Done {
        val dur = if (s.kind == Kind.VIDEO || s.kind == Kind.AUDIO) runCatching { MediaTools.info(ctx, s).durationMs }.getOrDefault(0L) else 0L
        val tmp = File(ctx.cacheDir, "ff-${System.nanoTime()}.${f.ext}")
        try {
            try {
                run("-i ${input(ctx, s)} $extra ${f.args} ${q(tmp.path)}", dur, progress)
            } catch (e: Exception) {
                if (!f.args.contains("copy")) throw e
                tmp.delete()
                val again = f.args.replace("-c copy -map 0", "-c:v mpeg4 -q:v 3 -c:a aac -b:a 192k")
                    .replace("-c:v copy", "-c:v mpeg4 -q:v 3")
                run("-i ${input(ctx, s)} $extra $again ${q(tmp.path)}", dur, progress)
            }
            val name = if (s.ext == f.ext) "${s.baseName} (converted).${f.ext}" else "${s.baseName}.${f.ext}"
            val o = Storage.write(ctx, s, name, f.mime) { out -> tmp.inputStream().use { it.copyTo(out) } }
            return Done(listOf(o), if (s.size > 0) "${humanSize(s.size)} → ${humanSize(tmp.length())}" else null)
        } finally {
            tmp.delete()
        }
    }

    /**
     * Give a video another sound: the song replaces the video's sound, or plays under it (mix).
     * The picture is copied as it is; the new sound is AAC; the video keeps its own length.
     */
    suspend fun replaceAudio(ctx: Context, video: Src, audio: Src, mix: Boolean, audioVolume: Float, progress: (Float) -> Unit): Done {
        val dur = runCatching { MediaTools.info(ctx, video).durationMs }.getOrDefault(0L)
        val ext = if (video.ext in setOf("mkv", "mov", "mp4")) video.ext else "mp4"
        val tmp = File(ctx.cacheDir, "ff-${System.nanoTime()}.$ext")
        val vol = "%.2f".format(java.util.Locale.ROOT, audioVolume)
        val audioPart = if (mix)
            "-filter_complex \"[1:a]volume=$vol,aloop=loop=-1:size=2e9[m];[0:a][m]amix=inputs=2:duration=first:dropout_transition=0[a]\" -map 0:v -map \"[a]\""
        else
            "-filter_complex \"[1:a]volume=$vol,aloop=loop=-1:size=2e9,apad[a]\" -map 0:v -map \"[a]\" -shortest"
        try {
            try {
                run("-i ${input(ctx, video)} -i ${input(ctx, audio)} $audioPart -c:v copy -c:a aac -b:a 192k -t ${dur / 1000.0} ${q(tmp.path)}", dur, progress)
            } catch (e: Exception) {
                if (!mix) throw e
                tmp.delete()          // the video has no sound to mix with: use the song alone
                run("-i ${input(ctx, video)} -i ${input(ctx, audio)} -filter_complex \"[1:a]volume=$vol,aloop=loop=-1:size=2e9,apad[a]\" " +
                    "-map 0:v -map \"[a]\" -shortest -c:v copy -c:a aac -b:a 192k -t ${dur / 1000.0} ${q(tmp.path)}", dur, progress)
            }
            val o = Storage.write(ctx, video, "${video.baseName} (new sound).$ext", MimeOf(ext)) { out -> tmp.inputStream().use { it.copyTo(out) } }
            return Done(listOf(o))
        } finally {
            tmp.delete()
        }
    }

    private fun MimeOf(ext: String) = mimeOf("x.$ext")
}
