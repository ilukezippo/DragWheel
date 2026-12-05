package io.github.ilukezippo.dragwheel

import android.content.Context
import androidx.exifinterface.media.ExifInterface
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File

/** Information stored inside a file (photo: date & place; music: title & artist; PDF: title & author). */
object MetaTools {

    /** One editable line: its label, the value now, and (for photos) the EXIF tag behind it. */
    data class Field(val key: String, val label: String, val value: String, val hint: String = "")

    fun supports(s: Src): Boolean = when (s.kind) {
        Kind.IMAGE -> ImgFormat.of(s.ext) != null
        Kind.AUDIO -> s.ext in setOf("mp3", "m4a", "flac", "ogg", "wav", "aac", "wma", "opus")
        Kind.VIDEO -> s.ext in VIDEO_EXT
        Kind.PDF -> true
        else -> false
    }

    private val PHOTO = listOf(
        Triple(ExifInterface.TAG_DATETIME_ORIGINAL, "Date taken", "2026:12:31 18:30:00"),
        Triple(ExifInterface.TAG_IMAGE_DESCRIPTION, "Description", ""),
        Triple(ExifInterface.TAG_ARTIST, "Photographer", ""),
        Triple(ExifInterface.TAG_COPYRIGHT, "Copyright", "© 2026 …"),
        Triple(ExifInterface.TAG_MAKE, "Camera make", ""),
        Triple(ExifInterface.TAG_MODEL, "Camera model", ""),
        Triple("location", "Location (latitude, longitude)", "29.3759, 47.9774 — empty removes it"),
    )

    private val MUSIC = listOf(
        FieldKey.TITLE to "Title", FieldKey.ARTIST to "Artist", FieldKey.ALBUM to "Album",
        FieldKey.ALBUM_ARTIST to "Album artist", FieldKey.YEAR to "Year", FieldKey.TRACK to "Track",
        FieldKey.GENRE to "Genre", FieldKey.COMMENT to "Comment",
    )

    // videos: FFmpeg reads and writes these (MP4/MOV keep them in their usual tags, MKV/WEBM in their own)
    private val VIDEO_EXT = setOf("mp4", "m4v", "mov", "3gp", "mkv", "webm")
    private val VIDEO = listOf(
        Triple("title", "Title", ""), Triple("artist", "Artist", ""), Triple("album", "Album", ""),
        Triple("date", "Year or date", "2026"), Triple("genre", "Genre", ""),
        Triple("description", "Description", ""), Triple("comment", "Comment", ""), Triple("copyright", "Copyright", "© 2026 …"),
        Triple("creation_time", "Date recorded", "2026-12-31T18:30:00Z"),
    )

    private val PDF = listOf("title" to "Title", "author" to "Author", "subject" to "Subject", "keywords" to "Keywords")

    /** A copy to read and edit (a shared file has no path; a file on storage is edited in a copy too). */
    private fun copyOf(ctx: Context, s: Src): File {
        val f = File(ctx.cacheDir, "meta-${System.nanoTime()}.${s.ext}")
        s.open(ctx).use { i -> f.outputStream().use { i.copyTo(it) } }
        return f
    }

    fun read(ctx: Context, s: Src): List<Field> {
        if (s.kind == Kind.VIDEO) return readVideo(ctx, s)
        val f = copyOf(ctx, s)
        try {
            return when (s.kind) {
                Kind.IMAGE -> {
                    val e = ExifInterface(f)
                    PHOTO.map { (tag, label, hint) ->
                        val v = if (tag == "location") e.latLong?.let { "%.6f, %.6f".format(it[0], it[1]) } ?: "" else e.getAttribute(tag) ?: ""
                        Field(tag, label, v, hint)
                    }
                }
                Kind.PDF -> PDDocument.load(f, MemoryUsageSetting.setupTempFileOnly()).use { d ->
                    val i = d.documentInformation
                    listOf(Field("title", "Title", i.title ?: ""), Field("author", "Author", i.author ?: ""),
                        Field("subject", "Subject", i.subject ?: ""), Field("keywords", "Keywords", i.keywords ?: ""))
                }
                else -> {
                    val tag = AudioFileIO.read(f).tagOrCreateDefault
                    MUSIC.map { (k, label) -> Field(k.name, label, runCatching { tag.getFirst(k) }.getOrDefault("")) }
                }
            }
        } finally {
            f.delete()
        }
    }

    /** Write the new values into a copy of the file, then save it (over the original or next to it). */
    fun write(ctx: Context, s: Src, values: Map<String, String>, overwrite: Boolean): Done {
        if (s.kind == Kind.VIDEO) return writeVideo(ctx, s, values, overwrite)
        val f = copyOf(ctx, s)
        try {
            when (s.kind) {
                Kind.IMAGE -> {
                    val e = ExifInterface(f)
                    values.forEach { (k, v) ->
                        if (k == "location") {
                            val parts = v.split(',', ' ').mapNotNull { it.trim().toDoubleOrNull() }
                            if (parts.size == 2) e.setLatLong(parts[0], parts[1])
                            else listOf(ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF,
                                ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF).forEach { e.setAttribute(it, null) }
                        } else e.setAttribute(k, v.ifBlank { null })
                    }
                    e.saveAttributes()
                }
                Kind.PDF -> PDDocument.load(f, MemoryUsageSetting.setupTempFileOnly()).use { d ->
                    val i = d.documentInformation
                    values["title"]?.let { i.title = it.ifBlank { null } }
                    values["author"]?.let { i.author = it.ifBlank { null } }
                    values["subject"]?.let { i.subject = it.ifBlank { null } }
                    values["keywords"]?.let { i.keywords = it.ifBlank { null } }
                    val out = File(ctx.cacheDir, "meta-out-${System.nanoTime()}.pdf")
                    d.save(out)
                    out.copyTo(f, overwrite = true); out.delete()
                }
                else -> {
                    val af = AudioFileIO.read(f)
                    val tag = af.tagOrCreateAndSetDefault
                    values.forEach { (k, v) ->
                        val key = FieldKey.valueOf(k)
                        if (v.isBlank()) runCatching { tag.deleteField(key) } else tag.setField(key, v)
                    }
                    af.commit()
                }
            }
            return Actions.saved(ctx, s, overwrite) {
                Storage.write(ctx, s, "${s.baseName} (info).${s.ext}", s.mime) { out -> f.inputStream().use { it.copyTo(out) } }
            }
        } finally {
            f.delete()
        }
    }

    // ------------------------------------------------------------------ videos (FFmpeg: no re-encoding, just the info)

    private fun readVideo(ctx: Context, s: Src): List<Field> {
        Ff.check()
        val input = (s as? Src.OnDisk)?.file?.path ?: com.arthenica.ffmpegkit.FFmpegKitConfig.getSafParameterForRead(ctx, (s as Src.Shared).uri)
        val info = com.arthenica.ffmpegkit.FFprobeKit.getMediaInformation(input)?.mediaInformation
            ?: throw Exception("Couldn't read this video")
        val tags = info.tags
        fun tag(k: String): String = tags?.let { t -> t.keys().asSequence().firstOrNull { it.equals(k, true) }?.let { t.optString(it) } } ?: ""
        return VIDEO.map { (k, label, hint) -> Field(k, label, tag(k), hint) }
    }

    private fun writeVideo(ctx: Context, s: Src, values: Map<String, String>, overwrite: Boolean): Done {
        Ff.check()
        val input = (s as? Src.OnDisk)?.file?.path ?: com.arthenica.ffmpegkit.FFmpegKitConfig.getSafParameterForRead(ctx, (s as Src.Shared).uri)
        val out = File(ctx.cacheDir, "meta-out-${System.nanoTime()}.${s.ext}")
        try {
            val args = mutableListOf("-hide_banner", "-y", "-i", input, "-map", "0", "-c", "copy", "-map_metadata", "0")
            values.forEach { (k, v) -> args += listOf("-metadata", "$k=${v.trim()}") }    // empty removes it
            if (s.ext in setOf("mp4", "m4v", "mov", "3gp")) args += listOf("-movflags", "+faststart")
            args += out.path
            val session = com.arthenica.ffmpegkit.FFmpegKit.executeWithArguments(args.toTypedArray())
            if (!com.arthenica.ffmpegkit.ReturnCode.isSuccess(session.returnCode) || !out.exists() || out.length() == 0L)
                throw Exception(session.allLogsAsString?.lines()?.lastOrNull { it.contains("Error", true) || it.contains("Invalid", true) }
                    ?.trim()?.take(300) ?: "Couldn't save the video's info")
            return Actions.saved(ctx, s, overwrite) {
                Storage.write(ctx, s, "${s.baseName} (info).${s.ext}", s.mime) { o -> out.inputStream().use { it.copyTo(o) } }
            }
        } finally {
            out.delete()
        }
    }
}
