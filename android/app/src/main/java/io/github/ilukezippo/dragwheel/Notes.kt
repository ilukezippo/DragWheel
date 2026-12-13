package io.github.ilukezippo.dragwheel

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A sticky note: its words, its colour, which home-screen widgets show it. */
data class Note(val id: Long, val text: String, val color: Int, val updated: Long,
                val spans: String = "", val dir: Int = 0) {          // bold, italic… (NoteFormat); 0 auto, 1 RTL, 2 LTR
    val title: String get() = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: "Note"
    val body: String get() = text.trim().substringAfter('\n', "").trim()
}

/** The same six colours as the Windows sticky notes. */
val NOTE_COLORS = listOf(0xFFFFF3A6.toInt(), 0xFFFFD6A5.toInt(), 0xFFFFC2D1.toInt(), 0xFFCDE7B0.toInt(), 0xFFBDE0FE.toInt(), 0xFFE2D4F7.toInt())

/** Notes are kept in the app's own storage (notes.json); widgets remember which note they show. */
object Notes {
    private fun file(ctx: Context) = File(ctx.filesDir, "notes.json")
    private fun prefs(ctx: Context) = ctx.getSharedPreferences("note_widgets", Context.MODE_PRIVATE)

    @Synchronized
    fun all(ctx: Context): List<Note> = runCatching {
        val a = JSONArray(file(ctx).readText())
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Note(o.getLong("id"), o.optString("text"), o.optInt("color", NOTE_COLORS[0]), o.optLong("updated"),
                o.optString("spans"), o.optInt("dir"))
        }.sortedByDescending { it.updated }
    }.getOrDefault(emptyList())

    fun get(ctx: Context, id: Long) = all(ctx).firstOrNull { it.id == id }

    @Synchronized
    private fun saveAll(ctx: Context, notes: List<Note>) {
        val a = JSONArray()
        notes.forEach {
            a.put(JSONObject().put("id", it.id).put("text", it.text).put("color", it.color).put("updated", it.updated)
                .put("spans", it.spans).put("dir", it.dir))
        }
        val tmp = File(ctx.filesDir, "notes.json.tmp")
        tmp.writeText(a.toString())
        tmp.renameTo(file(ctx))
    }

    fun save(ctx: Context, note: Note): Note {
        val n = note.copy(updated = System.currentTimeMillis())
        saveAll(ctx, all(ctx).filter { it.id != n.id } + n)
        NoteWidget.refresh(ctx)
        return n
    }

    fun new(ctx: Context, color: Int = NOTE_COLORS[0]) = save(ctx, Note(System.currentTimeMillis(), "", color, 0))

    fun delete(ctx: Context, id: Long) {
        saveAll(ctx, all(ctx).filter { it.id != id })
        NoteWidget.refresh(ctx)
    }

    fun widgetNote(ctx: Context, widgetId: Int): Long = prefs(ctx).getLong("w$widgetId", -1)
    fun setWidgetNote(ctx: Context, widgetId: Int, noteId: Long) = prefs(ctx).edit().putLong("w$widgetId", noteId).apply()
    fun forgetWidget(ctx: Context, widgetId: Int) = prefs(ctx).edit().remove("w$widgetId").apply()
}

/** The home-screen widget: shows a note; tap it to edit. */
class NoteWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = ids.forEach { draw(ctx, mgr, it) }

    override fun onDeleted(ctx: Context, ids: IntArray) = ids.forEach { Notes.forgetWidget(ctx, it) }

    companion object {
        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            mgr.getAppWidgetIds(ComponentName(ctx, NoteWidget::class.java)).forEach { draw(ctx, mgr, it) }
        }

        fun draw(ctx: Context, mgr: AppWidgetManager, widgetId: Int) {
            val note = Notes.get(ctx, Notes.widgetNote(ctx, widgetId))
            val v = RemoteViews(ctx.packageName, R.layout.widget_note)
            if (note == null) {
                v.setTextViewText(R.id.note_title, "Sticky note")
                v.setTextViewText(R.id.note_text, "Tap to write")
            } else {
                // the first line is the title; bold, ticks, numbers and direction as in the note
                val all = NoteFormat.styled(note.text, note.spans, note.dir)
                val str = all.toString()
                var a = 0
                while (a < str.length && str[a].isWhitespace()) a++
                val nl = str.indexOf('\n', a).let { if (it < 0) str.length else it }
                v.setTextViewText(R.id.note_title, if (a < nl) all.subSequence(a, nl) else "Note")
                var b = nl
                while (b < str.length && str[b].isWhitespace() && str[b] != '\u200F' && str[b] != '\u200E') b++
                v.setTextViewText(R.id.note_text, if (b < str.length) all.subSequence(b, str.length) else "")
            }
            val color = note?.color ?: NOTE_COLORS[0]
            if (android.os.Build.VERSION.SDK_INT >= 31)          // keeps the rounded corners
                v.setColorStateList(R.id.note_root, "setBackgroundTintList", android.content.res.ColorStateList.valueOf(color))
            else v.setInt(R.id.note_root, "setBackgroundColor", color)
            val open = Intent(ctx, NoteActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                .putExtra(NoteActivity.EXTRA_NOTE, note?.id ?: -1L)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            v.setOnClickPendingIntent(R.id.note_root, PendingIntent.getActivity(ctx, widgetId, open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
            mgr.updateAppWidget(widgetId, v)
        }
    }
}
