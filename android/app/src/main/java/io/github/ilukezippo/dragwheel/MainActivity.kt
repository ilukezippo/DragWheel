package io.github.ilukezippo.dragwheel

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.ilukezippo.dragwheel.ui.App
import io.github.ilukezippo.dragwheel.ui.DragWheelTheme

/** The file manager. */
class MainActivity : ComponentActivity() {
    companion object { const val EXTRA_DIR = "dir" }      // a folder to open (a Float widget's folder)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        show(intent)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.hasExtra(EXTRA_DIR)) show(intent)
    }

    private fun show(i: android.content.Intent) {
        val dir = i.getStringExtra(EXTRA_DIR)?.let { java.io.File(it) }?.takeIf { it.isDirectory }
        setContent {
            DragWheelTheme {
                androidx.compose.runtime.key(dir?.path) {
                    App(opened = null, onClose = null, first = dir?.let { io.github.ilukezippo.dragwheel.ui.Screen.Browse(it) })
                }
            }
        }
    }
}
