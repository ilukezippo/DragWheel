package io.github.ilukezippo.dragwheel

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import androidx.exifinterface.media.ExifInterface
import java.io.File
import java.io.OutputStream

/** Output picture formats. */
enum class ImgFormat(val label: String, val ext: String, val mime: String) {
    JPG("JPG", "jpg", "image/jpeg"),
    PNG("PNG", "png", "image/png"),
    WEBP("WebP", "webp", "image/webp");

    fun compressFormat(): Bitmap.CompressFormat = when (this) {
        JPG -> Bitmap.CompressFormat.JPEG
        PNG -> Bitmap.CompressFormat.PNG
        WEBP -> if (android.os.Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY
                else @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP
    }

    companion object {
        fun of(ext: String): ImgFormat? = when (ext.lowercase()) {
            "jpg", "jpeg" -> JPG
            "png" -> PNG
            "webp" -> WEBP
            else -> null
        }
    }
}

/** Printable photo sizes (long side, short side, in inches), printed at 300 dpi; the same list as on Windows. */
object PrintSizes {
    const val DPI = 300
    private const val MM = 1 / 25.4
    val all: List<Triple<String, Double, Double>> = listOf(
        Triple("Wallet 2.5×3.5 in (6×9 cm)", 3.5, 2.5),
        Triple("Passport 2×2 in (5×5 cm)", 2.0, 2.0),
        Triple("Passport 35×45 mm", 45 * MM, 35 * MM),
        Triple("3.5×5 in (9×13 cm)", 5.0, 3.5),
        Triple("4×6 in (10×15 cm)", 6.0, 4.0),
        Triple("5×7 in (13×18 cm)", 7.0, 5.0),
        Triple("6×8 in (15×20 cm)", 8.0, 6.0),
        Triple("8×10 in (20×25 cm)", 10.0, 8.0),
        Triple("8.5×11 in (Letter)", 11.0, 8.5),
        Triple("11×14 in (28×36 cm)", 14.0, 11.0),
        Triple("12×18 in (30×45 cm)", 18.0, 12.0),
        Triple("16×20 in (40×50 cm)", 20.0, 16.0),
        Triple("20×30 in (50×75 cm)", 30.0, 20.0),
        Triple("A6 (105×148 mm)", 148 * MM, 105 * MM),
        Triple("A5 (148×210 mm)", 210 * MM, 148 * MM),
        Triple("A4 (210×297 mm)", 297 * MM, 210 * MM),
        Triple("A3 (297×420 mm)", 420 * MM, 297 * MM),
    )

    fun pixels(long: Double, short: Double): Pair<Int, Int> =
        Math.round(long * DPI).toInt() to Math.round(short * DPI).toInt()
}

object ImageTools {
    /** Biggest picture we work on, so a huge photo can't run the phone out of memory. */
    private const val MAX_PIXELS = 64_000_000L

    /** Decode a picture the right way up (the camera's rotation is applied), optionally fitting in maxSide. */
    fun decode(ctx: Context, src: Src, maxSide: Int = 0): Bitmap {
        val source = when (src) {
            is Src.OnDisk -> ImageDecoder.createSource(src.file)
            is Src.Shared -> ImageDecoder.createSource(ctx.contentResolver, src.uri)
        }
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.isMutableRequired = false
            val w = info.size.width
            val h = info.size.height
            var scale = 1.0
            if (maxSide > 0 && maxOf(w, h) > maxSide) scale = maxSide.toDouble() / maxOf(w, h)
            if (w.toLong() * h * scale * scale > MAX_PIXELS) scale = Math.sqrt(MAX_PIXELS.toDouble() / (w.toLong() * h))
            if (scale < 1.0) decoder.setTargetSize(maxOf(1, (w * scale).toInt()), maxOf(1, (h * scale).toInt()))
        }
    }

    /** Width × height without decoding the picture. */
    fun size(ctx: Context, src: Src): Pair<Int, Int>? = runCatching {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        src.open(ctx).use { BitmapFactory.decodeStream(it, null, o) }
        if (o.outWidth <= 0) return@runCatching null
        var w = o.outWidth
        var h = o.outHeight
        val rot = src.open(ctx).use { ExifInterface(it).rotationDegrees }
        if (rot == 90 || rot == 270) { val t = w; w = h; h = t }
        w to h
    }.getOrNull()

    fun encode(bmp: Bitmap, fmt: ImgFormat, quality: Int, out: OutputStream) {
        val b = if (fmt == ImgFormat.JPG && bmp.hasAlpha()) flatten(bmp) else bmp   // JPG has no transparency: white
        check(b.compress(fmt.compressFormat(), quality.coerceIn(1, 100), out)) { "Couldn't write the picture" }
    }

    private fun flatten(bmp: Bitmap): Bitmap {
        val out = Bitmap.createBitmap(bmp.width, bmp.height, Bitmap.Config.ARGB_8888)
        Canvas(out).apply { drawColor(Color.WHITE); drawBitmap(bmp, 0f, 0f, null) }
        return out
    }

    fun rotate(bmp: Bitmap, degrees: Float): Bitmap =
        Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(degrees) }, true)

    fun flip(bmp: Bitmap, horizontal: Boolean): Bitmap = Bitmap.createBitmap(
        bmp, 0, 0, bmp.width, bmp.height,
        Matrix().apply { if (horizontal) postScale(-1f, 1f) else postScale(1f, -1f) }, true,
    )

    /** Crop (in the picture's own pixels) and scale to outW × outH. */
    fun cropResize(bmp: Bitmap, crop: Rect, outW: Int, outH: Int): Bitmap {
        val c = Rect(crop).apply { intersect(0, 0, bmp.width, bmp.height) }
        val out = Bitmap.createBitmap(maxOf(1, outW), maxOf(1, outH), Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(bmp, c, Rect(0, 0, out.width, out.height), Paint(Paint.FILTER_BITMAP_FLAG))
        return out
    }

    fun scale(bmp: Bitmap, percent: Int): Bitmap {
        val w = maxOf(1, bmp.width * percent / 100)
        val h = maxOf(1, bmp.height * percent / 100)
        return Bitmap.createScaledBitmap(bmp, w, h, true)
    }

    /** Write the print size into a JPG's header so print shops and Word see "300 dpi". */
    fun setDpi(file: File, dpi: Int) = runCatching {
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_X_RESOLUTION, "$dpi/1")
            setAttribute(ExifInterface.TAG_Y_RESOLUTION, "$dpi/1")
            setAttribute(ExifInterface.TAG_RESOLUTION_UNIT, "2")
            saveAttributes()
        }
    }

    private val LOCATION_TAGS = listOf(
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF, ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP, ExifInterface.TAG_GPS_PROCESSING_METHOD,
        ExifInterface.TAG_GPS_AREA_INFORMATION, ExifInterface.TAG_GPS_SPEED, ExifInterface.TAG_GPS_SPEED_REF,
        ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_GPS_IMG_DIRECTION_REF, ExifInterface.TAG_GPS_DEST_LATITUDE,
        ExifInterface.TAG_GPS_DEST_LONGITUDE, ExifInterface.TAG_GPS_VERSION_ID, ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL, ExifInterface.TAG_SOFTWARE, ExifInterface.TAG_ARTIST, ExifInterface.TAG_CAMERA_OWNER_NAME,
        ExifInterface.TAG_BODY_SERIAL_NUMBER, ExifInterface.TAG_LENS_SERIAL_NUMBER, ExifInterface.TAG_USER_COMMENT,
        ExifInterface.TAG_IMAGE_UNIQUE_ID,
    )

    /** Remove where it was taken and which phone took it. JPG / PNG / WebP keep their pixels untouched. */
    fun stripInPlace(file: File): Boolean = runCatching {
        val e = ExifInterface(file)
        LOCATION_TAGS.forEach { e.setAttribute(it, null) }
        e.saveAttributes()
        true
    }.getOrDefault(false)

    /** One page per picture, each fitted on an A4 page (portrait or landscape to match the picture). */
    fun makePdf(ctx: Context, sources: List<Src>, out: OutputStream) {
        val doc = PdfDocument()
        try {
            sources.forEachIndexed { i, s ->
                val bmp = decode(ctx, s, maxSide = 2480)               // 300 dpi on A4
                val landscape = bmp.width > bmp.height
                val pw = if (landscape) 842 else 595
                val ph = if (landscape) 595 else 842
                val page = doc.startPage(PdfDocument.PageInfo.Builder(pw, ph, i + 1).create())
                val scale = minOf(pw.toFloat() / bmp.width, ph.toFloat() / bmp.height)
                val w = bmp.width * scale
                val h = bmp.height * scale
                page.canvas.drawColor(Color.WHITE)
                page.canvas.drawBitmap(bmp, null, RectF((pw - w) / 2, (ph - h) / 2, (pw + w) / 2, (ph + h) / 2),
                    Paint(Paint.FILTER_BITMAP_FLAG))
                doc.finishPage(page)
                bmp.recycle()
            }
            doc.writeTo(out)
        } finally {
            doc.close()
        }
    }
}
