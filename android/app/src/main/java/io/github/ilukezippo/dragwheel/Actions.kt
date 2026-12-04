package io.github.ilukezippo.dragwheel

import android.content.Context
import android.graphics.Rect
import android.graphics.RectF
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** What a tool did: the files it made, for the "Saved" message (Open / Share / Show in folder). */
data class Done(val outputs: List<Storage.Output>, val note: String? = null)

/** The tools behind the buttons. Each runs off the main thread and reports progress as 0..1. */
object Actions {

    private fun tag(src: Src, label: String, ext: String) = "${src.baseName} ($label).$ext"

    fun convertImages(ctx: Context, items: List<Src>, fmt: ImgFormat, quality: Int, progress: (Float) -> Unit): Done {
        val outs = items.mapIndexed { i, s ->
            progress(i.toFloat() / items.size)
            val bmp = ImageTools.decode(ctx, s)
            val name = if (s.ext == fmt.ext) tag(s, "converted", fmt.ext) else "${s.baseName}.${fmt.ext}"
            Storage.write(ctx, s, name, fmt.mime) { ImageTools.encode(bmp, fmt, quality, it) }.also { bmp.recycle() }
        }
        return Done(outs)
    }

    /** Same format as the original when we can write it (JPG / PNG / WebP), otherwise JPG. */
    private fun keepFormat(s: Src) = ImgFormat.of(s.ext) ?: ImgFormat.JPG

    fun rotateFlip(ctx: Context, items: List<Src>, op: String, progress: (Float) -> Unit): Done {
        val outs = items.mapIndexed { i, s ->
            progress(i.toFloat() / items.size)
            val bmp = ImageTools.decode(ctx, s)
            val r = when (op) {
                "left" -> ImageTools.rotate(bmp, -90f)
                "right" -> ImageTools.rotate(bmp, 90f)
                "fliph" -> ImageTools.flip(bmp, true)
                else -> ImageTools.flip(bmp, false)
            }
            val fmt = keepFormat(s)
            val label = when (op) { "left", "right" -> "rotated"; else -> "flipped" }
            Storage.write(ctx, s, tag(s, label, fmt.ext), fmt.mime) { ImageTools.encode(r, fmt, 95, it) }
        }
        return Done(outs)
    }

    fun compressImages(ctx: Context, items: List<Src>, quality: Int, percent: Int, progress: (Float) -> Unit): Done {
        var before = 0L
        var after = 0L
        val outs = items.mapIndexed { i, s ->
            progress(i.toFloat() / items.size)
            var bmp = ImageTools.decode(ctx, s)
            if (percent in 1..99) bmp = ImageTools.scale(bmp, percent)
            val fmt = if (s.ext == "webp") ImgFormat.WEBP else ImgFormat.JPG       // PNG stays big: JPG instead
            val o = Storage.write(ctx, s, tag(s, "compressed", fmt.ext), fmt.mime) { ImageTools.encode(bmp, fmt, quality, it) }
            before += maxOf(0, s.size)
            after += o.file?.length() ?: 0
            o
        }
        val note = if (before > 0 && after > 0) "${humanSize(before)} → ${humanSize(after)}" else null
        return Done(outs, note)
    }

    fun stripInfo(ctx: Context, items: List<Src>, progress: (Float) -> Unit): Done {
        val outs = items.mapIndexed { i, s ->
            progress(i.toFloat() / items.size)
            val fmt = ImgFormat.of(s.ext)
            if (fmt != null) {
                // copy the file as it is, then take the location out of the copy: the picture isn't re-compressed
                val tmp = File(ctx.cacheDir, "strip-${System.nanoTime()}.${fmt.ext}")
                s.open(ctx).use { i -> tmp.outputStream().use { i.copyTo(it) } }
                ImageTools.stripInPlace(tmp)
                try {
                    Storage.write(ctx, s, tag(s, "no location", fmt.ext), fmt.mime) { out -> tmp.inputStream().use { it.copyTo(out) } }
                } finally { tmp.delete() }
            } else {
                val bmp = ImageTools.decode(ctx, s)                     // HEIC & co: a clean JPG
                Storage.write(ctx, s, tag(s, "no location", "jpg"), "image/jpeg") { ImageTools.encode(bmp, ImgFormat.JPG, 95, it) }
            }
        }
        return Done(outs)
    }

    fun makePdf(ctx: Context, items: List<Src>): Done {
        val first = items.first()
        val name = if (items.size == 1) "${first.baseName}.pdf" else "${first.baseName} and ${items.size - 1} more.pdf"
        return Done(listOf(Storage.write(ctx, first, name, "application/pdf") { ImageTools.makePdf(ctx, items, it) }))
    }

    fun cropResize(
        ctx: Context, s: Src, crop: RectF, outW: Int, outH: Int, fmt: ImgFormat, dpi: Int?, overwrite: Boolean,
    ): Done {
        val bmp = ImageTools.decode(ctx, s)
        // the crop box is a part of the picture (0..1 on each side): the same part whatever size we decoded at
        val px = Rect(
            (crop.left * bmp.width).toInt(), (crop.top * bmp.height).toInt(),
            (crop.right * bmp.width).toInt(), (crop.bottom * bmp.height).toInt(),
        )
        val result = ImageTools.cropResize(bmp, px, outW, outH)
        val tmp = File(ctx.cacheDir, "crop-${System.nanoTime()}.${fmt.ext}")
        tmp.outputStream().use { ImageTools.encode(result, fmt, 95, it) }
        if (dpi != null && fmt == ImgFormat.JPG) ImageTools.setDpi(tmp, dpi)
        try {
            return saved(ctx, s, overwrite) {
                Storage.write(ctx, s, tag(s, "edited", fmt.ext), fmt.mime) { out -> tmp.inputStream().use { it.copyTo(out) } }
            }
        } finally { tmp.delete() }
    }

    /** Run a save with "Overwrite original" switched on or off. */
    fun saved(ctx: Context, s: Src, overwrite: Boolean, write: () -> Storage.Output): Done {
        val before = Storage.overwrite
        Storage.overwrite = overwrite
        try {
            val o = write()
            return Done(listOf(o), if (overwrite && (o.uri != null || o.file?.parentFile == (s as? Src.OnDisk)?.file?.parentFile)) "Original replaced" else null)
        } finally { Storage.overwrite = before }
    }

    // ---------------------------------------------------------------- ZIP

    fun zip(ctx: Context, items: List<Src>, progress: (Float) -> Unit): Done {
        val first = items.first()
        val name = if (items.size == 1) "${first.baseName}.zip" else "${first.folder?.name ?: first.baseName}.zip"
        val o = Storage.write(ctx, first, name, "application/zip") { raw ->
            ZipOutputStream(raw.buffered()).use { zos ->
                items.forEachIndexed { i, s ->
                    progress(i.toFloat() / items.size)
                    val f = (s as? Src.OnDisk)?.file
                    if (f != null && f.isDirectory) {
                        f.walkTopDown().filter { it.isFile }.forEach { child ->
                            zos.putNextEntry(ZipEntry(f.name + "/" + child.relativeTo(f).path))
                            child.inputStream().use { it.copyTo(zos) }
                            zos.closeEntry()
                        }
                    } else {
                        zos.putNextEntry(ZipEntry(s.name))
                        s.open(ctx).use { it.copyTo(zos) }
                        zos.closeEntry()
                    }
                }
            }
        }
        return Done(listOf(o))
    }

    /** Unpack a ZIP into a folder named after it (next to it, or in Downloads/DragWheel for shared files). */
    fun unzip(ctx: Context, s: Src, progress: (Float) -> Unit): Done {
        val parent = s.folder ?: File(android.os.Environment.getExternalStoragePublicDirectory(
            android.os.Environment.DIRECTORY_DOWNLOADS), "DragWheel").apply { mkdirs() }
        val dest = Storage.uniqueIn(parent, s.baseName)
        dest.mkdirs()
        val total = maxOf(1L, s.size)
        var read = 0L
        var count = 0
        ZipInputStream(s.open(ctx).buffered()).use { zis ->
            while (true) {
                val e = zis.nextEntry ?: break
                val target = File(dest, e.name)
                // never write outside the folder (a ZIP can hold "../../something")
                require(target.canonicalPath.startsWith(dest.canonicalPath + File.separator)) { "Unsafe file name in the ZIP: ${e.name}" }
                if (e.isDirectory) target.mkdirs() else {
                    target.parentFile?.mkdirs()
                    target.outputStream().use { read += zis.copyTo(it) }
                    count++
                }
                progress((read.toFloat() / total).coerceAtMost(0.99f))
            }
        }
        Storage.scan(ctx, dest)
        return Done(listOf(Storage.Output(dest.name, dest, null)), "$count files")
    }
}
