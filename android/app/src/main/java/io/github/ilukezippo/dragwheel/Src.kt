package io.github.ilukezippo.dragwheel

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.io.InputStream

/** A file the app works on: one on storage (from the file manager) or one another app shared / opened with us. */
sealed class Src {
    abstract val name: String
    abstract val size: Long
    abstract val mime: String

    /** The folder results go next to, or null (shared files: results go to Downloads/DragWheel). */
    abstract val folder: File?

    abstract fun open(ctx: Context): InputStream

    data class OnDisk(val file: File) : Src() {
        override val name: String get() = file.name
        override val size: Long get() = file.length()
        override val mime: String get() = mimeOf(file.name)
        override val folder: File? get() = file.parentFile?.takeIf { it.canWrite() }
        override fun open(ctx: Context): InputStream = file.inputStream()
    }

    data class Shared(val uri: Uri, override val name: String, override val size: Long, override val mime: String) : Src() {
        override val folder: File? get() = null
        override fun open(ctx: Context): InputStream =
            ctx.contentResolver.openInputStream(uri) ?: error("Can't read $name")
    }

    val baseName: String get() = name.substringBeforeLast('.', name)
    val ext: String get() = name.substringAfterLast('.', "").lowercase()
    val kind: Kind get() = kindOf(mime, ext)

    companion object {
        fun from(ctx: Context, uri: Uri, typeHint: String? = null): Src {
            if (uri.scheme == "file") uri.path?.let { return OnDisk(File(it)) }
            var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
            var size = -1L
            runCatching {
                ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                    ?.use { c ->
                        if (c.moveToFirst()) {
                            c.getString(0)?.let { name = it }
                            if (!c.isNull(1)) size = c.getLong(1)
                        }
                    }
            }
            val mime = ctx.contentResolver.getType(uri) ?: typeHint ?: mimeOf(name)
            if (!name.contains('.')) {
                MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)?.let { name = "$name.$it" }
            }
            return Shared(uri, name, size, mime)
        }
    }
}

enum class Kind { IMAGE, VIDEO, AUDIO, PDF, TEXT, ARCHIVE, APK, OTHER }

fun mimeOf(name: String): String {
    val ext = name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "heic", "heif" -> "image/heif"
        "avif" -> "image/avif"
        "md", "log", "ini", "csv", "json", "xml", "yml", "yaml", "srt", "vtt" -> "text/plain"
        "7z" -> "application/x-7z-compressed"
        "rar" -> "application/vnd.rar"
        else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }
}

fun kindOf(mime: String, ext: String): Kind = when {
    mime.startsWith("image/") -> Kind.IMAGE
    mime.startsWith("video/") -> Kind.VIDEO
    mime.startsWith("audio/") -> Kind.AUDIO
    mime == "application/pdf" -> Kind.PDF
    mime.startsWith("text/") || ext in setOf("md", "log", "json", "xml", "csv", "srt", "vtt", "ini") -> Kind.TEXT
    ext in setOf("zip", "7z", "rar", "tar", "gz") -> Kind.ARCHIVE
    ext == "apk" -> Kind.APK
    else -> Kind.OTHER
}

fun humanSize(bytes: Long): String {
    if (bytes < 0) return ""
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var v = bytes / 1024.0
    var i = 0
    while (v >= 1024 && i < units.lastIndex) { v /= 1024; i++ }
    return if (v >= 100) "%.0f %s".format(v, units[i]) else "%.1f %s".format(v, units[i])
}
