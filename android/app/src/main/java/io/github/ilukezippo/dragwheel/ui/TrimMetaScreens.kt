package io.github.ilukezippo.dragwheel.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import io.github.ilukezippo.dragwheel.Kind
import io.github.ilukezippo.dragwheel.MediaTools
import io.github.ilukezippo.dragwheel.MetaTools
import io.github.ilukezippo.dragwheel.Src
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private fun clock(ms: Long): String {
    val s = ms / 1000
    val tenth = (ms % 1000) / 100
    return DateUtils.formatElapsedTime(s) + ".$tenth"
}

/** Trim a video or song: the player shows the spot you're moving, the slider picks the part to keep. */
@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrimScreen(item: Src, back: () -> Unit, run: (String, Work) -> Unit) {
    val ctx = LocalContext.current
    var duration by remember { mutableStateOf(0L) }
    var range by remember { mutableStateOf(0f..1f) }
    var saving by remember { mutableStateOf(false) }
    val player = remember(item) {
        ExoPlayer.Builder(ctx).build().apply { setMediaItem(MediaItem.fromUri(MediaTools.uriOf(item))); prepare() }
    }
    DisposableEffect(item) { onDispose { player.release() } }
    LaunchedEffect(item) {
        duration = withContext(Dispatchers.IO) { runCatching { MediaTools.info(ctx, item).durationMs }.getOrDefault(0L) }
    }
    // playing the part stops at its end
    LaunchedEffect(player, range, duration) {
        while (true) {
            if (player.isPlaying && duration > 0 && player.currentPosition >= (range.endInclusive * duration).toLong()) {
                player.pause(); player.seekTo((range.start * duration).toLong())
            }
            delay(100)
        }
    }
    val startMs = (range.start * duration).toLong()
    val endMs = (range.endInclusive * duration).toLong()

    Scaffold(topBar = {
        TopAppBar(title = { Text("Trim") }, navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } })
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            AndroidView(factory = { c ->
                PlayerView(c).apply { this.player = player; useController = false; if (item.kind == Kind.AUDIO) {
                    defaultArtwork = androidx.core.content.ContextCompat.getDrawable(c, io.github.ilukezippo.dragwheel.R.drawable.ic_launcher_fg) } }
            }, modifier = Modifier.fillMaxWidth().weight(1f))
            if (duration == 0L) LinearProgressIndicator(Modifier.fillMaxWidth())
            else {
                RangeSlider(
                    value = range,
                    onValueChange = { r ->
                        val moved = if (r.start != range.start) r.start else r.endInclusive
                        range = r
                        player.pause(); player.seekTo((moved * duration).toLong())       // show that spot
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("${clock(startMs)} → ${clock(endMs)}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Text("keeps ${clock(endMs - startMs)}", style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(onClick = {
                    if (player.isPlaying) player.pause() else { player.seekTo(startMs); player.play() }
                }, modifier = Modifier.fillMaxWidth()) { Text("Play the part") }
                Button(onClick = { saving = true }, modifier = Modifier.fillMaxWidth(), enabled = endMs - startMs > 100) { Text("Save") }
            }
        }
    }
    if (saving) SaveChoiceDialog(onDismiss = { saving = false }) { overwrite ->
        saving = false
        player.pause()
        val edit = MediaTools.Edit(startMs = startMs, endMs = endMs)
        run("Trimming…") { p ->
            val before = io.github.ilukezippo.dragwheel.Storage.overwrite
            io.github.ilukezippo.dragwheel.Storage.overwrite = overwrite
            try { MediaTools.run(ctx, item, edit, "trimmed", p) } finally { io.github.ilukezippo.dragwheel.Storage.overwrite = before }
        }
        back()
    }
}

/** The information stored in a photo, song, video or PDF, to read and change. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MetaScreen(item: Src, back: () -> Unit, run: (String, Work) -> Unit) {
    val ctx = LocalContext.current
    var fields by remember { mutableStateOf<List<MetaTools.Field>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val values = remember { mutableStateMapOf<String, String>() }
    var saving by remember { mutableStateOf(false) }
    LaunchedEffect(item) {
        withContext(Dispatchers.IO) {
            runCatching { MetaTools.read(ctx, item) }
                .onSuccess { f -> fields = f; f.forEach { values[it.key] = it.value } }
                .onFailure { error = it.message ?: "Can't read this file's information" }
        }
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Edit info") }, navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } })
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(item.name, style = MaterialTheme.typography.titleMedium)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            val f = fields
            if (f == null && error == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            f?.forEach { field ->
                OutlinedTextField(
                    value = values[field.key] ?: "", onValueChange = { values[field.key] = it },
                    label = { Text(field.label) }, placeholder = { if (field.hint.isNotEmpty()) Text(field.hint) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
            }
            if (f != null) Button(onClick = { saving = true }, modifier = Modifier.fillMaxWidth()) { Text("Save") }
        }
    }
    if (saving) SaveChoiceDialog(onDismiss = { saving = false }) { overwrite ->
        saving = false
        val changed = fields.orEmpty().filter { (values[it.key] ?: "") != it.value }.associate { it.key to (values[it.key] ?: "") }
        run("Saving the info…") { MetaTools.write(ctx, item, changed, overwrite) }
        back()
    }
}

/** Give a video another sound: pick a song, replace the sound or mix it in, set its volume. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundScreen(item: Src, back: () -> Unit, run: (String, Work) -> Unit) {
    val ctx = LocalContext.current
    var song by remember { mutableStateOf<Src?>(null) }
    var mix by remember { mutableStateOf(false) }
    var volume by remember { mutableStateOf(1f) }
    var saving by remember { mutableStateOf(false) }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) song = runCatching { Src.from(ctx, uri) }.getOrNull()
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Change sound") }, navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } })
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(item.name, style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = { pick.launch("audio/*") }, modifier = Modifier.fillMaxWidth()) {
                Text(song?.let { "Sound: ${it.name}" } ?: "Pick a song or sound…")
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.FilterChip(selected = !mix, onClick = { mix = false }, label = { Text("Replace the sound") })
                androidx.compose.material3.FilterChip(selected = mix, onClick = { mix = true }, label = { Text("Mix with the video's sound") })
            }
            Text("Song volume: ${(volume * 100).toInt()}%")
            androidx.compose.material3.Slider(volume, { volume = it }, valueRange = 0.1f..2f)
            Text("The song repeats if it's shorter than the video, and stops where the video ends.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = { saving = true }, enabled = song != null, modifier = Modifier.fillMaxWidth()) { Text("Save") }
        }
    }
    if (saving) SaveChoiceDialog(onDismiss = { saving = false }) { overwrite ->
        saving = false
        val s = song ?: return@SaveChoiceDialog
        val m = mix; val v = volume
        run("Changing the sound…") { p ->
            val before = io.github.ilukezippo.dragwheel.Storage.overwrite
            io.github.ilukezippo.dragwheel.Storage.overwrite = overwrite
            try { io.github.ilukezippo.dragwheel.Ff.replaceAudio(ctx, item, s, m, v, p) }
            finally { io.github.ilukezippo.dragwheel.Storage.overwrite = before }
        }
        back()
    }
}
