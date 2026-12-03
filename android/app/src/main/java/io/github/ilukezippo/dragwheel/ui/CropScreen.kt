package io.github.ilukezippo.dragwheel.ui

import android.graphics.Bitmap
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.ilukezippo.dragwheel.Actions
import io.github.ilukezippo.dragwheel.Done
import io.github.ilukezippo.dragwheel.ImageTools
import io.github.ilukezippo.dragwheel.ImgFormat
import io.github.ilukezippo.dragwheel.PrintSizes
import io.github.ilukezippo.dragwheel.Src
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

/** A crop box shape: free, a ratio, or a print size (which also sets the output pixels). */
private data class Shape(val label: String, val ratio: Float?, val print: Pair<Int, Int>? = null)

private val RATIOS = listOf(
    Shape("Free", null), Shape("Original", -1f), Shape("1:1", 1f), Shape("4:5", 4f / 5f),
    Shape("4:3", 4f / 3f), Shape("3:2", 3f / 2f), Shape("16:9", 16f / 9f),
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CropScreen(item: Src, back: () -> Unit, run: (String, suspend ((Float) -> Unit) -> Done) -> Unit) {
    val ctx = LocalContext.current
    var bmp by remember { mutableStateOf<Bitmap?>(null) }
    var full by remember { mutableStateOf(IntSize(0, 0)) }                 // the real picture's pixels
    LaunchedEffect(item) {
        withContext(Dispatchers.IO) {
            val b = ImageTools.decode(ctx, item, maxSide = 2000)
            val sz = ImageTools.size(ctx, item)
            full = if (sz != null && (sz.first >= sz.second) == (b.width >= b.height)) IntSize(sz.first, sz.second)
                   else IntSize(b.width, b.height)
            bmp = b
        }
    }

    var crop by remember { mutableStateOf(RectF(0f, 0f, 1f, 1f)) }        // part of the picture, 0..1
    var shape by remember { mutableStateOf(RATIOS[0]) }
    var portrait by remember { mutableStateOf<Boolean?>(null) }            // ratio turned to match the picture
    var printMenu by remember { mutableStateOf(false) }
    var percent by remember { mutableFloatStateOf(100f) }
    var fmt by remember { mutableStateOf(ImgFormat.of(item.ext) ?: ImgFormat.JPG) }

    val W = full.width.toFloat().coerceAtLeast(1f)
    val H = full.height.toFloat().coerceAtLeast(1f)

    /** Width ÷ height the box must keep, in real pixels (null = free). */
    fun ratio(): Float? {
        val r = when {
            shape.ratio == -1f -> W / H
            else -> shape.ratio
        } ?: return null
        val wantPortrait = portrait ?: (H > W)
        return if (shape.ratio == -1f) r else if (wantPortrait) minOf(r, 1 / r) else maxOf(r, 1 / r)
    }

    /** The biggest box of the chosen shape, centred. */
    fun fitShape() {
        val r = ratio() ?: run { crop = RectF(0f, 0f, 1f, 1f); return }
        var fw = 1f
        var fh = fw * W / (r * H)
        if (fh > 1f) { fh = 1f; fw = fh * r * H / W }
        crop = RectF((1 - fw) / 2, (1 - fh) / 2, (1 + fw) / 2, (1 + fh) / 2)
    }

    val outSize: IntSize = shape.print?.let { (l, s) ->
        val wantPortrait = portrait ?: (H > W)
        if (wantPortrait) IntSize(s, l) else IntSize(l, s)
    } ?: IntSize(
        maxOf(1, (crop.width() * W * percent / 100f).roundToInt()),
        maxOf(1, (crop.height() * H * percent / 100f).roundToInt()),
    )

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Crop & resize") },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                val b = bmp
                if (b == null) LinearProgressIndicator() else CropCanvas(b, crop, ratio()) { crop = it }
            }

            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    RATIOS.forEach { s ->
                        FilterChip(selected = shape == s, onClick = { shape = s; fitShape() }, label = { Text(s.label) })
                    }
                    Box {
                        FilterChip(
                            selected = shape.print != null, onClick = { printMenu = true },
                            label = { Text(shape.print?.let { shape.label.substringBefore(" (") } ?: "Print sizes") },
                            trailingIcon = { Icon(Icons.Default.ArrowDropDown, null) },
                        )
                        DropdownMenu(printMenu, { printMenu = false }) {
                            PrintSizes.all.forEach { (name, l, s) ->
                                val px = PrintSizes.pixels(l, s)
                                DropdownMenuItem(
                                    text = { Text("$name  ·  ${px.first} × ${px.second} px") },
                                    onClick = {
                                        shape = Shape(name, (l / s).toFloat(), px)
                                        printMenu = false
                                        fitShape()
                                    },
                                )
                            }
                        }
                    }
                    if (shape.ratio != null && shape.ratio != -1f && shape.ratio != 1f) IconButton(onClick = {
                        portrait = !(portrait ?: (H > W)); fitShape()
                    }) { Icon(Icons.Default.ScreenRotation, "Turn the box") }
                }

                if (shape.print == null) {
                    Text("Size: ${percent.roundToInt()}%  ·  ${outSize.width} × ${outSize.height} px",
                        style = MaterialTheme.typography.bodyMedium)
                    Slider(percent, { percent = it }, valueRange = 10f..100f)
                } else {
                    Text("${outSize.width} × ${outSize.height} px  ·  prints at ${PrintSizes.DPI} dpi",
                        style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 12.dp))
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Save as", style = MaterialTheme.typography.bodyMedium)
                    ImgFormat.entries.forEach { f -> FilterChip(selected = fmt == f, onClick = { fmt = f }, label = { Text(f.label) }) }
                }

                Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val canOverwrite = item is Src.OnDisk && item.file.canWrite() && ImgFormat.of(item.ext) == fmt
                    val dpi = if (shape.print != null) PrintSizes.DPI else null
                    if (canOverwrite) OutlinedButton(onClick = {
                        val c = RectF(crop)
                        run("Saving…") { Actions.cropResize(ctx, item, c, outSize.width, outSize.height, fmt, dpi, true) }
                    }, modifier = Modifier.weight(1f)) { Text("Overwrite") }
                    Button(onClick = {
                        val c = RectF(crop)
                        run("Saving…") { Actions.cropResize(ctx, item, c, outSize.width, outSize.height, fmt, dpi, false) }
                    }, modifier = Modifier.weight(1f), enabled = bmp != null) { Text("Save copy") }
                }
            }
        }
    }
}

/** The picture with a crop box: drag a corner to size it, drag inside to move it. */
@Composable
private fun CropCanvas(bmp: Bitmap, crop: RectF, ratio: Float?, onChange: (RectF) -> Unit) {
    val image = remember(bmp) { bmp.asImageBitmap() }
    val grab = with(LocalDensity.current) { 36.dp.toPx() }
    var box by remember { mutableStateOf(Size.Zero) }
    val current by androidx.compose.runtime.rememberUpdatedState(crop)
    val lock by androidx.compose.runtime.rememberUpdatedState(ratio)
    val orange = Orange

    // where the picture sits in the canvas (fitted, centred)
    fun fit(area: Size = box): Rect {
        if (area.width == 0f) return Rect.Zero
        val s = minOf(area.width / bmp.width, area.height / bmp.height)
        val w = bmp.width * s
        val h = bmp.height * s
        return Rect(Offset((area.width - w) / 2, (area.height - h) / 2), Size(w, h))
    }

    Canvas(
        Modifier.fillMaxSize()
            .onSizeChanged { box = Size(it.width.toFloat(), it.height.toFloat()) }
            .pointerInput(bmp) {
            var mode = 0            // 1..4 = corner (tl, tr, bl, br), 5 = move
            detectDragGestures(
                onDragStart = { p ->
                    val f = fit()
                    val r = current
                    val corners = listOf(
                        Offset(f.left + r.left * f.width, f.top + r.top * f.height),
                        Offset(f.left + r.right * f.width, f.top + r.top * f.height),
                        Offset(f.left + r.left * f.width, f.top + r.bottom * f.height),
                        Offset(f.left + r.right * f.width, f.top + r.bottom * f.height),
                    )
                    val near = corners.indexOfFirst { (it - p).getDistance() < grab }
                    mode = if (near >= 0) near + 1 else 5
                },
                onDrag = { change, d ->
                    change.consume()
                    val f = fit()
                    if (f.width == 0f) return@detectDragGestures
                    val dx = d.x / f.width
                    val dy = d.y / f.height
                    val r = RectF(current)
                    val min = 0.05f
                    when (mode) {
                        5 -> {
                            val w = r.width(); val h = r.height()
                            r.left = (r.left + dx).coerceIn(0f, 1f - w); r.top = (r.top + dy).coerceIn(0f, 1f - h)
                            r.right = r.left + w; r.bottom = r.top + h
                        }
                        else -> {
                            if (mode == 1 || mode == 3) r.left = (r.left + dx).coerceIn(0f, r.right - min)
                            else r.right = (r.right + dx).coerceIn(r.left + min, 1f)
                            if (mode == 1 || mode == 2) r.top = (r.top + dy).coerceIn(0f, r.bottom - min)
                            else r.bottom = (r.bottom + dy).coerceIn(r.top + min, 1f)
                            lock?.let { k ->
                                // keep the shape: the height follows the width (in real pixels)
                                val pxRatio = bmp.width.toFloat() / bmp.height
                                var h = r.width() * pxRatio / k
                                if (mode == 1 || mode == 2) {
                                    if (r.bottom - h < 0f) { h = r.bottom; r.setWidthKeep(mode, h * k / pxRatio) }
                                    r.top = r.bottom - h
                                } else {
                                    if (r.top + h > 1f) { h = 1f - r.top; r.setWidthKeep(mode, h * k / pxRatio) }
                                    r.bottom = r.top + h
                                }
                            }
                        }
                    }
                    if (abs(r.width()) > 0 && abs(r.height()) > 0) onChange(r)
                },
            )
        },
    ) {
        val f = fit(size)
        drawImage(image, dstOffset = IntOffset(f.left.roundToInt(), f.top.roundToInt()),
            dstSize = IntSize(f.width.roundToInt(), f.height.roundToInt()))
        val c = Rect(f.left + crop.left * f.width, f.top + crop.top * f.height,
            f.left + crop.right * f.width, f.top + crop.bottom * f.height)
        val dim = Color.Black.copy(alpha = 0.55f)
        drawRect(dim, Offset(f.left, f.top), Size(f.width, c.top - f.top))
        drawRect(dim, Offset(f.left, c.bottom), Size(f.width, f.bottom - c.bottom))
        drawRect(dim, Offset(f.left, c.top), Size(c.left - f.left, c.height))
        drawRect(dim, Offset(c.right, c.top), Size(f.right - c.right, c.height))
        drawRect(orange, c.topLeft, c.size, style = Stroke(width = 2.dp.toPx()))
        for (i in 1..2) {          // rule of thirds
            drawLine(Color.White.copy(alpha = 0.5f), Offset(c.left + c.width * i / 3, c.top), Offset(c.left + c.width * i / 3, c.bottom))
            drawLine(Color.White.copy(alpha = 0.5f), Offset(c.left, c.top + c.height * i / 3), Offset(c.right, c.top + c.height * i / 3))
        }
        listOf(c.topLeft, c.topRight, c.bottomLeft, c.bottomRight).forEach { drawCircle(orange, 9.dp.toPx(), it) }
    }
}

/** Set the box width from the side the corner is on (left corners move the left edge). */
private fun RectF.setWidthKeep(corner: Int, w: Float) {
    if (corner == 1 || corner == 3) left = right - w else right = left + w
}
