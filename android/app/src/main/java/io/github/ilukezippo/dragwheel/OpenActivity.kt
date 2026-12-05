package io.github.ilukezippo.dragwheel

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.ilukezippo.dragwheel.ui.App
import io.github.ilukezippo.dragwheel.ui.DragWheelTheme
import io.github.ilukezippo.dragwheel.ui.Screen

/** A file opened with DragWheel ("Open with") or shared to it from any app: straight to what you can do with it. */
class OpenActivity : ComponentActivity() {
    companion object {
        const val EXTRA_PATH = "path"      // a file on the phone (a Float widget's file)
        const val EXTRA_FLOAT = "float"    // play it floating straight away
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val path = intent.getStringExtra(EXTRA_PATH)
        val items = if (path != null) listOf(Src.OnDisk(java.io.File(path))) else sourcesOf(intent)
        // a shared link (YouTube's Share → DragWheel): play it floating
        val link = if (items.isEmpty() && intent.action == Intent.ACTION_SEND)
            intent.getStringExtra(Intent.EXTRA_TEXT)?.let { io.github.ilukezippo.dragwheel.ui.firstLink(it) } else null
        val first: Screen? = when {
            link != null -> Screen.Link(link)
            path != null -> items.single().let { if (io.github.ilukezippo.dragwheel.ui.viewable(it))
                Screen.View(it, wheel = false, float = intent.getBooleanExtra(EXTRA_FLOAT, false)) else Screen.Files(items) }
            else -> null
        }
        if (items.isEmpty() && link == null) {
            android.widget.Toast.makeText(this, "Nothing to open", android.widget.Toast.LENGTH_SHORT).show()
            finish(); return
        }
        setContent { DragWheelTheme { App(opened = items, onClose = { finish() }, first = first) } }
    }

    // the float was closed with its ✕: close this too, so nothing keeps playing unseen
    private var floated = false
    override fun onPictureInPictureModeChanged(inFloat: Boolean, newConfig: android.content.res.Configuration) {
        super.onPictureInPictureModeChanged(inFloat, newConfig)
        if (inFloat) floated = true
        else if (!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) finish()
    }
    override fun onStop() {
        super.onStop()
        if (floated && !isInPictureInPictureMode) finish()
    }
    override fun onResume() { super.onResume(); if (!isInPictureInPictureMode) floated = false }

    private fun sourcesOf(i: Intent): List<Src> {
        val uris = mutableListOf<Uri>()
        when (i.action) {
            Intent.ACTION_VIEW -> i.data?.let { uris += it }
            Intent.ACTION_SEND -> streamExtra(i)?.let { uris += it }
            Intent.ACTION_SEND_MULTIPLE -> uris += streamListExtra(i)
        }
        if (uris.isEmpty()) i.clipData?.let { c -> for (k in 0 until c.itemCount) c.getItemAt(k).uri?.let { uris += it } }
        return uris.distinct().mapNotNull { runCatching { Src.from(this, it, i.type) }.getOrNull() }
    }

    @Suppress("DEPRECATION")
    private fun streamExtra(i: Intent): Uri? =
        if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        else i.getParcelableExtra(Intent.EXTRA_STREAM)

    @Suppress("DEPRECATION")
    private fun streamListExtra(i: Intent): List<Uri> =
        (if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
         else i.getParcelableArrayListExtra(Intent.EXTRA_STREAM)) ?: emptyList()
}
