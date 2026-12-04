package io.github.ilukezippo.dragwheel

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.OutputStream

data class Root(val name: String, val dir: File, val total: Long, val free: Long)

object Storage {
    val internal: File get() = Environment.getExternalStorageDirectory()

    fun hasAccess(ctx: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager()
        else ctx.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    fun roots(ctx: Context): List<Root> {
        val out = mutableListOf<Root>()
        val sm = ctx.getSystemService(StorageManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            for (v in sm.storageVolumes) {
                val dir = v.directory ?: continue
                if (v.state != Environment.MEDIA_MOUNTED && v.state != Environment.MEDIA_MOUNTED_READ_ONLY) continue
                out += root(if (v.isPrimary) "Internal storage" else v.getDescription(ctx), dir)
            }
        }
        if (out.isEmpty()) out += root("Internal storage", internal)
        return out
    }

    private fun root(name: String, dir: File): Root {
        val st = runCatching { StatFs(dir.path) }.getOrNull()
        return Root(name, dir, st?.totalBytes ?: 0, st?.availableBytes ?: 0)
    }

    fun quickAccess(): List<Pair<String, File>> = listOf(
        "Downloads" to Environment.DIRECTORY_DOWNLOADS,
        "Camera" to "${Environment.DIRECTORY_DCIM}/Camera",
        "Pictures" to Environment.DIRECTORY_PICTURES,
        "Documents" to Environment.DIRECTORY_DOCUMENTS,
        "Music" to Environment.DIRECTORY_MUSIC,
        "Movies" to Environment.DIRECTORY_MOVIES,
    ).map { (n, p) -> n to File(internal, p) }.filter { it.second.isDirectory }

    enum class Sort { NAME, DATE, SIZE, TYPE }

    fun list(dir: File, showHidden: Boolean, sort: Sort): List<File> {
        val files = dir.listFiles()?.filter { showHidden || !it.name.startsWith(".") } ?: return emptyList()
        val cmp: Comparator<File> = when (sort) {
            Sort.NAME -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
            Sort.DATE -> compareByDescending { it.lastModified() }
            Sort.SIZE -> compareByDescending { it.length() }
            Sort.TYPE -> compareBy<File> { it.extension.lowercase() }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name }
        }
        return files.sortedWith(compareBy<File> { !it.isDirectory }.then(cmp))
    }

    /** Files changed in the last 30 days, newest first (from Android's media index, so it's quick). */
    fun recent(ctx: Context, limit: Int = 40): List<File> {
        val out = mutableListOf<File>()
        val since = System.currentTimeMillis() / 1000 - 30L * 24 * 3600
        val uri = MediaStore.Files.getContentUri("external")
        runCatching {
            ctx.contentResolver.query(
                uri, arrayOf(MediaStore.Files.FileColumns.DATA),
                "${MediaStore.Files.FileColumns.DATE_MODIFIED} > ? AND " +
                    "(${MediaStore.Files.FileColumns.MEDIA_TYPE} != 0 OR ${MediaStore.Files.FileColumns.MIME_TYPE} IS NOT NULL)",
                arrayOf(since.toString()),
                "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC",
            )?.use { c ->
                while (c.moveToNext() && out.size < limit) {
                    val f = File(c.getString(0) ?: continue)
                    if (f.isFile && !f.name.startsWith(".") && !f.path.contains("/.")) out += f
                }
            }
        }
        return out
    }

    fun search(dir: File, query: String, showHidden: Boolean, limit: Int = 300): List<File> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return emptyList()
        val out = mutableListOf<File>()
        dir.walkTopDown()
            .onEnter { showHidden || !it.name.startsWith(".") || it == dir }
            .filter { it != dir && (showHidden || !it.name.startsWith(".")) && it.name.lowercase().contains(q) }
            .take(limit)
            .forEach { out += it }
        return out
    }

    /** "photo.jpg" in a folder that already has one -> "photo (2).jpg". */
    fun uniqueIn(dir: File, name: String): File {
        var f = File(dir, name)
        if (!f.exists()) return f
        val base = name.substringBeforeLast('.', name)
        val ext = name.substringAfterLast('.', "").let { if (it.isEmpty() || it == name) "" else ".$it" }
        var i = 2
        while (f.exists()) f = File(dir, "$base ($i)$ext").also { i++ }
        return f
    }

    fun copy(src: File, destDir: File): File {
        val target = uniqueIn(destDir, src.name)
        if (src.isDirectory) src.copyRecursively(target) else src.copyTo(target)
        return target
    }

    fun move(src: File, destDir: File): File {
        val target = uniqueIn(destDir, src.name)
        if (!src.renameTo(target)) {            // another storage: copy, then delete
            if (src.isDirectory) src.copyRecursively(target) else src.copyTo(target)
            src.deleteRecursively()
        }
        return target
    }

    fun rename(f: File, newName: String): File {
        val target = File(f.parentFile, newName.trim())
        require(newName.isNotBlank() && !newName.contains('/')) { "Not a valid name" }
        require(!target.exists()) { "\"$newName\" already exists" }
        check(f.renameTo(target)) { "Couldn't rename ${f.name}" }
        return target
    }

    /** Tell Android's media index about new or removed files (so Gallery and other apps see them). */
    fun scan(ctx: Context, vararg files: File) {
        android.media.MediaScannerConnection.scanFile(ctx, files.map { it.path }.toTypedArray(), null, null)
    }

    /** Where a result goes: next to the original, or Downloads/DragWheel for shared files. */
    class Output(val name: String, val file: File?, val uri: Uri?) {
        val where: String get() = file?.parent ?: "Downloads/DragWheel"
    }

    /**
     * True while a tool runs in "Overwrite original" mode: its result replaces the file it was made from
     * (a different format replaces it too: photo.png converted to JPG leaves photo.jpg only).
     */
    @Volatile var overwrite = false

    fun write(ctx: Context, src: Src, name: String, mime: String, body: (OutputStream) -> Unit): Output {
        if (overwrite) replaceOriginal(ctx, src, name, mime, body)?.let { return it }
        val dir = src.folder
        if (dir != null) {
            val f = uniqueIn(dir, name)
            f.outputStream().use(body)
            scan(ctx, f)
            return Output(f.name, f, null)
        }
        return writeToDownloads(ctx, name, mime, body)
    }

    private fun replaceOriginal(ctx: Context, src: Src, name: String, mime: String, body: (OutputStream) -> Unit): Output? {
        val ext = name.substringAfterLast('.', "")
        // made in a temporary file first: the tool may still be reading the original while it writes
        val tmp = File(ctx.cacheDir, "out-${System.nanoTime()}.$ext")
        try {
            tmp.outputStream().use(body)
            when (src) {
                is Src.OnDisk -> {
                    val f = src.file
                    val dir = f.parentFile ?: return null
                    if (!dir.canWrite()) return null
                    var target = File(dir, if (ext.isEmpty()) src.baseName else "${src.baseName}.$ext")
                    if (target != f && target.exists()) target = uniqueIn(dir, target.name)   // never replace another file
                    tmp.copyTo(target, overwrite = true)
                    if (target != f) f.delete()
                    scan(ctx, f, target)
                    return Output(target.name, target, null)
                }
                is Src.Shared -> {
                    if (ext.lowercase() != src.ext) return null          // another format: can't rename a shared file
                    val out = runCatching { ctx.contentResolver.openOutputStream(src.uri, "wt") }.getOrNull() ?: return null
                    out.use { o -> tmp.inputStream().use { it.copyTo(o) } }
                    return Output(src.name, null, src.uri)
                }
            }
        } finally {
            tmp.delete()
        }
    }

    fun writeToDownloads(ctx: Context, name: String, mime: String, body: (OutputStream) -> Unit): Output {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && !hasAccess(ctx)) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, name)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/DragWheel")
            }
            val uri = ctx.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("Couldn't save $name")
            ctx.contentResolver.openOutputStream(uri)!!.use(body)
            return Output(name, null, uri)
        }
        val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "DragWheel")
        dir.mkdirs()
        val f = uniqueIn(dir, name)
        f.outputStream().use(body)
        scan(ctx, f)
        return Output(f.name, f, null)
    }

    fun uriFor(ctx: Context, f: File): Uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)

    fun openWith(ctx: Context, uri: Uri, mime: String) {
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, null))
    }

    fun share(ctx: Context, uris: List<Uri>, mime: String) {
        val i = if (uris.size == 1) Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        else Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
        i.type = mime
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        ctx.startActivity(Intent.createChooser(i, null))
    }
}
