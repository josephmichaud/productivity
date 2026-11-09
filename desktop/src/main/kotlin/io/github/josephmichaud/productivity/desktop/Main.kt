package io.github.josephmichaud.productivity.desktop

import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.defaultScrollbarStyle
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Buffer",
        state = rememberWindowState(width = 900.dp, height = 700.dp),
    ) {
        // Always light for now, whatever Windows' dark/light setting is
        MaterialTheme(colorScheme = lightColorScheme()) {
            // Compose's default scrollbars are translucent black, which can't be seen in dark mode
            val onSurface = MaterialTheme.colorScheme.onSurface
            val scrollbarStyle = defaultScrollbarStyle().copy(
                unhoverColor = onSurface.copy(alpha = 0.25f),
                hoverColor = onSurface.copy(alpha = 0.5f),
            )
            CompositionLocalProvider(LocalScrollbarStyle provides scrollbarStyle) {
                Surface(Modifier.fillMaxSize()) {
                    BufferApp()
                }
            }
        }
    }
}
