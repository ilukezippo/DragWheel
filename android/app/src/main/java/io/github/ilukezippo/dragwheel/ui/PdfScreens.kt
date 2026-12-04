package io.github.ilukezippo.dragwheel.ui

import android.graphics.Bitmap
import android.graphics.RectF
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.ilukezippo.dragwheel.Done
import io.github.ilukezippo.dragwheel.ImgFormat
import io.github.ilukezippo.dragwheel.PdfTools
import io.github.ilukezippo.dragwheel.Src
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/** Opens the PDF once for drawing page thumbnails, and closes it when the screen goes away. */
private class PdfPages(val renderer: PdfRenderer, private val fd: ParcelFileDescriptor) {
    val count get() = renderer.pageCount
    @Synchronized fun page(i: Int, width: Int): Bitmap = PdfTools.render(renderer, i, width)
    fun close() { runCatching { renderer.close(); fd.close() } }
}

@Composable
private fun rememberPdf(item: Src): PdfPages? {
    val ctx = LocalContext.current
    var pdf by remember { mutableStateOf<PdfPages?>(null) }
    LaunchedEffect(item) {
        pdf = withContext(Dispatchers.IO) {
            runCatching {
                val fd = ParcelFileDescriptor.open(PdfTools.local(ctx, item), ParcelFileDescriptor.MODE_READ_ONLY)
                PdfPages(PdfRenderer(fd), fd)
            }.getOrNull()
        }
    }
    DisposableEffect(item) { onDispose { pdf?.close() } }
    return pdf
}

/** All pages as thumbnails: tap to pick, then keep, remove, turn or save them as pictures. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfPagesScreen(item: Src, back: () -> Unit, run: (String, Work) -> Unit) {
    val ctx = LocalContext.current
    val pdf = rememberPdf(item)
    val picked = remember { mutableStateListOf<Int>() }
    val thumbs = remember { mutableStateMapOf<Int, Bitmap>() }
    var asPictures by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<Pair<String, Work>?>(null) }     // waiting for "overwrite or copy?"

    fun go(label: String, work: suspend ((Float) -> Unit) -> Done) { val p = picked.sorted(); run(label, work); picked.clear(); if (p.isEmpty()) Unit }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (picked.isEmpty()) "Pages" else "${picked.size} of ${pdf?.count ?: 0} picked") },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = {
                        val n = pdf?.count ?: 0
                        if (picked.size == n) picked.clear() else { picked.clear(); picked += 0 until n }
                    }) { Icon(Icons.Default.SelectAll, "Pick all") }
                },
            )
        },
        bottomBar = {
            if (picked.isNotEmpty()) BottomAppBar {
                val pages = picked.sorted()
                PageAction(Icons.Default.ContentCut, "Keep") {
                    run("Making a PDF of ${pages.size} pages…") { PdfTools.extract(ctx, item, pages) }; picked.clear()
                }
                if (pages.size < (pdf?.count ?: 0)) PageAction(Icons.Default.Delete, "Remove") {
                    ask = "Removing pages…" to { _ -> PdfTools.delete(ctx, item, pages) }; picked.clear()
                }
                PageAction(Icons.AutoMirrored.Filled.RotateRight, "Turn") {
                    ask = "Turning pages…" to { _ -> PdfTools.rotate(ctx, item, pages, 90) }; picked.clear()
                }
                PageAction(Icons.Default.Image, "Pictures") { asPictures = true }
            }
        },
    ) { pad ->
        val p = pdf
        if (p == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(pad).padding(16.dp))
        else {
            Column(Modifier.padding(pad)) {
                if (picked.isEmpty()) Text("Tap pages to pick them", Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                LazyVerticalGrid(
                    GridCells.Adaptive(110.dp), Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items((0 until p.count).toList(), key = { it }) { i ->
                        LaunchedEffect(i) {
                            if (thumbs[i] == null) thumbs[i] = withContext(Dispatchers.IO) { p.page(i, 300) }
                        }
                        val on = i in picked
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.fillMaxWidth().aspectRatio(0.72f).clip(RoundedCornerShape(8.dp))
                                    .background(Color.White)
                                    .border(if (on) 3.dp else 1.dp, if (on) Orange else Color.LightGray, RoundedCornerShape(8.dp))
                                    .clickable { if (!picked.remove(i)) picked += i },
                            ) {
                                thumbs[i]?.let { Image(it.asImageBitmap(), "Page ${i + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                                if (on) Icon(Icons.Default.CheckCircle, null, tint = Orange,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp))
                            }
                            Text("${i + 1}", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }

    ask?.let { (label, work) ->
        SaveChoiceDialog(onDismiss = { ask = null }) { overwrite ->
            ask = null
            run(label) { p ->
                val before = io.github.ilukezippo.dragwheel.Storage.overwrite
                io.github.ilukezippo.dragwheel.Storage.overwrite = overwrite
                try { work(p) } finally { io.github.ilukezippo.dragwheel.Storage.overwrite = before }
            }
        }
    }
    if (asPictures) AlertDialog(
        onDismissRequest = { asPictures = false },
        title = { Text("Save pages as pictures") },
        text = { Text("Each picked page becomes a picture (200 dpi).") },
        confirmButton = {
            Row {
                ImgFormat.entries.forEach { f ->
                    TextButton(onClick = {
                        asPictures = false
                        val pages = picked.sorted()
                        run("Saving pages as ${f.label}…") { pr -> PdfTools.toImages(ctx, item, f, pages, pr) }
                        picked.clear()
                    }) { Text(f.label) }
                }
            }
        },
        dismissButton = { TextButton(onClick = { asPictures = false }) { Text("Cancel") } },
    )
}

@Composable
private fun PageAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick = onClick) { Icon(icon, label) }
        Text(label, style = MaterialTheme.typography.labelSmall)
    }
}

// ---------------------------------------------------------------- signing

/** Draw a signature, then put it on a page: drag it into place, drag its corner to size it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfSignScreen(item: Src, back: () -> Unit, run: (String, Work) -> Unit) {
    val ctx = LocalContext.current
    val pdf = rememberPdf(item)
    var signature by remember { mutableStateOf<Bitmap?>(null) }
    var drawing by remember { mutableStateOf(true) }
    var pageIndex by remember { mutableStateOf(0) }
    var pageBmp by remember { mutableStateOf<Bitmap?>(null) }
    var box by remember { mutableStateOf(RectF(0.55f, 0.78f, 0.9f, 0.86f)) }   // where on the page, 0..1
    var saving by remember { mutableStateOf(false) }

    LaunchedEffect(pdf, pageIndex) {
        val p = pdf ?: return@LaunchedEffect
        pageBmp = withContext(Dispatchers.IO) { p.page(pageIndex, 1200) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sign") },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val count = pdf?.count ?: 0
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { if (pageIndex > 0) pageIndex-- }, enabled = pageIndex > 0) { Text("‹ Previous") }
                Text("Page ${pageIndex + 1} of $count", Modifier.weight(1f), fontWeight = FontWeight.Medium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                TextButton(onClick = { if (pageIndex < count - 1) pageIndex++ }, enabled = pageIndex < count - 1) { Text("Next ›") }
            }
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                val pb = pageBmp
                val sig = signature
                if (pb == null) LinearProgressIndicator() else PagePlacer(pb, sig, box) { box = it }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(onClick = { drawing = true }, modifier = Modifier.weight(1f)) {
                    Text(if (signature == null) "Draw signature" else "Draw again")
                }
                Button(
                    onClick = { saving = true },
                    enabled = signature != null && pageBmp != null, modifier = Modifier.weight(1f),
                ) { Text("Save") }
            }
        }
    }

    if (saving) SaveChoiceDialog(onDismiss = { saving = false }) { overwrite ->
        saving = false
        val sig = signature
        if (sig != null) {
            val b = RectF(box)
            val page = pageIndex
            run("Signing…") {
                val before = io.github.ilukezippo.dragwheel.Storage.overwrite
                io.github.ilukezippo.dragwheel.Storage.overwrite = overwrite
                try { PdfTools.sign(ctx, item, page, sig, b) } finally { io.github.ilukezippo.dragwheel.Storage.overwrite = before }
            }
            back()
        }
    }
    if (drawing) SignaturePad(
        onDismiss = { drawing = false },
        onDone = { bmp ->
            drawing = false
            signature = PdfTools.trim(bmp)
            // keep the signature's own shape: the box's height follows its width
            pageBmp?.let { pb ->
                val s = signature!!
                val w = box.width()
                val h = w * pb.width / pb.height * s.height / s.width
                box = RectF(box.left, box.top, box.left + w, (box.top + h).coerceAtMost(1f))
            }
        },
    )
}

/** The page with the signature on it; drag inside it to move, drag the corner dot to size. */
@Composable
private fun PagePlacer(page: Bitmap, sig: Bitmap?, box: RectF, onChange: (RectF) -> Unit) {
    val image = remember(page) { page.asImageBitmap() }
    val sigImage = remember(sig) { sig?.asImageBitmap() }
    var area by remember { mutableStateOf(Size.Zero) }
    val current by rememberUpdatedState(box)
    val grab = with(LocalDensity.current) { 40.dp.toPx() }

    fun fit(a: Size): androidx.compose.ui.geometry.Rect {
        if (a.width == 0f) return androidx.compose.ui.geometry.Rect.Zero
        val s = minOf(a.width / page.width, a.height / page.height)
        val w = page.width * s; val h = page.height * s
        return androidx.compose.ui.geometry.Rect(Offset((a.width - w) / 2, (a.height - h) / 2), Size(w, h))
    }

    Canvas(
        Modifier.fillMaxSize()
            .onSizeChanged { area = Size(it.width.toFloat(), it.height.toFloat()) }
            .pointerInput(page, sig) {
                var resizing = false
                detectDragGestures(
                    onDragStart = { p ->
                        val f = fit(area)
                        val corner = Offset(f.left + current.right * f.width, f.top + current.bottom * f.height)
                        resizing = (p - corner).getDistance() < grab
                    },
                    onDrag = { c, d ->
                        c.consume()
                        val f = fit(area)
                        if (f.width == 0f || sig == null) return@detectDragGestures
                        val r = RectF(current)
                        val dx = d.x / f.width; val dy = d.y / f.height
                        if (resizing) {
                            val ratio = (r.height() * f.height) / (r.width() * f.width)
                            val w = (r.width() + dx).coerceIn(0.05f, 1f - r.left)
                            val h = w * f.width * ratio / f.height
                            if (r.top + h <= 1f) { r.right = r.left + w; r.bottom = r.top + h }
                        } else {
                            val w = r.width(); val h = r.height()
                            r.left = (r.left + dx).coerceIn(0f, 1f - w); r.top = (r.top + dy).coerceIn(0f, 1f - h)
                            r.right = r.left + w; r.bottom = r.top + h
                        }
                        onChange(r)
                    },
                )
            },
    ) {
        val f = fit(size)
        drawImage(image, dstOffset = IntOffset(f.left.roundToInt(), f.top.roundToInt()),
            dstSize = IntSize(f.width.roundToInt(), f.height.roundToInt()))
        if (sigImage != null) {
            val l = f.left + box.left * f.width; val t = f.top + box.top * f.height
            val w = box.width() * f.width; val h = box.height() * f.height
            drawImage(sigImage, dstOffset = IntOffset(l.roundToInt(), t.roundToInt()), dstSize = IntSize(w.roundToInt(), h.roundToInt()))
            drawRect(Orange, Offset(l, t), Size(w, h), style = Stroke(1.5.dp.toPx()))
            drawCircle(Orange, 9.dp.toPx(), Offset(l + w, t + h))
        }
    }
}

/** Sign with your finger. */
@Composable
private fun SignaturePad(onDismiss: () -> Unit, onDone: (Bitmap) -> Unit) {
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    var current by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var size by remember { mutableStateOf(IntSize(0, 0)) }
    val ink = Color(0xFF0B2A7A)
    val widthPx = with(LocalDensity.current) { 3.dp.toPx() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Draw your signature") },
        text = {
            Box(
                Modifier.fillMaxWidth().height(200.dp).clip(RoundedCornerShape(12.dp)).background(Color.White)
                    .onSizeChanged { size = it }
                    .pointerInput(Unit) {
                        detectDragGestures(
                            onDragStart = { current = listOf(it) },
                            onDrag = { c, _ -> c.consume(); current = current + c.position },
                            onDragEnd = { strokes += current; current = emptyList() },
                        )
                    },
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    (strokes + listOf(current)).forEach { pts ->
                        if (pts.size > 1) {
                            val path = Path().apply { moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { lineTo(it.x, it.y) } }
                            drawPath(path, ink, style = Stroke(widthPx, cap = StrokeCap.Round, join = StrokeJoin.Round))
                        }
                    }
                }
                if (strokes.isEmpty() && current.isEmpty()) Text("Sign here", Modifier.align(Alignment.Center), color = Color.Gray)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (strokes.isEmpty() || size.width == 0) return@TextButton
                val bmp = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
                val c = android.graphics.Canvas(bmp)
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
                    color = android.graphics.Color.rgb(11, 42, 122); style = android.graphics.Paint.Style.STROKE
                    strokeWidth = widthPx; strokeCap = android.graphics.Paint.Cap.ROUND; strokeJoin = android.graphics.Paint.Join.ROUND
                }
                strokes.forEach { pts ->
                    val p = android.graphics.Path(); p.moveTo(pts[0].x, pts[0].y); pts.drop(1).forEach { p.lineTo(it.x, it.y) }
                    c.drawPath(p, paint)
                }
                onDone(bmp)
            }) { Text("Use it") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { strokes.clear() }) { Text("Clear") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
