package io.github.ilukezippo.dragwheel.ui

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.media.MediaPlayer
import android.net.Uri
import android.text.format.DateUtils
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.CallSplit
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Transform
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import io.github.ilukezippo.dragwheel.Actions
import io.github.ilukezippo.dragwheel.Done
import io.github.ilukezippo.dragwheel.ImageTools
import io.github.ilukezippo.dragwheel.ImgFormat
import io.github.ilukezippo.dragwheel.Kind
import io.github.ilukezippo.dragwheel.PdfTools
import io.github.ilukezippo.dragwheel.Src
import io.github.ilukezippo.dragwheel.Storage
import io.github.ilukezippo.dragwheel.humanSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

fun Src.uri(ctx: android.content.Context): Uri = when (this) {
    is Src.Shared -> uri
    is Src.OnDisk -> Storage.uriFor(ctx, file)
}

/** What you can do with one or more files: a preview, then the tools that fit them. */
/** The tools page: for several files at once, or a file DragWheel can't show (ZIP, APK…). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FilesScreen(
    items: List<Src>,
    jobs: Jobs,
    back: () -> Unit,
    open: (Screen) -> Unit,
    runner: ToolRunner,
) {
    val ctx = LocalContext.current
    val one = items.singleOrNull()
    val tools = remember(items) { toolsFor(ctx, items) }
    var dialog by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(one?.name ?: "${items.size} files", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (one != null) Preview(one) else Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items.take(5).forEach { FileThumb(null, it, 56.dp) }
                if (items.size > 5) Text("+${items.size - 5}", Modifier.align(Alignment.CenterVertically))
            }
            FileButtons(items, onDetails = { dialog = "details" }, onDelete = { dialog = "delete" })
            tools.groupBy { it.group }.forEach { (group, list) ->
                Section(group) { list.forEach { tool -> Tool(tool.icon, tool.label) { runner.use(tool, open) } } }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
    FileDialogs(items, dialog, jobs, onClose = { dialog = null }, afterDelete = back)
}

/** Open with, Share, Details, Delete. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FileButtons(items: List<Src>, onDetails: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val one = items.singleOrNull()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (one != null) OutlinedButton(onClick = { openWith(ctx, one) }) {
            Icon(Icons.AutoMirrored.Filled.OpenInNew, null); Spacer(Modifier.width(6.dp)); Text("Open with")
        }
        OutlinedButton(onClick = { shareAll(ctx, items) }) { Icon(Icons.Default.Share, null); Spacer(Modifier.width(6.dp)); Text("Share") }
        if (one != null) OutlinedButton(onClick = onDetails) { Icon(Icons.Default.Info, null); Spacer(Modifier.width(6.dp)); Text("Details") }
        if (items.all { it is Src.OnDisk }) OutlinedButton(onClick = onDelete) {
            Icon(Icons.Default.Delete, null); Spacer(Modifier.width(6.dp)); Text("Delete")
        }
    }
}

fun openWith(ctx: android.content.Context, s: Src) {
    runCatching { Storage.openWith(ctx, s.uri(ctx), s.mime) }
        .onFailure { Toast.makeText(ctx, "No app can open this", Toast.LENGTH_SHORT).show() }
}

fun shareAll(ctx: android.content.Context, items: List<Src>) =
    Storage.share(ctx, items.map { it.uri(ctx) }, items.singleOrNull()?.mime ?: "*/*")

/** "details" and "delete" for one or more files. */
@Composable
fun FileDialogs(items: List<Src>, dialog: String?, jobs: Jobs, onClose: () -> Unit, afterDelete: () -> Unit) {
    val ctx = LocalContext.current
    val one = items.singleOrNull()
    when (dialog) {
        "details" -> one?.let { s ->
            var dims by remember { mutableStateOf<Pair<Int, Int>?>(null) }
            var length by remember { mutableStateOf<String?>(null) }
            LaunchedEffect(s) {
                withContext(Dispatchers.IO) {
                    if (s.kind == Kind.IMAGE) dims = ImageTools.size(ctx, s)
                    if (s.kind == Kind.VIDEO || s.kind == Kind.AUDIO) runCatching {
                        val i = io.github.ilukezippo.dragwheel.MediaTools.info(ctx, s)
                        length = DateUtils.formatElapsedTime(i.durationMs / 1000) +
                            if (i.width > 0) "  ·  ${i.width} × ${i.height}" else ""
                    }
                }
            }
            AlertDialog(
                onDismissRequest = onClose,
                confirmButton = { TextButton(onClick = onClose) { Text("OK") } },
                title = { Text("Details") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Detail("Name", s.name)
                        Detail("Size", humanSize(s.size))
                        Detail("Type", s.mime)
                        dims?.let { Detail("Picture", "${it.first} × ${it.second} px") }
                        length?.let { Detail("Length", it) }
                        (s as? Src.OnDisk)?.file?.let { f ->
                            Detail("Modified", DateUtils.formatDateTime(ctx, f.lastModified(),
                                DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_SHOW_YEAR))
                            Detail("Folder", f.parent ?: "")
                        }
                    }
                },
            )
        }
        "delete" -> AlertDialog(
            onDismissRequest = onClose,
            title = { Text("Delete ${if (one != null) "\"${one.name}\"" else "${items.size} files"}?") },
            text = { Text("It's deleted for good: Android has no Recycle Bin for files.") },
            confirmButton = {
                TextButton(onClick = {
                    onClose()
                    val files = items.mapNotNull { (it as? Src.OnDisk)?.file }
                    files.forEach { it.deleteRecursively() }
                    Storage.scan(ctx, *files.toTypedArray())
                    jobs.changed++
                    afterDelete()
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } },
        )
    }
}

@Composable
private fun Detail(k: String, v: String) {
    Column {
        Text(k, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(v)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            content()
        }
    }
}

@Composable
fun Tool(icon: ImageVector, label: String, onClick: () -> Unit) {
    FilledTonalButton(onClick = onClick) {
        Icon(icon, null, Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label)
    }
}

/** A look at the file: the picture, a video or song you can play, a PDF's first page, or a text's start. */
@Composable
fun Preview(s: Src) {
    val ctx = LocalContext.current
    val shape = RoundedCornerShape(16.dp)
    val box = Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
    when (s.kind) {
        Kind.IMAGE -> AsyncImage(
            model = (s as? Src.OnDisk)?.file ?: (s as Src.Shared).uri, contentDescription = s.name,
            contentScale = ContentScale.Fit, modifier = box.heightIn(max = 260.dp),
        )
        Kind.VIDEO -> {
            var playing by remember { mutableStateOf(false) }
            Box(box.aspectRatio(16f / 9f), contentAlignment = Alignment.Center) {
                if (playing) {
                    AndroidView(factory = { c ->
                        VideoView(c).apply {
                            setMediaController(MediaController(c).also { it.setAnchorView(this) })
                            setVideoURI(s.uri(c))
                            setOnPreparedListener { start() }
                        }
                    }, modifier = Modifier.fillMaxSize())
                } else {
                    AsyncImage(model = (s as? Src.OnDisk)?.file ?: (s as Src.Shared).uri, contentDescription = null,
                        contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    PlayButton(false) { playing = true }
                }
            }
        }
        Kind.AUDIO -> {
            val player = remember { MediaPlayer() }
            var playing by remember { mutableStateOf(false) }
            var prepared by remember { mutableStateOf(false) }
            DisposableEffect(s) { onDispose { player.release() } }
            Row(box.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                PlayButton(playing) {
                    runCatching {
                        if (!prepared) {
                            player.setDataSource(ctx, s.uri(ctx)); player.prepare(); prepared = true
                            player.setOnCompletionListener { playing = false }
                        }
                        if (player.isPlaying) { player.pause(); playing = false } else { player.start(); playing = true }
                    }.onFailure { Toast.makeText(ctx, "Can't play this", Toast.LENGTH_SHORT).show() }
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(s.name, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(humanSize(s.size), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        Kind.PDF -> {
            var page by remember { mutableStateOf<Pair<Bitmap, Int>?>(null) }
            LaunchedEffect(s) {
                page = withContext(Dispatchers.IO) {
                    runCatching {
                        ctx.contentResolver.openFileDescriptor(s.uri(ctx), "r")!!.use { fd ->
                            PdfRenderer(fd).use { r ->
                                r.openPage(0).use { p ->
                                    val w = 1080
                                    val bmp = Bitmap.createBitmap(w, (w.toFloat() * p.height / p.width).toInt(), Bitmap.Config.ARGB_8888)
                                    bmp.eraseColor(android.graphics.Color.WHITE)
                                    p.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                    bmp to r.pageCount
                                }
                            }
                        }
                    }.getOrNull()
                }
            }
            Column(box, horizontalAlignment = Alignment.CenterHorizontally) {
                page?.let { (bmp, n) ->
                    Image(bmp.asImageBitmap(), null, Modifier.fillMaxWidth().heightIn(max = 260.dp), contentScale = ContentScale.Fit)
                    Text("$n page${if (n == 1) "" else "s"}", Modifier.padding(8.dp), style = MaterialTheme.typography.bodySmall)
                } ?: FileThumb(null, s, 72.dp)
            }
        }
        Kind.TEXT -> {
            var text by remember { mutableStateOf("") }
            LaunchedEffect(s) {
                text = withContext(Dispatchers.IO) {
                    runCatching {
                        s.open(ctx).use { inp ->
                            val buf = ByteArray(8192)
                            var n = 0
                            while (n < buf.size) { val r = inp.read(buf, n, buf.size - n); if (r < 0) break; n += r }
                            String(buf, 0, n)
                        }
                    }.getOrDefault("")
                }
            }
            Text(text, box.heightIn(max = 260.dp).padding(14.dp), fontFamily = FontFamily.Monospace,
                style = MaterialTheme.typography.bodySmall)
        }
        else -> Row(box.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            FileThumb(null, s, 64.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text(s.name, fontWeight = FontWeight.Medium)
                Text(humanSize(s.size), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun PlayButton(playing: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(56.dp).clip(CircleShape).background(Orange).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow, if (playing) "Pause" else "Play", tint = Color.White)
    }
}
