package io.github.ilukezippo.dragwheel.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.ilukezippo.dragwheel.Sounds

/** Settings → Sounds, as on Windows: wheel sounds on/off, their style and volume, and the sound when a job finishes. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(back: () -> Unit) {
    val ctx = LocalContext.current
    var on by remember { mutableStateOf(Sounds.on(ctx)) }
    var pack by remember { mutableStateOf(Sounds.pack(ctx)) }
    var volume by remember { mutableStateOf(Sounds.volume(ctx).toFloat()) }
    var finish by remember { mutableStateOf(Sounds.finishOn(ctx)) }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Settings") }, navigationIcon = { IconButton(onClick = back) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } })
    }) { pad ->
        Column(Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Sounds", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Wheel sounds", Modifier.weight(1f))
                Switch(on, { on = it; Sounds.set(ctx, on = it); if (it) Sounds.play(ctx, "select") })
            }
            Text("Style", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Sounds.PACKS.forEach { (k, label) ->
                    FilterChip(selected = pack == k, enabled = on, onClick = {
                        pack = k; Sounds.set(ctx, pack = k); Sounds.play(ctx, "open", k, volume.toInt())
                    }, label = { Text(label) })
                }
            }
            Text("Volume: ${volume.toInt()}%", style = MaterialTheme.typography.labelLarge)
            Slider(volume, { volume = it }, valueRange = 0f..100f, enabled = on,
                onValueChangeFinished = { Sounds.set(ctx, volume = volume.toInt()); Sounds.play(ctx, "tick", pack, volume.toInt()) },
                modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sound when a job finishes", Modifier.weight(1f))
                Switch(finish, { finish = it; Sounds.set(ctx, finish = it) })
            }
        }
    }
}
