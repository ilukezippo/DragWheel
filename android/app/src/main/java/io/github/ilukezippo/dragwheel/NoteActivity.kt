package io.github.ilukezippo.dragwheel

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.ilukezippo.dragwheel.ui.DragWheelTheme
import io.github.ilukezippo.dragwheel.ui.NoteEditor
import io.github.ilukezippo.dragwheel.ui.NotePicker

/**
 * A sticky note from the home screen: adding the widget picks (or starts) the note it shows;
 * tapping the widget opens the note to edit.
 */
class NoteActivity : ComponentActivity() {
    companion object { const val EXTRA_NOTE = "note" }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        val configuring = intent.action == AppWidgetManager.ACTION_APPWIDGET_CONFIGURE
        setResult(Activity.RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        val noteId = intent.getLongExtra(EXTRA_NOTE, -1L)

        fun show(id: Long) {
            if (widgetId != AppWidgetManager.INVALID_APPWIDGET_ID) {
                Notes.setWidgetNote(this, widgetId, id)
                NoteWidget.draw(this, AppWidgetManager.getInstance(this), widgetId)
                setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
            }
            setContent { DragWheelTheme { NoteEditor(id, onClose = { finish() }) } }
        }

        when {
            configuring -> setContent {
                DragWheelTheme { NotePicker(onPick = { show(it) }, onNew = { show(Notes.new(this).id) }, onCancel = { finish() }) }
            }
            noteId >= 0 && Notes.get(this, noteId) != null -> show(noteId)
            else -> show(Notes.new(this).id)         // the widget's note was deleted: a new one
        }
    }
}
