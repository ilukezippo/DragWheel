package io.github.ilukezippo.dragwheel

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.ilukezippo.dragwheel.ui.DragWheelTheme
import java.io.File

/** Adding a Float widget (or changing it): what should it show? */
class FloatActivity : ComponentActivity() {
    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        setResult(Activity.RESULT_CANCELED, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) { finish(); return }

        fun done(f: Floated) {
            FloatWidget.set(this, widgetId, f)
            FloatWidget.draw(this, AppWidgetManager.getInstance(this), widgetId)
            setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId))
            finish()
        }

        setContent {
            DragWheelTheme {
                var link by remember { mutableStateOf("") }
                var asking by remember { mutableStateOf(false) }
                val pickFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    val path = uri?.let { pathOf(it) }
                    if (path != null) done(Floated("file", path, File(path).name))
                }
                val pickMedia = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
                    val path = uri?.let { mediaPath(it) ?: pathOf(it) }
                    if (path != null) done(Floated("file", path, File(path).name))
                }
                val pickFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                    val path = uri?.let { treePath(it) }
                    if (path != null) done(Floated("folder", path, File(path).name.ifEmpty { "Internal storage" }))
                }
                Scaffold(topBar = { TopAppBar(title = { Text("What should float here?") }, actions = {
                    TextButton(onClick = { finish() }) { Text("Cancel") }
                }) }) { pad ->
                    Column(Modifier.fillMaxSize().padding(pad).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Choice(Icons.Outlined.Image, "A picture or video") {
                            pickMedia.launch(androidx.activity.result.PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
                        }
                        Choice(Icons.AutoMirrored.Outlined.InsertDriveFile, "A file") { pickFile.launch(arrayOf("*/*")) }
                        Choice(Icons.Outlined.Folder, "A folder") { pickFolder.launch(null) }
                        Choice(Icons.Outlined.Link, "A link") { asking = true }
                        if (asking) {
                            OutlinedTextField(link, { link = it }, label = { Text("Link") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                            Button(onClick = {
                                val url = link.trim().let { if (it.contains("://")) it else "https://$it" }
                                done(Floated("link", url, Uri.parse(url).host?.removePrefix("www.") ?: url))
                            }, enabled = link.isNotBlank()) { Text("Float it") }
                        }
                        Text("Pictures show on your home screen; a video shows a frame — tap it to play it floating over your apps.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Choice(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
        FilledTonalButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
            Icon(icon, null); androidx.compose.foundation.layout.Spacer(Modifier.padding(6.dp)); Text(label)
        }
    }

    /** A picked document on the phone's storage, as a path (DragWheel reads files directly with all-files access). */
    private fun pathOf(uri: Uri): String? = runCatching {
        val id = DocumentsContract.getDocumentId(uri)
        docIdPath(id)
    }.getOrNull() ?: copyIn(uri)

    private fun treePath(uri: Uri): String? = runCatching { docIdPath(DocumentsContract.getTreeDocumentId(uri)) }.getOrNull()

    /** "primary:DCIM/Camera" → /storage/emulated/0/DCIM/Camera; "1A2B-3C4D:Music" → /storage/1A2B-3C4D/Music;
     *  "image:1234" (Images, Videos, Recent) → that photo's real path. */
    private fun docIdPath(id: String): String? {
        if (id.startsWith("raw:")) return id.removePrefix("raw:")
        val (vol0, rest) = id.substringBefore(':') to id.substringAfter(':', "")
        if (vol0 in setOf("image", "video", "audio", "document") && rest.toLongOrNull() != null) return mediaIdPath(rest.toLong())
        val vol = id.substringBefore(':')
        val rel = id.substringAfter(':', "")
        val root = if (vol == "primary") Storage.internal.path else "/storage/$vol"
        return File(root, rel).takeIf { it.exists() && real(it.path) }?.path
    }

    /**
     * The photo picker gives its own links whose "path" is a temporary stand-in (…/.transforms/synthetic/picker/…)
     * that disappears later — the widget then said "not found". The link ends with the photo's number in
     * Android's media index: look up the real file there.
     */
    private fun mediaPath(uri: Uri): String? {
        uri.lastPathSegment?.toLongOrNull()?.let { id -> mediaIdPath(id)?.let { return it } }
        return runCatching {
            contentResolver.query(uri, arrayOf(android.provider.MediaStore.MediaColumns.DATA), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }?.takeIf { real(it) }
        }.getOrNull()
    }

    private fun mediaIdPath(id: Long): String? = runCatching {
        contentResolver.query(android.provider.MediaStore.Files.getContentUri("external"),
            arrayOf(android.provider.MediaStore.MediaColumns.DATA), "${android.provider.BaseColumns._ID}=?", arrayOf(id.toString()), null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }?.takeIf { real(it) }
    }.getOrNull()

    /** A real file that stays (not one of Android's temporary stand-ins). */
    private fun real(path: String) = !path.contains("/.transforms/") && File(path).exists()

    /** A file we can't find a path for (from another app): a copy kept by DragWheel. */
    private fun copyIn(uri: Uri): String? = runCatching {
        val s = Src.from(this, uri)
        val dir = File(filesDir, "floats").apply { mkdirs() }
        val f = Storage.uniqueIn(dir, s.name)
        s.open(this).use { i -> f.outputStream().use { i.copyTo(it) } }
        f.path
    }.getOrNull()
}
