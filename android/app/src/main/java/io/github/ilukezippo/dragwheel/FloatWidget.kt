package io.github.ilukezippo.dragwheel

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.view.View
import android.widget.RemoteViews
import androidx.exifinterface.media.ExifInterface
import org.json.JSONObject
import java.io.File

/** What a Float widget shows: a file or folder on the phone, or a link. */
data class Floated(val kind: String, val target: String, val name: String) {   // kind: "file", "folder", "link"
    fun json() = JSONObject().put("kind", kind).put("target", target).put("name", name).toString()

    companion object {
        fun of(s: String?): Floated? = runCatching {
            val o = JSONObject(s!!)
            Floated(o.getString("kind"), o.getString("target"), o.optString("name"))
        }.getOrNull()
    }
}

/**
 * Float on the home screen, as on Windows: a picture (the photo itself), a video (a frame with ▶ — tap to play it
 * floating over your apps), a file, a folder or a link. Tap opens it.
 */
class FloatWidget : AppWidgetProvider() {
    // drawing reads the picture or a video frame: done off the main thread so the home screen never waits
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = later { ids.forEach { draw(ctx, mgr, it) } }

    override fun onAppWidgetOptionsChanged(ctx: Context, mgr: AppWidgetManager, id: Int, options: android.os.Bundle?) =
        later { draw(ctx, mgr, id) }

    private fun later(work: () -> Unit) {
        val done = goAsync()
        Thread { try { runCatching(work) } finally { done.finish() } }.start()
    }

    override fun onDeleted(ctx: Context, ids: IntArray) {   // the website icons stay: other widgets may use them
        val e = prefs(ctx).edit()
        ids.forEach { e.remove("w$it") }
        e.apply()
    }

    companion object {
        private fun prefs(ctx: Context) = ctx.getSharedPreferences("float_widgets", Context.MODE_PRIVATE)
        fun get(ctx: Context, id: Int) = Floated.of(prefs(ctx).getString("w$id", null))
        fun set(ctx: Context, id: Int, f: Floated) = prefs(ctx).edit().putString("w$id", f.json()).apply()

        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            mgr.getAppWidgetIds(ComponentName(ctx, FloatWidget::class.java)).forEach { draw(ctx, mgr, it) }
        }

        fun draw(ctx: Context, mgr: AppWidgetManager, id: Int) {
            val f = get(ctx, id)
            val v = RemoteViews(ctx.packageName, R.layout.widget_float)
            if (f == null) {
                card(v, R.drawable.ic_float_file, "Tap to choose what to float")
                v.setOnClickPendingIntent(R.id.float_root, pending(ctx, id, Intent(ctx, FloatActivity::class.java)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)))
                mgr.updateAppWidget(id, v); return
            }
            val file = File(f.target).let { if (it.exists() || f.kind != "file") it else recover(ctx, id, f) ?: it }
            val kind = if (f.kind == "file") kindOf(mimeOf(file.name), file.extension.lowercase()) else null
            val picture = when (kind) {
                Kind.IMAGE -> runCatching { thumb(file, 900) }.getOrNull()
                Kind.VIDEO -> runCatching { videoFrame(file, 900) }.getOrNull()
                else -> null
            }
            if (picture != null) {
                v.setViewVisibility(R.id.float_image, View.VISIBLE)
                v.setViewVisibility(R.id.float_card, View.GONE)
                v.setImageViewBitmap(R.id.float_image, picture)
                v.setViewVisibility(R.id.float_play, if (kind == Kind.VIDEO) View.VISIBLE else View.GONE)
            } else {
                val icon = when (f.kind) { "folder" -> R.drawable.ic_float_folder; "link" -> R.drawable.ic_float_link; else -> R.drawable.ic_float_file }
                card(v, icon, if (f.kind == "file" && !file.exists()) "${f.name}\n(not found)" else f.name)
                if (f.kind == "link") {
                    val site = siteIcon(ctx, f.target)
                    if (site.exists()) runCatching { BitmapFactory.decodeFile(site.path) }.getOrNull()?.let { v.setImageViewBitmap(R.id.float_icon, it) }
                    else fetchSite(ctx, id, f)               // the website's icon (and a YouTube video's title), once
                }
            }
            val open = when (f.kind) {
                // a YouTube link plays floating in DragWheel; other links open in the browser
                "link" -> if (io.github.ilukezippo.dragwheel.ui.youtubeId(f.target) != null)
                    Intent(ctx, OpenActivity::class.java).setAction(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, f.target)
                else Intent(Intent.ACTION_VIEW, Uri.parse(f.target))
                "folder" -> Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_DIR, f.target)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
                else -> Intent(ctx, OpenActivity::class.java).putExtra(OpenActivity.EXTRA_PATH, f.target)
                    .putExtra(OpenActivity.EXTRA_FLOAT, kind == Kind.VIDEO)
            }
            v.setOnClickPendingIntent(R.id.float_root, pending(ctx, id, open))
            mgr.updateAppWidget(id, v)
        }

        /**
         * Widgets added with test7 kept the photo picker's temporary stand-in path, which later vanished ("not found").
         * That path ends with the photo's number in Android's media index: find the real file and remember it.
         */
        private fun recover(ctx: Context, id: Int, f: Floated): File? {
            if (!f.target.contains("/.transforms/")) return null
            val mediaId = File(f.target).nameWithoutExtension.toLongOrNull() ?: return null
            val path = runCatching {
                ctx.contentResolver.query(android.provider.MediaStore.Files.getContentUri("external"),
                    arrayOf(android.provider.MediaStore.MediaColumns.DATA), "${android.provider.BaseColumns._ID}=?",
                    arrayOf(mediaId.toString()), null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
            }.getOrNull()?.takeIf { File(it).exists() } ?: return null
            set(ctx, id, f.copy(target = path, name = File(path).name))
            return File(path)
        }

        /** Where a website's icon is kept: one per site. */
        private fun siteIcon(ctx: Context, url: String): File {
            val host = Uri.parse(url).host?.removePrefix("www.")?.removePrefix("m.") ?: "site"
            return File(File(ctx.filesDir, "floats/icons").apply { mkdirs() }, host.replace(Regex("[^A-Za-z0-9.-]"), "_") + ".png")
        }

        private val fetching = java.util.Collections.synchronizedSet(mutableSetOf<Int>())

        /** Fetch the website's icon (and a YouTube video's title for its name), then draw the widget again. */
        fun fetchSite(ctx: Context, id: Int, f: Floated) {
            if (!fetching.add(id)) return
            val app = ctx.applicationContext
            Thread {
                try {
                    io.github.ilukezippo.dragwheel.ui.youtubeId(f.target)?.let { yt ->
                        io.github.ilukezippo.dragwheel.ui.youtubeInfo(yt)?.title?.takeIf { it.isNotBlank() }?.let { t ->
                            get(app, id)?.let { cur -> set(app, id, cur.copy(name = t)) }
                        }
                    }
                    val out = siteIcon(app, f.target)
                    if (!out.exists()) Favicon.get(f.target)?.let { if (it.width > 192) Bitmap.createScaledBitmap(it, 192, 192 * it.height / it.width, true) else it }?.let { b -> out.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
                    if (out.exists() || get(app, id)?.name != f.name) draw(app, AppWidgetManager.getInstance(app), id)
                } catch (_: Throwable) {
                } finally { fetching.remove(id) }
            }.start()
        }

        private fun card(v: RemoteViews, icon: Int, name: String) {
            v.setViewVisibility(R.id.float_image, View.GONE)
            v.setViewVisibility(R.id.float_play, View.GONE)
            v.setViewVisibility(R.id.float_card, View.VISIBLE)
            v.setImageViewResource(R.id.float_icon, icon)
            v.setTextViewText(R.id.float_name, name)
        }

        private fun pending(ctx: Context, id: Int, i: Intent) = PendingIntent.getActivity(
            ctx, id, i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        /** A picture small enough for a widget, the right way up. */
        private fun thumb(f: File, max: Int): Bitmap? {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, o)
            var sample = 1
            while (maxOf(o.outWidth, o.outHeight) / sample > max * 2) sample *= 2
            val b = BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
            val rot = runCatching { ExifInterface(f).rotationDegrees }.getOrDefault(0)
            val s = minOf(1f, max.toFloat() / maxOf(b.width, b.height))
            val m = Matrix().apply { postScale(s, s); postRotate(rot.toFloat()) }
            return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
        }

        private fun videoFrame(f: File, max: Int): Bitmap? {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(f.path)
                return if (android.os.Build.VERSION.SDK_INT >= 27)
                    r.getScaledFrameAtTime(1_000_000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, max, max)
                else r.frameAtTime
            } finally {
                r.release()
            }
        }
    }
}
