package io.github.ilukezippo.dragwheel.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.ilukezippo.dragwheel.Sounds
import io.github.ilukezippo.dragwheel.Src
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

/** One slice of the wheel: does something, or opens a ring of its own slices. */
class Slice(val label: String, val icon: ImageVector, val children: List<Slice>? = null, val pick: (() -> Unit)? = null)

/** The slices for a file: open / share / the file, then one slice per group of tools (each opens its tools). */
fun wheelSlices(
    tools: List<ToolDef>, use: (ToolDef) -> Unit,
    open: (() -> Unit)?, share: () -> Unit, openWith: (() -> Unit)?, details: (() -> Unit)?, delete: (() -> Unit)?,
    select: (() -> Unit)? = null,
    float: (() -> Unit)? = null,
): List<Slice> {
    val out = mutableListOf<Slice>()
    open?.let { out += Slice("Open", Icons.Outlined.FolderOpen, pick = it) }
    float?.let { out += Slice("Float", Icons.Default.PictureInPictureAlt, pick = it) }
    out += Slice("Share", Icons.Default.Share, pick = share)
    tools.groupBy { it.group }.forEach { (group, list) ->
        out += if (list.size == 1) Slice(list[0].label, list[0].icon, pick = { use(list[0]) })
        else Slice(group, list.first().icon, children = list.map { t -> Slice(t.label, t.icon, pick = { use(t) }) })
    }
    val file = buildList {
        openWith?.let { add(Slice("Open with", Icons.AutoMirrored.Filled.OpenInNew, pick = it)) }
        details?.let { add(Slice("Details", Icons.Default.Info, pick = it)) }
        select?.let { add(Slice("Select", Icons.Default.Close, pick = it)) }
        delete?.let { add(Slice("Delete", Icons.Default.Delete, pick = it)) }
    }
    if (file.isNotEmpty()) out += Slice("File", Icons.Default.Info, children = file)
    return out
}

/**
 * DragWheel's wheel, as on Windows: a ring of slices around where you pressed. Tap a slice (or slide your finger
 * onto it and let go); a group opens its own ring; the middle goes back or closes.
 */
@Composable
fun WheelOverlay(at: Offset?, title: String, slices: List<Slice>, onDismiss: () -> Unit) {
    val haptic = LocalHapticFeedback.current
    val levels = remember(slices) { mutableStateListOf(slices) }
    val titles = remember(slices) { mutableStateListOf(title) }
    var hover by remember { mutableIntStateOf(-1) }
    val grow = remember { Animatable(0.6f) }
    LaunchedEffect(levels.size) { grow.snapTo(0.6f); grow.animateTo(1f, tween(140)) }
    val ctx = LocalContext.current
    LaunchedEffect(Unit) { haptic.performHapticFeedback(HapticFeedbackType.LongPress); Sounds.play(ctx, "open") }
    val ring = levels.last()

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))) {
        val d = LocalDensity.current
        val outer = with(d) { (if (ring.size > 8) 168.dp else 150.dp).toPx() }
        val inner = with(d) { 48.dp.toPx() }
        val w = with(d) { maxWidth.toPx() }
        val h = with(d) { maxHeight.toPx() }
        val margin = outer + with(d) { 12.dp.toPx() }
        val c = Offset(
            (at?.x ?: (w / 2)).coerceIn(minOf(margin, w / 2), maxOf(w - margin, w / 2)),
            (at?.y ?: (h / 2)).coerceIn(minOf(margin, h / 2), maxOf(h - margin, h / 2)),
        )
        val n = ring.size.coerceAtLeast(1)
        val step = 360f / n

        fun sliceAt(p: Offset): Int {          // -2 outside, -1 middle, else the slice
            val r = hypot(p.x - c.x, p.y - c.y)
            if (r < inner) return -1
            if (r > outer * 1.35f) return -2
            var a = Math.toDegrees(atan2((p.y - c.y).toDouble(), (p.x - c.x).toDouble())).toFloat() + 90f + step / 2
            a = ((a % 360f) + 360f) % 360f
            return (a / step).toInt().coerceIn(0, n - 1)
        }
        fun choose(i: Int) {
            when {
                i == -1 -> if (levels.size > 1) { levels.removeAt(levels.lastIndex); titles.removeAt(titles.lastIndex); Sounds.play(ctx, "select") }
                           else { Sounds.play(ctx, "close"); onDismiss() }
                i == -2 -> { Sounds.play(ctx, "close"); onDismiss() }
                else -> {
                    val s = ring[i]
                    Sounds.play(ctx, "select")
                    if (s.children != null) { levels += s.children; titles += s.label }
                    else { onDismiss(); s.pick?.invoke() }
                }
            }
            hover = -1
        }

        val ringColor = MaterialTheme.colorScheme.surface
        val lineColor = MaterialTheme.colorScheme.outlineVariant
        Canvas(
            Modifier.fillMaxSize()
                .graphicsLayer { scaleX = grow.value; scaleY = grow.value; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(c.x / w, c.y / h) }
                .pointerInput(ring) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        var last = down.position
                        hover = sliceAt(last)
                        var moved = false
                        while (true) {
                            val e = awaitPointerEvent()
                            val ch = e.changes.firstOrNull() ?: break
                            if (!ch.pressed) break
                            if ((ch.position - down.position).getDistance() > 12f) moved = true
                            last = ch.position
                            val now = sliceAt(last)
                            if (now != hover && now >= 0) { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); Sounds.play(ctx, "tick") }
                            hover = now
                        }
                        choose(sliceAt(last).let { if (!moved || it != -2) it else -2 })
                    }
                },
        ) {
            drawCircle(ringColor, outer, c)
            for (i in 0 until n) {
                val start = -90f - step / 2 + i * step
                if (i == hover) drawArc(Orange, start, step, true, Offset(c.x - outer, c.y - outer), Size(outer * 2, outer * 2))
                val rad = Math.toRadians(start.toDouble())
                if (n > 1) drawLine(lineColor, Offset(c.x + inner * cos(rad).toFloat(), c.y + inner * sin(rad).toFloat()),
                    Offset(c.x + outer * cos(rad).toFloat(), c.y + outer * sin(rad).toFloat()), 1.5f)
            }
            drawCircle(Orange, outer, c, style = Stroke(3.dp.toPx()))
            drawCircle(if (hover == -1) Orange else Color(0xFF26272C), inner, c)
        }
        // labels on the slices
        val labelR = (outer + inner) / 2
        ring.forEachIndexed { i, s ->
            val a = Math.toRadians((-90f + i * step).toDouble())
            val x = c.x + labelR * cos(a).toFloat()
            val y = c.y + labelR * sin(a).toFloat()
            val bw = with(d) { 78.dp.toPx() }
            val bh = with(d) { 52.dp.toPx() }
            Column(
                Modifier.offset { IntOffset((x - bw / 2).roundToInt(), (y - bh / 2).roundToInt()) }.width(78.dp)
                    .graphicsLayer { scaleX = grow.value; scaleY = grow.value },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val on = i == hover
                Icon(s.icon, null, Modifier.size(22.dp), tint = if (on) Color.White else Orange)
                Text(s.label + if (s.children != null) " ›" else "", fontSize = 11.sp, lineHeight = 12.sp, maxLines = 2,
                    textAlign = TextAlign.Center, overflow = TextOverflow.Ellipsis,
                    color = if (on) Color.White else MaterialTheme.colorScheme.onSurface)
            }
        }
        // the middle: back or close, and what the ring is
        Box(Modifier.offset { IntOffset((c.x - inner).roundToInt(), (c.y - inner).roundToInt()) }.size(with(d) { (inner * 2).toDp() }),
            contentAlignment = Alignment.Center) {
            Icon(if (levels.size > 1) Icons.AutoMirrored.Filled.ArrowBack else Icons.Default.Close, if (levels.size > 1) "Back" else "Close",
                tint = Color.White)
        }
        Text(titles.last(), Modifier.offset { IntOffset(0, (c.y + outer + with(d) { 14.dp.toPx() }).roundToInt()) }.fillMaxWidth(),
            color = Color.White, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** ⋮: the file's actions, then every tool by group, in a sheet from the bottom (scrolls; nothing is cut off). */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ToolsSheet(items: List<Src>, onDismiss: () -> Unit, onOpenWith: () -> Unit, onDetails: () -> Unit, onDelete: (() -> Unit)?,
               onTool: (ToolDef) -> Unit) {
    val ctx = LocalContext.current
    val tools = remember(items) { toolsFor(ctx, items) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(items.singleOrNull()?.name ?: "${items.size} files", style = MaterialTheme.typography.titleMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (items.size == 1) OutlinedButton(onClick = { onDismiss(); onOpenWith() }) {
                    Icon(Icons.AutoMirrored.Filled.OpenInNew, null); Spacer(Modifier.width(6.dp)); Text("Open with")
                }
                if (items.size == 1) OutlinedButton(onClick = { onDismiss(); onDetails() }) {
                    Icon(Icons.Default.Info, null); Spacer(Modifier.width(6.dp)); Text("Details")
                }
                onDelete?.let { del -> OutlinedButton(onClick = { onDismiss(); del() }) {
                    Icon(Icons.Default.Delete, null); Spacer(Modifier.width(6.dp)); Text("Delete")
                } }
            }
            HorizontalDivider()
            tools.groupBy { it.group }.forEach { (group, list) ->
                Section(group) { list.forEach { t -> Tool(t.icon, t.label) { onDismiss(); onTool(t) } } }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
