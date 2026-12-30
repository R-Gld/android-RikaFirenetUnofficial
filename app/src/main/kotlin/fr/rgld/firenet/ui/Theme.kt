package fr.rgld.firenet.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val Light = lightColorScheme(
    primary = Color(0xFFB34700),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDBC9),
    onPrimaryContainer = Color(0xFF3A1300),
    secondaryContainer = Color(0xFFFFDBC9),
    onSecondaryContainer = Color(0xFF3A1300),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFFB74D),
    onPrimary = Color(0xFF452B00),
    primaryContainer = Color(0xFF6B3A00),
    onPrimaryContainer = Color(0xFFFFDDB8),
    secondaryContainer = Color(0xFF6B3A00),
    onSecondaryContainer = Color(0xFFFFDDB8),
)

@Composable
fun FirenetTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
