package io.github.ilukezippo.dragwheel.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Orange = Color(0xFFFF8C1A)
val OrangeDeep = Color(0xFFF26A00)

private val Light = lightColorScheme(
    primary = OrangeDeep, onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE3C7), onPrimaryContainer = Color(0xFF3A1A00),
    secondary = Color(0xFF3A3B41), onSecondary = Color.White,
    secondaryContainer = Color(0xFFEDEEF0), onSecondaryContainer = Color(0xFF1C1C20),
    surface = Color.White, background = Color.White,
    surfaceVariant = Color(0xFFF6F7F8), onSurfaceVariant = Color(0xFF5A5C63),
)

private val Dark = darkColorScheme(
    primary = Orange, onPrimary = Color(0xFF231000),
    primaryContainer = Color(0xFF5A2E00), onPrimaryContainer = Color(0xFFFFDCC0),
    secondary = Color(0xFFC9CAD0), onSecondary = Color(0xFF1C1C20),
    secondaryContainer = Color(0xFF34363C), onSecondaryContainer = Color(0xFFF1F1F3),
    surface = Color(0xFF1C1C20), background = Color(0xFF1C1C20),
    surfaceVariant = Color(0xFF26272C), onSurfaceVariant = Color(0xFFB4B6BD),
)

@Composable
fun DragWheelTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}
