package io.github.ilukezippo.dragwheel.ui

import android.annotation.SuppressLint
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatTextdirectionLToR
import androidx.compose.material.icons.filled.FormatTextdirectionRToL
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.TextDecrease
import androidx.compose.material.icons.filled.TextIncrease
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.viewinterop.AndroidView
import io.github.ilukezippo.dragwheel.NoteFormat
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ilukezippo.dragwheel.NOTE_COLORS
import io.github.ilukezippo.dragwheel.Note
import io.github.ilukezippo.dragwheel.NoteWidget
import io.github.ilukezippo.dragwheel.Notes
import kotlinx.coroutines.delay

private val Ink = Color(0xDD000000)

/** All notes as coloured cards; + makes a new one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesScreen(back: () -> Unit, edit: (Long) -> Unit) {
    val ctx = LocalContext.current
    var notes by remember { mutableStateOf(Notes.all(ctx)) }
    LaunchedEffect(Unit) { notes = Notes.all(ctx) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sticky notes") },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = {                     // put a note on the home screen
                        val mgr = AppWidgetManager.getInstance(ctx)
                        if (mgr.isRequestPinAppWidgetSupported)
                            mgr.requestPinAppWidget(ComponentName(ctx, NoteWidget::class.java), null, null)
                    }) { Icon(Icons.Default.Widgets, "Add to home screen") }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { edit(Notes.new(ctx).id) }, containerColor = Orange) { Icon(Icons.Default.Add, "New note") }
        },
    ) { pad ->
        if (notes.isEmpty()) Text(
            "No notes yet. Tap + to write one, or add the Sticky note widget to your home screen.",
            Modifier.padding(pad).padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LazyVerticalGrid(GridCells.Adaptive(160.dp), Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(notes, key = { it.id }) { n -> NoteCard(n) { edit(n.id) } }
        }
    }
}

@Composable
private fun NoteCard(n: Note, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().heightIn(min = 120.dp).clip(RoundedCornerShape(16.dp)).background(Color(n.color))
            .clickable(onClick = onClick).padding(12.dp),
    ) {
        Text(n.title, color = Ink, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(n.body, color = Ink, maxLines = 6, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
    }
}

/** The note's text box: Android's own editor, which can hold bold, underline… on parts of the text. */
@SuppressLint("ViewConstructor")
private class NoteEditText(ctx: android.content.Context, val onSel: () -> Unit) : android.widget.EditText(ctx) {
    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        @Suppress("SENSELESS_COMPARISON") if (onSel != null) onSel()
    }
}

/** Write a note; it saves as you type (and its widgets update). Format bar: B I U S, size, lists, direction. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditor(id: Long, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val start = remember { Notes.get(ctx, id) ?: Note(id, "", NOTE_COLORS[0], 0) }
    var color by remember { mutableStateOf(start.color) }
    var dir by remember { mutableIntStateOf(start.dir) }
    var deleted by remember { mutableStateOf(false) }
    var version by remember { mutableIntStateOf(0) }          // the text or its styles changed: save soon
    var sel by remember { mutableIntStateOf(0) }              // the selection moved: the B I U buttons light up
    val box = remember {
        NoteEditText(ctx) { sel++ }.apply {
            background = null
            setTextColor(0xDD000000.toInt())
            setHintTextColor(0x88000000.toInt())
            hint = "Write here…"
            textSize = 17f
            gravity = android.view.Gravity.TOP or android.view.Gravity.START
            val p = (16 * resources.displayMetrics.density).toInt()
            setPadding(p, p / 2, p, p)
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = false
            val sp = android.text.SpannableStringBuilder(start.text)
            NoteFormat.apply(sp, start.spans)
            setText(sp, android.widget.TextView.BufferType.EDITABLE)
        }
    }
    fun styles(): Note = start.copy(text = box.text.toString(), color = color, spans = NoteFormat.save(box.text), dir = dir)
    // the direction: automatic (each line by its first letter), right to left, or left to right
    LaunchedEffect(dir) {
        box.textDirection = when (dir) { 1 -> android.view.View.TEXT_DIRECTION_RTL; 2 -> android.view.View.TEXT_DIRECTION_LTR
            else -> android.view.View.TEXT_DIRECTION_FIRST_STRONG }
        box.textAlignment = android.view.View.TEXT_ALIGNMENT_TEXT_START
    }
    DisposableEffect(box) {
        var busy = false
        var enterAt = -1
        val w = object : android.text.TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
            override fun onTextChanged(s: CharSequence?, st: Int, before: Int, count: Int) {
                // one new line typed (some keyboards send it together with the word before it)
                if (!busy && s != null && count - before == 1 && count >= 1 && st + count <= s.length && s[st + count - 1] == '\n')
                    enterAt = st + count
            }
            override fun afterTextChanged(e: android.text.Editable) {
                if (!busy && enterAt >= 0) {                     // Enter in a list: the next ☐ / 2. comes by itself
                    busy = true
                    val at = enterAt; enterAt = -1
                    val cur = NoteFormat.newLine(e, at)
                    box.setSelection(cur.coerceIn(0, e.length))
                    busy = false
                }
                version++
            }
        }
        box.addTextChangedListener(w)
        // a tap on ☐ ticks it, a tap on ○ picks it
        box.setOnTouchListener { v, ev ->
            if (ev.action == android.view.MotionEvent.ACTION_UP) {
                val off = box.getOffsetForPosition(ev.x, ev.y)
                if (off >= 0 && NoteFormat.tap(box.text, off)) { version++; v.performClick(); return@setOnTouchListener true }
            }
            false
        }
        onDispose { box.removeTextChangedListener(w) }
    }
    LaunchedEffect(version, color, dir) {
        delay(400)
        if (!deleted) Notes.save(ctx, styles())
    }
    DisposableEffect(Unit) {
        onDispose {
            if (deleted) return@onDispose
            if (box.text.isBlank()) Notes.delete(ctx, id) else Notes.save(ctx, styles())
        }
    }
    fun restyle(f: (android.text.Editable, Int, Int) -> Unit) {
        val a = box.selectionStart.coerceAtLeast(0); val b = box.selectionEnd.coerceAtLeast(0)
        f(box.text, minOf(a, b), maxOf(a, b))
        box.invalidate(); box.requestLayout()
        version++; sel++
    }
    Scaffold(
        containerColor = Color(color),
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(color), titleContentColor = Ink,
                    navigationIconContentColor = Ink, actionIconContentColor = Ink),
                title = {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        NOTE_COLORS.forEach { c ->
                            Box(Modifier.size(26.dp).clip(CircleShape).background(Color(c))
                                .border(if (c == color) 2.dp else 1.dp, if (c == color) Ink else Color(0x33000000), CircleShape)
                                .clickable { color = c })
                        }
                    }
                },
                navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Done") } },
                actions = {
                    IconButton(onClick = { deleted = true; Notes.delete(ctx, id); onClose() }) { Icon(Icons.Default.Delete, "Delete note") }
                },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).imePadding()) {
            AndroidView(factory = { box }, modifier = Modifier.weight(1f).fillMaxWidth())
            // the format bar, above the keyboard
            @Suppress("UNUSED_EXPRESSION") sel
            val t = box.text
            val a = minOf(box.selectionStart, box.selectionEnd).coerceAtLeast(0)
            val b = maxOf(box.selectionStart, box.selectionEnd).coerceAtLeast(0)
            Row(
                Modifier.fillMaxWidth().background(Color(0x14000000)).horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FmtButton(Icons.Default.FormatBold, "Bold", NoteFormat.has(t, NoteFormat.Style.BOLD, a, b)) {
                    restyle { e, x, y -> NoteFormat.toggle(e, NoteFormat.Style.BOLD, x, y) } }
                FmtButton(Icons.Default.FormatItalic, "Italic", NoteFormat.has(t, NoteFormat.Style.ITALIC, a, b)) {
                    restyle { e, x, y -> NoteFormat.toggle(e, NoteFormat.Style.ITALIC, x, y) } }
                FmtButton(Icons.Default.FormatUnderlined, "Underline", NoteFormat.has(t, NoteFormat.Style.UNDERLINE, a, b)) {
                    restyle { e, x, y -> NoteFormat.toggle(e, NoteFormat.Style.UNDERLINE, x, y) } }
                FmtButton(Icons.Default.FormatStrikethrough, "Strikethrough", NoteFormat.has(t, NoteFormat.Style.STRIKE, a, b)) {
                    restyle { e, x, y -> NoteFormat.toggle(e, NoteFormat.Style.STRIKE, x, y) } }
                FmtButton(Icons.Default.TextIncrease, "Bigger text", false) { restyle { e, x, y -> NoteFormat.size(e, x, y, true) } }
                FmtButton(Icons.Default.TextDecrease, "Smaller text", false) { restyle { e, x, y -> NoteFormat.size(e, x, y, false) } }
                FmtDivider()
                FmtButton(Icons.Default.CheckBox, "Checklist", false) {
                    restyle { e, x, y -> NoteFormat.toggleList(e, x, y, NoteFormat.Kind.CHECK) } }
                FmtButton(Icons.Default.RadioButtonChecked, "Choices", false) {
                    restyle { e, x, y -> NoteFormat.toggleList(e, x, y, NoteFormat.Kind.RADIO) } }
                FmtButton(Icons.AutoMirrored.Filled.FormatListBulleted, "Bullets", false) {
                    restyle { e, x, y -> NoteFormat.toggleList(e, x, y, NoteFormat.Kind.BULLET) } }
                FmtButton(Icons.Default.FormatListNumbered, "Numbering", false) {
                    restyle { e, x, y -> NoteFormat.toggleList(e, x, y, NoteFormat.Kind.NUMBER) } }
                FmtDivider()
                FmtButton(Icons.Default.FormatTextdirectionRToL, "Right to left", dir == 1) { dir = if (dir == 1) 0 else 1 }
                FmtButton(Icons.Default.FormatTextdirectionLToR, "Left to right", dir == 2) { dir = if (dir == 2) 0 else 2 }
            }
        }
    }
}

@Composable
private fun FmtButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, on: Boolean, click: () -> Unit) {
    IconButton(onClick = click, modifier = Modifier.size(44.dp)
        .then(if (on) Modifier.padding(4.dp).clip(RoundedCornerShape(10.dp)).background(Color(0x26000000)) else Modifier)) {
        Icon(icon, label, tint = Ink)
    }
}

@Composable
private fun FmtDivider() = Box(Modifier.padding(horizontal = 4.dp).size(width = 1.dp, height = 24.dp).background(Color(0x33000000)))

/** Adding the widget: which note should it show? */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotePicker(onPick: (Long) -> Unit, onNew: () -> Unit, onCancel: () -> Unit) {
    val ctx = LocalContext.current
    val notes = remember { Notes.all(ctx) }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Which note?") }, actions = { TextButton(onClick = onCancel) { Text("Cancel") } })
    }) { pad ->
        LazyVerticalGrid(GridCells.Adaptive(160.dp), Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item {
                Box(Modifier.fillMaxWidth().heightIn(min = 120.dp).clip(RoundedCornerShape(16.dp))
                    .border(2.dp, Orange, RoundedCornerShape(16.dp)).clickable(onClick = onNew).padding(12.dp)) {
                    Text("+ New note", color = Orange, fontWeight = FontWeight.Bold)
                }
            }
            items(notes, key = { it.id }) { n -> NoteCard(n) { onPick(n.id) } }
        }
    }
}
