package io.github.ilukezippo.dragwheel.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

/** The YouTube video ID in a link (youtube.com/watch?v=…, youtu.be/…, /shorts/…, /live/…, /embed/…), or null. */
fun youtubeId(url: String): String? {
    val u = runCatching { Uri.parse(url.trim()) }.getOrNull() ?: return null
    val host = u.host?.removePrefix("www.")?.removePrefix("m.")?.removePrefix("music.") ?: return null
    val id = when {
        host == "youtu.be" -> u.pathSegments.firstOrNull()
        host.endsWith("youtube.com") || host.endsWith("youtube-nocookie.com") -> u.getQueryParameter("v")
            ?: u.pathSegments.let { p -> if (p.size >= 2 && p[0] in setOf("shorts", "live", "embed", "v")) p[1] else null }
        else -> null
    }
    return id?.takeIf { Regex("[A-Za-z0-9_-]{6,}").matches(it) }
}

/** The first web link in shared text ("Look at this https://youtu.be/… !"). */
fun firstLink(text: String): String? = Regex("https?://\\S+").find(text)?.value?.trimEnd('.', ',', ')', '!', '"', '\'')

private val VIDEO_EXT = setOf("mp4", "m4v", "webm", "mkv", "mov", "m3u8", "mpd", "mp3", "m4a", "aac", "ogg", "opus", "wav", "flac")

/**
 * A shared link played in DragWheel and floated over your apps: YouTube through YouTube's own embedded player,
 * a direct video or song link through the video player. Other links open in the browser.
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkScreen(url: String, back: () -> Unit) {
    val ctx = LocalContext.current
    val yt = remember(url) { youtubeId(url) }
    val direct = remember(url) { Uri.parse(url).lastPathSegment?.substringAfterLast('.', "")?.lowercase() in VIDEO_EXT }
    val inFloat = rememberInFloat()

    LaunchedEffect(url) {
        if (yt == null && !direct) {             // a web page: the browser is the right place for it
            runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url))) }
            back(); return@LaunchedEffect
        }
        delay(1500)                             // let it start, then float
        floatVideo(ctx, 16, 9)
    }

    Scaffold(
        containerColor = Color.Black,
        topBar = {
            if (!inFloat) TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black, titleContentColor = Color.White,
                    navigationIconContentColor = Color.White, actionIconContentColor = Color.White),
                title = { Text(if (yt != null) "YouTube" else (Uri.parse(url).lastPathSegment ?: url), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton(onClick = { floatVideo(ctx, 16, 9) }) { Icon(Icons.Default.PictureInPictureAlt, "Float") }
                    IconButton(onClick = { runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url))) } }) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open in the app")
                    }
                },
            )
        },
    ) { pad ->
        Box(Modifier.fillMaxSize().padding(if (inFloat) androidx.compose.foundation.layout.PaddingValues() else pad).background(Color.Black)) {
            if (yt != null) {
                val web = remember {
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.mediaPlaybackRequiresUserGesture = false
                        webChromeClient = WebChromeClient()
                        webViewClient = object : WebViewClient() {
                            // links inside the player (the YouTube logo, "Watch on YouTube") open in the YouTube app
                            override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean {
                                runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, request.url)) }
                                return true
                            }
                        }
                        setBackgroundColor(android.graphics.Color.BLACK)
                        val html = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
                            <style>html,body{margin:0;height:100%;background:#000}iframe{position:fixed;inset:0;width:100%;height:100%;border:0}</style></head>
                            <body><iframe src="https://www.youtube-nocookie.com/embed/$yt?autoplay=1&playsinline=1&rel=0&modestbranding=1"
                            allow="autoplay; encrypted-media; picture-in-picture; fullscreen" allowfullscreen
                            referrerpolicy="strict-origin-when-cross-origin"></iframe></body></html>"""
                        // YouTube's player needs to know which site it's on: DragWheel's website
                        loadDataWithBaseURL("https://ilukezippo.github.io/", html, "text/html", "utf-8", null)
                    }
                }
                DisposableEffect(Unit) { onDispose { web.destroy() } }
                AndroidView(factory = { web }, modifier = Modifier.fillMaxSize())
            } else if (direct) {
                val player = remember { ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(url)); prepare(); playWhenReady = true } }
                DisposableEffect(Unit) { onDispose { player.release() } }
                AndroidView(factory = { c -> PlayerView(c).apply { this.player = player } }, update = { it.useController = !inFloat },
                    modifier = Modifier.fillMaxSize())
            }
        }
    }
}

/** Float with a given shape (width : height). */
fun floatVideo(ctx: android.content.Context, w: Int, h: Int) {
    val act = ctx.findActivity() ?: return
    runCatching {
        act.enterPictureInPictureMode(android.app.PictureInPictureParams.Builder().setAspectRatio(android.util.Rational(w, h)).build())
    }
}
