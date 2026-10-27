package io.github.josephmichaud.productivity.desktop

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import io.github.josephmichaud.productivity.desktop.day.DayScreen

fun main() = application {
    Window(
        onCloseRequest = ::exitApplication,
        title = "Buffer",
        state = rememberWindowState(width = 900.dp, height = 700.dp),
    ) {
        // Follow Windows' dark/light setting
        MaterialTheme(colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()) {
            Surface(Modifier.fillMaxSize()) {
                DayScreen()
            }
        }
    }
}
