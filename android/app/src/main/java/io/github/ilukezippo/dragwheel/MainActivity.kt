package io.github.ilukezippo.dragwheel

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import io.github.ilukezippo.dragwheel.ui.App
import io.github.ilukezippo.dragwheel.ui.DragWheelTheme

/** The file manager. */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { DragWheelTheme { App(opened = null, onClose = null) } }
    }
}
