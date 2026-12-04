package io.github.ilukezippo.dragwheel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.multipdf.PDFMergerUtility
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.File

/** PDF tools: what the Windows app's PDF slices do, on the phone. */
object PdfTools {

    /** A file we can read by path (PdfRenderer needs a file; shared PDFs are copied to the cache first). */
    fun local(ctx: Context, s: Src): File = when (s) {
        is Src.OnDisk -> s.file
        is Src.Shared -> File(ctx.cacheDir, "in-${s.name}").also { f -> s.open(ctx).use { i -> f.outputStream().use { i.copyTo(it) } } }
    }

    fun pageCount(ctx: Context, s: Src): Int =
        ParcelFileDescriptor.open(local(ctx, s), ParcelFileDescriptor.MODE_READ_ONLY).use { PdfRenderer(it).use { r -> r.pageCount } }

    /** A page as a picture, `width` pixels wide (white background). */
    fun render(r: PdfRenderer, index: Int, width: Int): Bitmap = r.openPage(index).use { p ->
        val h = maxOf(1, (width.toFloat() * p.height / p.width).toInt())
        val bmp = Bitmap.createBitmap(width, h, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(Color.WHITE)
        p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
        bmp
    }

    fun <T> withRenderer(ctx: Context, s: Src, body: (PdfRenderer) -> T): T =
        ParcelFileDescriptor.open(local(ctx, s), ParcelFileDescriptor.MODE_READ_ONLY).use { fd -> PdfRenderer(fd).use(body) }

    private fun load(ctx: Context, s: Src): PDDocument = PDDocument.load(local(ctx, s), MemoryUsageSetting.setupTempFileOnly())

    private fun saveDoc(ctx: Context, s: Src, name: String, doc: PDDocument): Storage.Output =
        Storage.write(ctx, s, name, "application/pdf") { doc.save(it) }

    // ---------------------------------------------------------------- pages

    /** Each page as a picture (JPG or PNG), 200 dpi. Saved in a folder named after the PDF. */
    fun toImages(ctx: Context, s: Src, fmt: ImgFormat, pages: List<Int>?, progress: (Float) -> Unit): Done {
        val outs = mutableListOf<Storage.Output>()
        withRenderer(ctx, s) { r ->
            val list = pages ?: (0 until r.pageCount).toList()
            list.forEachIndexed { i, p ->
                progress(i.toFloat() / list.size)
                val w = r.openPage(p).use { (it.width * 200 / 72).coerceIn(800, 3000) }
                val bmp = render(r, p, w)
                outs += Storage.write(ctx, s, "${s.baseName} - page ${p + 1}.${fmt.ext}", fmt.mime) {
                    ImageTools.encode(bmp, fmt, 92, it)
                }
                bmp.recycle()
            }
        }
        return Done(outs)
    }

    /** A new PDF with only these pages (in this order). */
    fun extract(ctx: Context, s: Src, pages: List<Int>, label: String = "pages"): Done {
        load(ctx, s).use { src ->
            PDDocument().use { out ->
                pages.forEach { out.importPage(src.getPage(it)) }
                return Done(listOf(saveDoc(ctx, s, "${s.baseName} ($label).pdf", out)))
            }
        }
    }

    fun delete(ctx: Context, s: Src, pages: List<Int>): Done {
        load(ctx, s).use { doc ->
            pages.sortedDescending().forEach { doc.removePage(it) }
            return Done(listOf(saveDoc(ctx, s, "${s.baseName} (edited).pdf", doc)), "Removed ${pages.size} page${if (pages.size == 1) "" else "s"}")
        }
    }

    fun rotate(ctx: Context, s: Src, pages: List<Int>, degrees: Int): Done {
        load(ctx, s).use { doc ->
            pages.forEach { i -> val p = doc.getPage(i); p.rotation = ((p.rotation + degrees) % 360 + 360) % 360 }
            return Done(listOf(saveDoc(ctx, s, "${s.baseName} (rotated).pdf", doc)))
        }
    }

    /** Pages in a new order (`order` lists the old page numbers). */
    fun reorder(ctx: Context, s: Src, order: List<Int>): Done = extract(ctx, s, order, "reordered")

    /** Every page as its own PDF. */
    fun split(ctx: Context, s: Src, progress: (Float) -> Unit): Done {
        val outs = mutableListOf<Storage.Output>()
        load(ctx, s).use { src ->
            val n = src.numberOfPages
            for (i in 0 until n) {
                progress(i.toFloat() / n)
                PDDocument().use { one ->
                    one.importPage(src.getPage(i))
                    outs += saveDoc(ctx, s, "${s.baseName} - page ${i + 1}.pdf", one)
                }
            }
        }
        return Done(outs)
    }

    fun merge(ctx: Context, items: List<Src>, progress: (Float) -> Unit): Done {
        val m = PDFMergerUtility()
        val first = items.first()
        val o = Storage.write(ctx, first, "${first.baseName} (merged).pdf", "application/pdf") { out ->
            items.forEachIndexed { i, s -> progress(i.toFloat() / items.size); m.addSource(local(ctx, s)) }
            m.destinationStream = out
            m.mergeDocuments(MemoryUsageSetting.setupTempFileOnly())
        }
        return Done(listOf(o), "${items.size} PDFs in one")
    }

    /** All the text in the PDF as a .txt file (scanned pages have no text: they're pictures). */
    fun text(ctx: Context, s: Src): Done {
        val t = load(ctx, s).use { PDFTextStripper().getText(it) }
        val o = Storage.write(ctx, s, "${s.baseName}.txt", "text/plain") { it.write(t.toByteArray()) }
        return Done(listOf(o), if (t.isBlank()) "No text found: the pages are probably scanned pictures" else null)
    }

    /**
     * Smaller PDF: every page redrawn as a JPG picture at `dpi`. Good for scans and photos; the text
     * can't be selected afterwards, so the original is kept.
     */
    fun compress(ctx: Context, s: Src, dpi: Int, quality: Int, progress: (Float) -> Unit): Done {
        val doc = PdfDocument()
        try {
            withRenderer(ctx, s) { r ->
                for (i in 0 until r.pageCount) {
                    progress(i.toFloat() / r.pageCount)
                    val (pw, ph) = r.openPage(i).use { it.width to it.height }
                    val bmp = render(r, i, (pw * dpi / 72).coerceAtLeast(300))
                    // through JPG, so the page keeps the smaller picture
                    val jpg = java.io.ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, quality, it) }.toByteArray()
                    bmp.recycle()
                    val small = android.graphics.BitmapFactory.decodeByteArray(jpg, 0, jpg.size)
                    val page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, i + 1).create())
                    page.canvas.drawBitmap(small, null, RectF(0f, 0f, pw.toFloat(), ph.toFloat()), Paint(Paint.FILTER_BITMAP_FLAG))
                    doc.finishPage(page)
                    small.recycle()
                }
            }
            val o = Storage.write(ctx, s, "${s.baseName} (compressed).pdf", "application/pdf") { doc.writeTo(it) }
            val after = o.file?.length() ?: 0
            return Done(listOf(o), if (s.size > 0 && after > 0) "${humanSize(s.size)} → ${humanSize(after)}" else null)
        } finally {
            doc.close()
        }
    }

    /**
     * Put a signature (a transparent picture) on a page. `box` is where, as parts of the page (0..1 from the top left),
     * as you see the page on screen.
     */
    fun sign(ctx: Context, s: Src, pageIndex: Int, signature: Bitmap, box: RectF): Done {
        load(ctx, s).use { doc ->
            val page = doc.getPage(pageIndex)
            val media = page.cropBox
            val rot = page.rotation
            // the box is on the page as shown; turn it into the page's own coordinates (origin bottom left)
            val shownW = if (rot % 180 == 0) media.width else media.height
            val shownH = if (rot % 180 == 0) media.height else media.width
            val x = box.left * shownW
            val yTop = box.top * shownH
            val w = box.width() * shownW
            val h = box.height() * shownH
            val img = LosslessFactory.createFromImage(doc, signature)
            PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use { cs ->
                when (rot) {
                    90 -> { cs.transform(com.tom_roush.pdfbox.util.Matrix(0f, 1f, -1f, 0f, media.width, 0f)) }
                    180 -> { cs.transform(com.tom_roush.pdfbox.util.Matrix(-1f, 0f, 0f, -1f, media.width, media.height)) }
                    270 -> { cs.transform(com.tom_roush.pdfbox.util.Matrix(0f, -1f, 1f, 0f, 0f, media.height)) }
                }
                cs.drawImage(img, media.lowerLeftX + x, media.lowerLeftY + (shownH - yTop - h), w, h)
            }
            return Done(listOf(saveDoc(ctx, s, "${s.baseName} (signed).pdf", doc)))
        }
    }

    /** Cut a drawn signature to its ink, so it can be placed tightly. */
    fun trim(bmp: Bitmap): Bitmap {
        var l = bmp.width; var t = bmp.height; var r = -1; var b = -1
        val row = IntArray(bmp.width)
        for (y in 0 until bmp.height) {
            bmp.getPixels(row, 0, bmp.width, 0, y, bmp.width, 1)
            for (x in row.indices) if ((row[x] ushr 24) > 20) { if (x < l) l = x; if (x > r) r = x; if (y < t) t = y; if (y > b) b = y }
        }
        if (r < l || b < t) return bmp
        val pad = 6
        l = maxOf(0, l - pad); t = maxOf(0, t - pad); r = minOf(bmp.width - 1, r + pad); b = minOf(bmp.height - 1, b + pad)
        return Bitmap.createBitmap(bmp, l, t, r - l + 1, b - t + 1, Matrix(), false)
    }
}
