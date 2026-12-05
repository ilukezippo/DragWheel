package io.github.ilukezippo.dragwheel.ui

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.StickyNote2
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.SdCard
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.ilukezippo.dragwheel.Done
import io.github.ilukezippo.dragwheel.Src
import io.github.ilukezippo.dragwheel.Storage
import io.github.ilukezippo.dragwheel.humanSize
import io.github.ilukezippo.dragwheel.mimeOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Files copied or cut, waiting to be pasted in another folder (kept while you move around the app). */
object Clipboard {
    var files by mutableStateOf<List<File>>(emptyList())
    var cut by mutableStateOf(false)
}

object Prefs {
    var showHidden by mutableStateOf(false)
    var sort by mutableStateOf(Storage.Sort.NAME)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun BrowserScreen(
    dir: File?,
    jobs: Jobs,
    go: (File?) -> Unit,
    up: () -> Unit,
    openFiles: (List<Src>) -> Unit,
    openTools: (List<Src>) -> Unit,
    open: (Screen) -> Unit,
    runner: ToolRunner,
    run: (String, suspend ((Float) -> Unit) -> Done) -> Unit,
) {
    val ctx = LocalContext.current
    var files by remember(dir) { mutableStateOf<List<File>?>(null) }
    val selected = remember(dir) { mutableStateListOf<File>() }
    var searching by rememberSaveable(dir) { mutableStateOf(false) }
    var query by rememberSaveable(dir) { mutableStateOf("") }
    var results by remember(dir) { mutableStateOf<List<File>?>(null) }
    var menu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<String?>(null) }      // "rename", "newfolder", "delete", "details"
    var wheelFor by remember { mutableStateOf<List<File>?>(null) }      // the wheel for the selected files
    var details by remember { mutableStateOf<Src?>(null) }

    LaunchedEffect(dir, jobs.changed, Prefs.showHidden, Prefs.sort) {
        files = withContext(Dispatchers.IO) {
            if (dir == null) Storage.recent(ctx) else Storage.list(dir, Prefs.showHidden, Prefs.sort)
        }
        selected.retainAll { it.exists() }
    }
    LaunchedEffect(query, searching) {
        results = if (searching && query.length >= 2) withContext(Dispatchers.IO) {
            Storage.search(dir ?: Storage.internal, query, Prefs.showHidden)
        } else null
    }

    BackHandler(enabled = selected.isNotEmpty() || searching) {
        if (selected.isNotEmpty()) selected.clear() else { searching = false; query = "" }
    }

    val press = remember { mutableMapOf<String, Offset>() }
    val rowPos = remember { mutableMapOf<String, Offset>() }

    fun openFile(f: File) {
        if (selected.isNotEmpty()) { if (!selected.remove(f)) selected += f; return }
        if (f.isDirectory) go(f) else openFiles(listOf(Src.OnDisk(f)))
    }

    Scaffold(
        topBar = {
            when {
                selected.isNotEmpty() -> TopAppBar(
                    title = { Text("${selected.size} selected") },
                    navigationIcon = { IconButton(onClick = { selected.clear() }) { Icon(Icons.Default.Close, "Cancel") } },
                    actions = {
                        val all = (results ?: files).orEmpty()
                        TextButton(onClick = {
                            if (selected.size == all.size) selected.clear() else { selected.clear(); selected += all }
                        }) { Text(if (selected.size == all.size) "Select none" else "Select all") }
                        IconButton(onClick = { wheelFor = selected.toList() }) { Icon(Icons.Default.DonutLarge, "Wheel") }
                    },
                )
                searching -> TopAppBar(
                    title = {
                        TextField(
                            value = query, onValueChange = { query = it }, singleLine = true,
                            placeholder = { Text("Search ${dir?.name ?: "this phone"}") },
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    },
                    navigationIcon = { IconButton(onClick = { searching = false; query = "" }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                )
                else -> TopAppBar(
                    title = {
                        Column {
                            Text(dir?.let { if (it == Storage.internal) "Internal storage" else it.name } ?: "DragWheel",
                                maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                            dir?.let {
                                Text(it.path.removePrefix(Storage.internal.path).ifEmpty { "/" },
                                    style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    },
                    navigationIcon = {
                        if (dir != null) IconButton(onClick = up) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                    },
                    actions = {
                        IconButton(onClick = { searching = true }) { Icon(Icons.Default.Search, "Search") }
                        if (dir != null) Box {
                            IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Sort") }
                            DropdownMenu(sortMenu, { sortMenu = false }) {
                                Storage.Sort.entries.forEach { s ->
                                    DropdownMenuItem(
                                        text = { Text(s.name.lowercase().replaceFirstChar { it.uppercase() }) },
                                        onClick = { Prefs.sort = s; sortMenu = false },
                                        leadingIcon = { if (Prefs.sort == s) Icon(Icons.Outlined.AutoAwesome, null) },
                                    )
                                }
                            }
                        }
                        Box {
                            IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                            DropdownMenu(menu, { menu = false }) {
                                if (dir != null) DropdownMenuItem(text = { Text("New folder") }, onClick = { menu = false; dialog = "newfolder" })
                                DropdownMenuItem(
                                    text = { Text(if (Prefs.showHidden) "Hide hidden files" else "Show hidden files") },
                                    onClick = { Prefs.showHidden = !Prefs.showHidden; menu = false },
                                )
                                DropdownMenuItem(text = { Text("Home") }, onClick = { menu = false; go(null) })
                                DropdownMenuItem(text = { Text("Settings") }, onClick = { menu = false; open(Screen.Settings) })
                            }
                        }
                    },
                )
            }
        },
        bottomBar = {
            when {
                selected.isNotEmpty() -> Row(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant).navigationBarsPadding().padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    BarButton(Icons.Default.ContentCopy, "Copy") { Clipboard.files = selected.toList(); Clipboard.cut = false; selected.clear() }
                    BarButton(Icons.Default.ContentCut, "Move") { Clipboard.files = selected.toList(); Clipboard.cut = true; selected.clear() }
                    BarButton(Icons.Default.Share, "Share") {
                        val fs = selected.filter { it.isFile }
                        if (fs.isNotEmpty()) Storage.share(ctx, fs.map { Storage.uriFor(ctx, it) },
                            if (fs.size == 1) mimeOf(fs[0].name) else "*/*")
                    }
                    if (selected.size == 1) BarButton(Icons.Default.DriveFileRenameOutline, "Rename") { dialog = "rename" }
                    BarButton(Icons.Default.Delete, "Delete") { dialog = "delete" }
                    BarButton(Icons.Outlined.AutoAwesome, "Tools") { openTools(selected.map { Src.OnDisk(it) }); selected.clear() }
                }
                Clipboard.files.isNotEmpty() && dir != null -> BottomAppBar {
                    Text(
                        "${if (Clipboard.cut) "Move" else "Copy"} ${Clipboard.files.size} item${if (Clipboard.files.size > 1) "s" else ""} here?",
                        Modifier.weight(1f).padding(start = 16.dp),
                    )
                    TextButton(onClick = { Clipboard.files = emptyList() }) { Text("Cancel") }
                    TextButton(onClick = {
                        val list = Clipboard.files
                        val cut = Clipboard.cut
                        Clipboard.files = emptyList()
                        run(if (cut) "Moving…" else "Copying…") { p ->
                            val outs = list.mapIndexed { i, f ->
                                p(i.toFloat() / list.size)
                                val t = if (cut) Storage.move(f, dir) else Storage.copy(f, dir)
                                Storage.scan(ctx, t)
                                Storage.Output(t.name, t, null)
                            }
                            Done(outs)
                        }
                    }) { Icon(Icons.Default.ContentPaste, null); Spacer(Modifier.width(6.dp)); Text("Paste") }
                }
            }
        },
    ) { pad ->
        val shown = results ?: files
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(top = pad.calculateTopPadding(), bottom = pad.calculateBottomPadding() + 16.dp)) {
            if (dir == null && results == null) {
                item { StartHeader(go, open) }
                if (!shown.isNullOrEmpty()) item {
                    Text("Recent", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp))
                }
            }
            if (shown == null) item { LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp)) }
            else if (shown.isEmpty()) item {
                Text(if (results != null) "Nothing found" else if (dir != null) "This folder is empty" else "",
                    Modifier.fillMaxWidth().padding(32.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(shown.orEmpty(), key = { it.path }) { f ->
                FileRow(
                    f, checked = f in selected, selecting = selected.isNotEmpty(), showPath = results != null || dir == null,
                    modifier = Modifier.combinedClickable(
                        onClick = { openFile(f) },
                        onLongClick = { if (!selected.remove(f)) selected += f },
                    ).pointerInput(f) {
                        awaitEachGesture { val d = awaitFirstDown(requireUnconsumed = false); press[f.path] = rowPos[f.path].let { (it ?: Offset.Zero) + d.position } }
                    }.onGloballyPositioned { rowPos[f.path] = it.positionInRoot() },
                )
            }
        }
    }

    wheelFor?.let { list ->
        val srcs = list.map { Src.OnDisk(it) as Src }
        val f = list.singleOrNull()
        val tools = remember(list) {
            if (list.any { it.isDirectory }) toolsFor(ctx, srcs).filter { it.group == "Archive" } else toolsFor(ctx, srcs)
        }
        val files = list.filter { it.isFile }
        WheelOverlay(null, f?.name ?: "${list.size} selected", wheelSlices(
            tools, { selected.clear(); runner.use(it, open) },
            open = f?.let { { selected.clear(); openFile(it) } },
            share = { if (files.isNotEmpty()) Storage.share(ctx, files.map { Storage.uriFor(ctx, it) }, if (files.size == 1) mimeOf(files[0].name) else "*/*") },
            openWith = if (f != null && f.isFile) ({ openWith(ctx, Src.OnDisk(f)) }) else null,
            details = if (f != null && f.isFile) ({ details = Src.OnDisk(f) }) else null,
            delete = { dialog = "delete" },
            // a picture or video: open it and float it over your apps
            float = if (f != null && f.isFile && fileKind(f).let { it == io.github.ilukezippo.dragwheel.Kind.IMAGE || it == io.github.ilukezippo.dragwheel.Kind.VIDEO })
                ({ selected.clear(); open(Screen.View(Src.OnDisk(f), float = true)) }) else null,
        ) + (if (f != null) listOf(Slice("Rename", Icons.Default.DriveFileRenameOutline, pick = { dialog = "rename" })) else emptyList()),
            onDismiss = { wheelFor = null })
    }
    details?.let { s -> FileDialogs(listOf(s), "details", jobs, onClose = { details = null }, afterDelete = {}) }

    when (dialog) {
        "newfolder" -> NameDialog("New folder", "", "Create", onDismiss = { dialog = null }) { name ->
            val d = File(dir, name.trim())
            if (name.isNotBlank() && !d.exists() && d.mkdirs()) jobs.changed++ else error("Couldn't create \"$name\"")
            dialog = null
        }
        "rename" -> selected.singleOrNull()?.let { f ->
            NameDialog("Rename", f.name, "Rename", onDismiss = { dialog = null }) { name ->
                val t = Storage.rename(f, name)
                Storage.scan(ctx, f, t)
                selected.clear(); jobs.changed++; dialog = null
            }
        }
        "delete" -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("Delete ${selected.size} item${if (selected.size > 1) "s" else ""}?") },
            text = { Text("They're deleted for good: Android has no Recycle Bin for files.\n\n" +
                selected.take(5).joinToString("\n") { it.name } + if (selected.size > 5) "\n…" else "") },
            confirmButton = {
                TextButton(onClick = {
                    val list = selected.toList()
                    selected.clear(); dialog = null
                    run("Deleting…") { p ->
                        list.forEachIndexed { i, f -> p(i.toFloat() / list.size); f.deleteRecursively() }
                        Storage.scan(ctx, *list.toTypedArray())
                        Done(emptyList(), "Deleted ${list.size} item${if (list.size > 1) "s" else ""}")
                    }
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } },
        )
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.BarButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).clickable(onClick = onClick).padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, Modifier.padding(6.dp))
        Text(label, style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
fun NameDialog(title: String, initial: String, ok: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    var err by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(text, { text = it; err = null }, singleLine = true, isError = err != null,
                supportingText = { err?.let { Text(it) } })
        },
        confirmButton = {
            TextButton(onClick = { runCatching { onOk(text) }.onFailure { err = it.message } }) { Text(ok) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun FileRow(f: File, checked: Boolean, selecting: Boolean, showPath: Boolean, modifier: Modifier) {
    val bg = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else Color.Transparent
    Row(
        modifier.fillMaxWidth().background(bg).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FileThumb(f)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(f.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val info = buildString {
                if (f.isDirectory) {
                    val n = f.list()?.size ?: 0
                    append("$n item${if (n == 1) "" else "s"}")
                } else append(humanSize(f.length()))
                append("  ·  ")
                append(DateUtils.getRelativeTimeSpanString(f.lastModified()))
                if (showPath) { append("  ·  "); append(f.parentFile?.name ?: "") }
            }
            Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        if (selecting) Checkbox(checked = checked, onCheckedChange = null)
    }
}

/** The start page: storages with free space, then the usual folders. */
@Composable
private fun StartHeader(go: (File) -> Unit, open: (Screen) -> Unit) {
    val ctx = LocalContext.current
    val roots = remember { Storage.roots(ctx) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        roots.forEach { r ->
            Card(
                onClick = { go(r.dir) },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (r.dir == Storage.internal) Icons.Outlined.PhoneAndroid else Icons.Outlined.SdCard, null,
                        tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(r.name, fontWeight = FontWeight.SemiBold)
                        if (r.total > 0) {
                            Spacer(Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { 1f - r.free.toFloat() / r.total }, modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text("${humanSize(r.free)} free of ${humanSize(r.total)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Storage.quickAccess().forEach { (name, d) ->
                AssistChip(onClick = { go(d) }, label = { Text(name) }, leadingIcon = { Icon(Icons.Outlined.Folder, null) })
            }
        }
        // the Windows app's extras
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                Triple("Scan QR", Icons.Default.QrCodeScanner, Screen.QrScan),
                Triple("Make QR", Icons.Default.QrCode2, Screen.QrMake),
                Triple("Sticky notes", Icons.Default.StickyNote2, Screen.Notes),
            ).forEach { (label, icon, screen) ->
                Card(onClick = { open(screen) }, shape = RoundedCornerShape(16.dp), modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(6.dp))
                        Text(label, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}
