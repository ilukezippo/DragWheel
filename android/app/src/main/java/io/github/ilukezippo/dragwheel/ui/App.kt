package io.github.ilukezippo.dragwheel.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.ilukezippo.dragwheel.Done
import io.github.ilukezippo.dragwheel.R
import io.github.ilukezippo.dragwheel.Src
import io.github.ilukezippo.dragwheel.Storage
import io.github.ilukezippo.dragwheel.mimeOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** One place in the app: the file list, what to do with some files, or the crop & resize editor. */
sealed class Screen {
    data class Browse(val dir: File?) : Screen()          // null: the start page (storages, quick access, recent)
    data class Files(val items: List<Src>) : Screen()
    data class Crop(val item: Src) : Screen()
    data class PdfPages(val item: Src) : Screen()
    data class PdfSign(val item: Src) : Screen()
    data class View(val item: Src, val wheel: Boolean = false, val float: Boolean = false) : Screen()   // a file opened: picture, video, music, PDF, text
    data class Sound(val item: Src) : Screen()
    data object QrScan : Screen()
    data object QrMake : Screen()
    data object Notes : Screen()
    data object Settings : Screen()
    data class Note(val id: Long) : Screen()
    data class Trim(val item: Src) : Screen()
    data class Meta(val item: Src) : Screen()
    data class Link(val url: String) : Screen()            // a shared link: YouTube or a video link plays floating
}

/** Files DragWheel shows itself; anything else opens on its tools page. */
fun viewable(s: Src) = s.kind in setOf(io.github.ilukezippo.dragwheel.Kind.IMAGE, io.github.ilukezippo.dragwheel.Kind.VIDEO,
    io.github.ilukezippo.dragwheel.Kind.AUDIO, io.github.ilukezippo.dragwheel.Kind.PDF, io.github.ilukezippo.dragwheel.Kind.TEXT)

fun screenFor(items: List<Src>, wheel: Boolean = false): Screen =
    items.singleOrNull()?.takeIf { viewable(it) }?.let { Screen.View(it, wheel) } ?: Screen.Files(items)

/** A tool running: its name and progress, shown over everything until it's done. */
class Jobs {
    var running by mutableStateOf<String?>(null)
    var progress by mutableStateOf(0f)
    var done by mutableStateOf<Done?>(null)
    var error by mutableStateOf<String?>(null)
    var changed by mutableStateOf(0)                      // bumps when files changed: lists reload
}

@Composable
fun App(opened: List<Src>?, onClose: (() -> Unit)?, first: Screen? = null) {
    val ctx = LocalContext.current
    val stack = remember {
        mutableStateListOf<Screen>(first ?: if (opened != null) screenFor(opened, wheel = true) else Screen.Browse(null))
    }
    val jobs = remember { Jobs() }
    val scope = rememberCoroutineScope()

    var access by remember { mutableStateOf(Storage.hasAccess(ctx)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {            // back from Settings: see if all-files access was given
        val obs = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_RESUME) access = Storage.hasAccess(ctx) }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs) }
    }

    fun run(label: String, work: suspend ((Float) -> Unit) -> Done) {
        jobs.running = label
        jobs.progress = 0f
        scope.launch {
            try {
                val d = withContext(Dispatchers.IO) { work { p -> jobs.progress = p } }
                jobs.done = d
                io.github.ilukezippo.dragwheel.Sounds.finished(ctx)
            } catch (t: Throwable) {
                jobs.error = t.message ?: t.javaClass.simpleName
                io.github.ilukezippo.dragwheel.Sounds.finished(ctx)
            } finally {
                jobs.running = null
                jobs.changed++
            }
        }
    }

    val runner = remember { ToolRunner(::run) }
    BackHandler(enabled = stack.size > 1) { stack.removeAt(stack.lastIndex) }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val top = stack.last()
        if (opened == null && first !is Screen.Link && !access) {
            AccessScreen()
        } else when (top) {
            is Screen.Browse -> BrowserScreen(
                dir = top.dir,
                jobs = jobs,
                go = { d -> if (d == null) { stack.clear(); stack += Screen.Browse(null) } else stack += Screen.Browse(d) },
                up = { if (stack.size > 1) stack.removeAt(stack.lastIndex) },
                openFiles = { stack += screenFor(it) },
                openTools = { stack += Screen.Files(it) },
                open = { stack += it },
                runner = runner,
                run = ::run,
            )
            is Screen.Files -> FilesScreen(
                items = top.items,
                jobs = jobs,
                back = { if (stack.size > 1) stack.removeAt(stack.lastIndex) else onClose?.invoke() },
                open = { stack += it },
                runner = runner,
            )
            is Screen.View -> ViewerScreen(
                item = top.item,
                jobs = jobs,
                back = { if (stack.size > 1) stack.removeAt(stack.lastIndex) else onClose?.invoke() },
                open = { stack += it },
                runner = runner,
                wheelFirst = top.wheel,
                floatFirst = top.float,
            )
            is Screen.Link -> LinkScreen(top.url, back = { if (stack.size > 1) stack.removeAt(stack.lastIndex) else onClose?.invoke() })
            Screen.QrScan -> QrScanScreen(back = { stack.removeAt(stack.lastIndex) })
            Screen.QrMake -> QrMakeScreen(back = { stack.removeAt(stack.lastIndex) }, run = ::run)
            Screen.Settings -> SettingsScreen(back = { stack.removeAt(stack.lastIndex) })
            Screen.Notes -> NotesScreen(back = { stack.removeAt(stack.lastIndex) }, edit = { stack += Screen.Note(it) })
            is Screen.Note -> NoteEditor(top.id, onClose = { stack.removeAt(stack.lastIndex) })
            is Screen.Sound -> SoundScreen(top.item, back = { stack.removeAt(stack.lastIndex) }, run = ::run)
            is Screen.Trim -> TrimScreen(top.item, back = { stack.removeAt(stack.lastIndex) }, run = ::run)
            is Screen.Meta -> MetaScreen(top.item, back = { stack.removeAt(stack.lastIndex) }, run = ::run)
            is Screen.PdfPages -> PdfPagesScreen(top.item, back = { stack.removeAt(stack.lastIndex) }, run = ::run)
            is Screen.PdfSign -> PdfSignScreen(top.item, back = { stack.removeAt(stack.lastIndex) }, run = ::run)
            is Screen.Crop -> CropScreen(
                item = top.item,
                back = { stack.removeAt(stack.lastIndex) },
                run = { label, work -> run(label, work); stack.removeAt(stack.lastIndex) },
            )
        }
    }

    runner.Dialogs()
    jobs.running?.let { label ->
        AlertDialog(
            onDismissRequest = {},
            confirmButton = {},
            title = { Text(label) },
            text = { LinearProgressIndicator(progress = { jobs.progress }, modifier = Modifier.fillMaxWidth()) },
        )
    }
    jobs.error?.let { msg ->
        AlertDialog(
            onDismissRequest = { jobs.error = null },
            confirmButton = { TextButton(onClick = { jobs.error = null }) { Text("OK") } },
            title = { Text("That didn't work") },
            text = { Text(msg) },
        )
    }
    jobs.done?.let { d -> DoneDialog(d, onDismiss = { jobs.done = null }, showFolder = { dir ->
        jobs.done = null
        if (opened == null) stack += Screen.Browse(dir) else {
            ctx.startActivity(Intent(ctx, io.github.ilukezippo.dragwheel.MainActivity::class.java))
        }
    }) }
}

@Composable
private fun DoneDialog(d: Done, onDismiss: () -> Unit, showFolder: (File) -> Unit) {
    val ctx = LocalContext.current
    val first = d.outputs.firstOrNull()
    val where = first?.where ?: ""
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(when (d.outputs.size) { 0 -> d.note ?: "Done"; 1 -> "Saved"; else -> "Saved ${d.outputs.size} files" }) },
        text = {
            Column {
                d.outputs.take(4).forEach { Text(it.name, fontWeight = FontWeight.Medium) }
                if (d.outputs.size > 4) Text("and ${d.outputs.size - 4} more")
                Spacer(Modifier.height(6.dp))
                if (first != null) Text("in $where", style = MaterialTheme.typography.bodySmall)
                if (first != null) d.note?.let { Spacer(Modifier.height(6.dp)); Text(it, color = MaterialTheme.colorScheme.primary) }
            }
        },
        confirmButton = {
            Row {
                if (first != null) {
                    TextButton(onClick = {
                        val uris = d.outputs.mapNotNull { o -> o.uri ?: o.file?.takeIf { it.isFile }?.let { Storage.uriFor(ctx, it) } }
                        if (uris.isNotEmpty()) Storage.share(ctx, uris, if (uris.size == 1) mimeOf(first.name) else "*/*")
                    }) { Text("Share") }
                    TextButton(onClick = {
                        val f = first.file
                        val uri = first.uri ?: f?.takeIf { it.isFile }?.let { Storage.uriFor(ctx, it) }
                        when {
                            f != null && f.isDirectory -> showFolder(f)
                            uri != null -> runCatching { Storage.openWith(ctx, uri, mimeOf(first.name)) }
                                .onFailure { Toast.makeText(ctx, "No app can open this", Toast.LENGTH_SHORT).show() }
                        }
                    }) { Text("Open") }
                }
                TextButton(onClick = onDismiss) { Text("Done") }
            }
        },
        dismissButton = {
            val f = first?.file
            val dir = if (f != null && f.isDirectory) f else f?.parentFile
            if (dir != null) TextButton(onClick = { showFolder(dir) }) { Text("Show in folder") }
        },
    )
}

/** First start: a file manager needs to see all files. */
@Composable
private fun AccessScreen() {
    val ctx = LocalContext.current
    val legacy = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // (the launcher icon is an adaptive icon, which Compose can't draw: its picture layer on its colour)
        Box(Modifier.size(96.dp).clip(RoundedCornerShape(24.dp)).background(Color(0xFF26272C))) {
            Image(painterResource(R.drawable.ic_launcher_fg), null, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(20.dp))
        Text("DragWheel", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(12.dp))
        Text(
            "To show and convert your files, DragWheel needs access to all files on this phone. " +
                "Everything stays on your phone: nothing is uploaded.",
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(24.dp))
        Button(onClick = {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val i = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${ctx.packageName}"))
                runCatching { ctx.startActivity(i) }
                    .onFailure { ctx.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
            } else {
                legacy.launch(arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE,
                    android.Manifest.permission.WRITE_EXTERNAL_STORAGE))
            }
        }) { Text("Allow access") }
    }
}
