package io.github.ilukezippo.dragwheel.ui

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import androidx.compose.foundation.background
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

/** Write a note; it saves as you type (and its widgets update). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditor(id: Long, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val start = remember { Notes.get(ctx, id) ?: Note(id, "", NOTE_COLORS[0], 0) }
    var text by remember { mutableStateOf(start.text) }
    var color by remember { mutableStateOf(start.color) }
    var deleted by remember { mutableStateOf(false) }
    LaunchedEffect(text, color) {
        delay(400)
        if (!deleted) Notes.save(ctx, start.copy(text = text, color = color))
    }
    DisposableEffect(Unit) {
        onDispose {
            if (deleted) return@onDispose
            if (text.isBlank()) Notes.delete(ctx, id) else Notes.save(ctx, start.copy(text = text, color = color))
        }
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
        TextField(
            value = text, onValueChange = { text = it },
            placeholder = { Text("Write here…", color = Color(0x88000000)) },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                focusedTextColor = Ink, unfocusedTextColor = Ink, cursorColor = Ink,
                focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
            ),
            textStyle = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.fillMaxSize().padding(pad).imePadding(),
        )
    }
}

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
