package io.github.ilukezippo.dragwheel.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.animation.core.VectorConverter
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import kotlinx.coroutines.launch
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DonutLarge
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import io.github.ilukezippo.dragwheel.Kind
import io.github.ilukezippo.dragwheel.MediaTools
import io.github.ilukezippo.dragwheel.PdfTools
import io.github.ilukezippo.dragwheel.Src
import io.github.ilukezippo.dragwheel.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Opening a file: shown like any file manager shows it (picture, video, music, PDF, text); the tools are in ⋮. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(item: Src, jobs: Jobs, back: () -> Unit, open: (Screen) -> Unit, runner: ToolRunner, wheelFirst: Boolean = false, floatFirst: Boolean = false) {
    val ctx = LocalContext.current
    // opened from a Float widget: play it floating over your apps
    androidx.compose.runtime.LaunchedEffect(Unit) { if (floatFirst) { kotlinx.coroutines.delay(700); float(ctx, item) } }
    // pictures: swipe through the other pictures in the same folder
    val gallery = remember(item, jobs.changed) {
        val f = (item as? Src.OnDisk)?.file
        if (item.kind == Kind.IMAGE && f?.parentFile != null)
            Storage.list(f.parentFile!!, Prefs.showHidden, Prefs.sort).filter { it.isFile && fileKind(it) == Kind.IMAGE }
                .map { Src.OnDisk(it) as Src }.ifEmpty { listOf(item) }
        else listOf(item)
    }
    // (the list changes when a tool adds a picture to the folder: the pager always reads the newest list)
    val pictures by androidx.compose.runtime.rememberUpdatedState(gallery)
    val pager = rememberPagerState(initialPage = gallery.indexOfFirst { it == item }.coerceAtLeast(0)) { pictures.size }
    val current = pictures.getOrElse(pager.currentPage) { item }
    var menu by remember { mutableStateOf(false) }
    var wheel by remember { mutableStateOf(wheelFirst) }
    var dialog by remember { mutableStateOf<String?>(null) }
    var zoomed by remember { mutableStateOf(false) }
    val dark = current.kind == Kind.IMAGE || current.kind == Kind.VIDEO
    val inFloat = rememberInFloat()

    Scaffold(
        containerColor = if (dark) Color.Black else MaterialTheme.colorScheme.background,
        topBar = {
            if (!inFloat) TopAppBar(
                colors = if (dark) TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Black.copy(alpha = 0.6f), titleContentColor = Color.White,
                    navigationIconContentColor = Color.White, actionIconContentColor = Color.White,
                ) else TopAppBarDefaults.topAppBarColors(),
                title = {
                    Column {
                        Text(current.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        if (pictures.size > 1) Text("${pager.currentPage + 1} of ${pictures.size}", style = MaterialTheme.typography.bodySmall)
                    }
                },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = { shareAll(ctx, listOf(current)) }) { Icon(Icons.Default.Share, "Share") }
                    if (current.kind == Kind.VIDEO || current.kind == Kind.IMAGE)
                        IconButton(onClick = { float(ctx, current) }) { Icon(Icons.Default.PictureInPictureAlt, "Float") }
                    IconButton(onClick = { wheel = true }) { Icon(Icons.Default.DonutLarge, "Wheel") }
                    IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "Tools") }
                },
            )
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(top = if (dark) 0.dp else pad.calculateTopPadding())) {
            when (current.kind) {
                Kind.IMAGE -> HorizontalPager(pager, Modifier.fillMaxSize(), userScrollEnabled = !zoomed,
                    key = { pictures.getOrNull(it)?.name ?: "#$it" }) { i ->
                    pictures.getOrNull(i)?.let { p -> ZoomImage((p as? Src.OnDisk)?.file ?: (p as Src.Shared).uri, p.name) { z -> zoomed = z } }
                }
                Kind.VIDEO, Kind.AUDIO -> Player(current, Modifier.fillMaxSize().padding(top = pad.calculateTopPadding()))
                Kind.PDF -> PdfView(current)
                Kind.TEXT -> TextView(current)
                else -> Box(Modifier.fillMaxSize().padding(16.dp)) { Preview(current) }
            }
        }
    }
    if (menu) ToolsSheet(listOf(current), onDismiss = { menu = false }, onOpenWith = { openWith(ctx, current) },
        onDetails = { dialog = "details" }, onDelete = if (current is Src.OnDisk) ({ dialog = "delete" }) else null,
        onTool = { runner.use(it, open) })
    if (wheel) {
        val tools = remember(current) { toolsFor(ctx, listOf(current)) }
        WheelOverlay(null, current.name, wheelSlices(tools, { runner.use(it, open) }, open = null,
            share = { shareAll(ctx, listOf(current)) }, openWith = { openWith(ctx, current) }, details = { dialog = "details" },
            delete = if (current is Src.OnDisk) ({ dialog = "delete" }) else null,
            float = if (current.kind == Kind.VIDEO || current.kind == Kind.IMAGE) ({ float(ctx, current) }) else null),
            onDismiss = { wheel = false })
    }
    FileDialogs(listOf(current), dialog, jobs, onClose = { dialog = null }, afterDelete = back)
}

/** ⋮: the file itself, then every tool that fits it, by group. */
@Composable
fun ToolsMenu(
    expanded: Boolean, item: Src, onDismiss: () -> Unit, onOpenWith: () -> Unit, onDetails: () -> Unit,
    onDelete: () -> Unit, onTool: (ToolDef) -> Unit,
) {
    val ctx = LocalContext.current
    val tools = remember(item) { toolsFor(ctx, listOf(item)) }
    DropdownMenu(expanded, onDismiss) {
        DropdownMenuItem(text = { Text("Open with…") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.OpenInNew, null) },
            onClick = { onDismiss(); onOpenWith() })
        DropdownMenuItem(text = { Text("Details") }, leadingIcon = { Icon(Icons.Default.Info, null) }, onClick = { onDismiss(); onDetails() })
        if (item is Src.OnDisk) DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Default.Delete, null) },
            onClick = { onDismiss(); onDelete() })
        tools.groupBy { it.group }.forEach { (group, list) ->
            HorizontalDivider()
            Text(group, Modifier.padding(horizontal = 16.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
            list.forEach { t ->
                DropdownMenuItem(text = { Text(t.label) }, leadingIcon = { Icon(t.icon, null) }, onClick = { onDismiss(); onTool(t) })
            }
        }
    }
}

/**
 * A picture like in any gallery: pinch to zoom (around your fingers), drag when zoomed, double-tap to zoom in or out.
 * While your fingers are down it follows them, even smaller than the screen; when you let go it glides back into
 * place (back to full view if smaller, back inside the edges if dragged too far).
 */
@Composable
fun ZoomImage(model: Any, desc: String, onZoomed: (Boolean) -> Unit) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val scale = remember { androidx.compose.animation.core.Animatable(1f) }
    val off = remember { androidx.compose.animation.core.Animatable(Offset.Zero, Offset.VectorConverter) }
    var box by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val springy = androidx.compose.animation.core.spring<Float>(dampingRatio = 0.85f, stiffness = 400f)
    val springyOff = androidx.compose.animation.core.spring<Offset>(dampingRatio = 0.85f, stiffness = 400f)

    fun limit(o: Offset, sc: Float): Offset {          // how far a zoomed picture may move before its edge shows
        val mx = box.width * (sc - 1f) / 2f
        val my = box.height * (sc - 1f) / 2f
        return Offset(o.x.coerceIn(-mx.coerceAtLeast(0f), mx.coerceAtLeast(0f)), o.y.coerceIn(-my.coerceAtLeast(0f), my.coerceAtLeast(0f)))
    }
    fun settle() = scope.launch {
        if (!off.value.x.isFinite() || !off.value.y.isFinite() || !scale.value.isFinite()) { scale.snapTo(1f); off.snapTo(Offset.Zero) }
        if (scale.value <= 1f) {
            launch { scale.animateTo(1f, springy) }
            off.animateTo(Offset.Zero, springyOff)
        } else {
            if (scale.value > 6f) launch { scale.animateTo(6f, springy) }
            off.animateTo(limit(off.value, minOf(scale.value, 6f)), springyOff)
        }
        onZoomed(scale.value > 1.01f)
    }

    AsyncImage(
        model = model, contentDescription = desc,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize()
            .onSizeChanged { box = it }
            .pointerInput(model) {
                detectTapGestures(onDoubleTap = { p ->
                    scope.launch {
                        if (scale.value > 1.01f) {
                            launch { scale.animateTo(1f, springy) }
                            off.animateTo(Offset.Zero, springyOff)
                            onZoomed(false)
                        } else {
                            val target = 2.5f
                            val center = Offset(box.width / 2f, box.height / 2f)
                            onZoomed(true)
                            launch { scale.animateTo(target, springy) }
                            off.animateTo(limit((center - p) * (target - 1f), target), springyOff)
                        }
                    }
                })
            }
            .pointerInput(model) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    var zooming = false
                    // follow the fingers with our own numbers (the animations catch up a moment later)
                    var sc = scale.value
                    var o = off.value
                    do {
                        val e = awaitPointerEvent()
                        val fingers = e.changes.count { it.pressed }
                        // one finger on an unzoomed picture: leave it to the pager (swipe to the next picture)
                        if (fingers >= 2 || (fingers == 1 && sc > 1.01f)) {
                            val c = e.calculateCentroid(useCurrent = true)
                            val zoom = e.calculateZoom()
                            val pan = e.calculatePan()
                            // the moment a finger lifts there's no middle point: skipping it keeps the picture
                            // from flying off (the black screen)
                            if (c.isSpecified && zoom.isFinite() && pan.x.isFinite() && pan.y.isFinite()) {
                                zooming = true
                                val center = Offset(box.width / 2f, box.height / 2f)
                                val newScale = (sc * zoom).coerceIn(0.4f, 10f)
                                val k = newScale / sc
                                val newOff = o + pan + (c - center - o) * (1f - k)
                                if (newOff.x.isFinite() && newOff.y.isFinite()) {
                                    sc = newScale; o = newOff
                                    val (a, b) = sc to o
                                    scope.launch { scale.snapTo(a); off.snapTo(b) }
                                    onZoomed(true)
                                }
                                e.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        }
                    } while (e.changes.any { it.pressed })
                    if (zooming) settle()
                }
            }
            .graphicsLayer(scaleX = scale.value, scaleY = scale.value, translationX = off.value.x, translationY = off.value.y),
    )
}

/** Video or music, with Android's player controls. */
@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun Player(s: Src, modifier: Modifier) {
    val ctx = LocalContext.current
    val player = remember(s) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(MediaTools.uriOf(s)))
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(s) { onDispose { player.release() } }
    pauseWhenGone(player, keepMusic = s.kind == Kind.AUDIO)
    // the float's ⏪ ⏯ ⏩ buttons
    FloatControls.Use(remember(player) { FloatControls.of(player) })
    DisposableEffect(player) {
        val l = object : androidx.media3.common.Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = FloatControls.refresh(ctx)
        }
        player.addListener(l); onDispose { player.removeListener(l) }
    }
    val inFloat = rememberInFloat()
    AndroidView(
        update = { it.useController = !inFloat },
        factory = { c ->
            PlayerView(c).apply {
                this.player = player
                if (s.kind == Kind.AUDIO) {
                    controllerShowTimeoutMs = 0          // music: the controls stay
                    controllerHideOnTouch = false
                    defaultArtwork = androidx.core.content.ContextCompat.getDrawable(c, io.github.ilukezippo.dragwheel.R.drawable.ic_launcher_fg)
                }
            }
        },
        modifier = modifier,
    )
}

/** All pages, one under the other; tap a page to see it full screen and zoom. */
@Composable
fun PdfView(s: Src) {
    val ctx = LocalContext.current
    val width = with(LocalDensity.current) { (LocalConfiguration.current.screenWidthDp.dp.toPx() * 1.5f).toInt() }
    var count by remember { mutableStateOf<Int?>(null) }
    val pages = remember { mutableStateMapOf<Int, Bitmap>() }
    var full by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(s) { count = withContext(Dispatchers.IO) { runCatching { PdfTools.pageCount(ctx, s) }.getOrDefault(0) } }
    val n = count
    if (n == null) { LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp)); return }
    LazyColumn(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant),
        contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items((0 until n).toList(), key = { it }) { i ->
            LaunchedEffect(i) {
                if (pages[i] == null) pages[i] = withContext(Dispatchers.IO) {
                    PdfTools.withRenderer(ctx, s) { r -> PdfTools.render(r, i, width) }
                }
            }
            val b = pages[i]
            if (b == null) Box(Modifier.fillMaxWidth().aspectRatio(0.707f).background(Color.White))
            else Image(b.asImageBitmap(), "Page ${i + 1}", Modifier.fillMaxWidth().background(Color.White).clickable { full = i },
                contentScale = ContentScale.FillWidth)
        }
    }
    full?.let { i ->
        val b = pages[i]
        if (b != null) androidx.compose.ui.window.Dialog(onDismissRequest = { full = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                ZoomImage(b, "Page ${i + 1}") {}
                Text("Page ${i + 1} of $n", Modifier.align(Alignment.BottomCenter).padding(16.dp), color = Color.White)
            }
        }
    }
}

@Composable
fun TextView(s: Src) {
    val ctx = LocalContext.current
    var text by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(s) {
        text = withContext(Dispatchers.IO) {
            runCatching {
                s.open(ctx).use { i ->
                    val buf = ByteArray(1_000_000)
                    var n = 0
                    while (n < buf.size) { val r = i.read(buf, n, buf.size - n); if (r < 0) break; n += r }
                    String(buf, 0, n) + if (n == buf.size) "\n…" else ""
                }
            }.getOrDefault("Can't read this file")
        }
    }
    val t = text
    if (t == null) LinearProgressIndicator(Modifier.fillMaxWidth().padding(16.dp))
    else Text(t, Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
}


/**
 * Float, as on Windows: the picture or video in a small window on top of your other apps
 * (Android's picture-in-picture: drag it anywhere, pinch to size it, tap it for its buttons).
 */
fun float(ctx: android.content.Context, s: Src) {
    val act = ctx.findActivity() ?: return
    val (w, h) = runCatching {
        if (s.kind == Kind.VIDEO) MediaTools.info(ctx, s).let { i -> if (i.rotation % 180 == 0) i.width to i.height else i.height to i.width }
        else io.github.ilukezippo.dragwheel.ImageTools.size(ctx, s) ?: (16 to 9)
    }.getOrDefault(16 to 9)
    val r = (w.toFloat() / h.coerceAtLeast(1)).coerceIn(1 / 2.3f, 2.3f)
    val params = FloatControls.builder(ctx)
        .setAspectRatio(android.util.Rational((r * 1000).toInt(), 1000))
        .build()
    runCatching { act.enterPictureInPictureMode(params) }
}

fun android.content.Context.findActivity(): androidx.activity.ComponentActivity? {
    var c: android.content.Context? = this
    while (c is android.content.ContextWrapper) {
        if (c is androidx.activity.ComponentActivity) return c
        c = c.baseContext
    }
    return null
}

/** The float was closed (or the app left): stop the video so it doesn't keep playing unseen. Music keeps playing. */
@Composable
fun pauseWhenGone(player: androidx.media3.common.Player, keepMusic: Boolean = false) {
    val owner = androidx.compose.ui.platform.LocalLifecycleOwner.current
    DisposableEffect(owner, player) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_STOP && !keepMusic) player.pause()
        }
        owner.lifecycle.addObserver(obs)
        onDispose { owner.lifecycle.removeObserver(obs) }
    }
}

/** True while the app is floating (picture-in-picture): the bars hide, only the picture or video shows. */
@Composable
fun rememberInFloat(): Boolean {
    val act = LocalContext.current.findActivity() ?: return false
    var pip by remember { mutableStateOf(act.isInPictureInPictureMode) }
    DisposableEffect(act) {
        val l = androidx.core.util.Consumer<androidx.core.app.PictureInPictureModeChangedInfo> { pip = it.isInPictureInPictureMode }
        act.addOnPictureInPictureModeChangedListener(l)
        onDispose { act.removeOnPictureInPictureModeChangedListener(l) }
    }
    return pip
}
