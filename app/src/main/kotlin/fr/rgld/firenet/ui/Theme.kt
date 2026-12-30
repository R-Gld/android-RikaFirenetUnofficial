package fr.rgld.firenet.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Colours of the fire itself, the same in both themes. */
object Ember {
    val Deep = Color(0xFFD9480F)
    val Bright = Color(0xFFFFA94D)
}

// Warm paper and charcoal: every neutral leans towards brown.
private val Light = lightColorScheme(
    primary = Color(0xFFB83A0A), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE0D0), onPrimaryContainer = Color(0xFF5C1C03),
    secondary = Color(0xFF75594B), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE0D0), onSecondaryContainer = Color(0xFF5C1C03),
    background = Color(0xFFF8F3EE), onBackground = Color(0xFF241C17),
    surface = Color(0xFFF8F3EE), onSurface = Color(0xFF241C17),
    surfaceVariant = Color(0xFFE9DFD7), onSurfaceVariant = Color(0xFF6A5B51),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFFFCF9),
    surfaceContainer = Color(0xFFFFFCF9), surfaceContainerHigh = Color(0xFFF1E9E2),
    surfaceContainerHighest = Color(0xFFE9DFD7),
    outline = Color(0xFF8D7D72), outlineVariant = Color(0xFFDCCFC5),
    error = Color(0xFFB3261E), errorContainer = Color(0xFFFBDEDB), onErrorContainer = Color(0xFF6B120D),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFFF9A5C), onPrimary = Color(0xFF3B1300),
    primaryContainer = Color(0xFF5A2408), onPrimaryContainer = Color(0xFFFFD9C4),
    secondary = Color(0xFFDDBFAF), onSecondary = Color(0xFF3E2B20),
    secondaryContainer = Color(0xFF5A2408), onSecondaryContainer = Color(0xFFFFD9C4),
    background = Color(0xFF15110F), onBackground = Color(0xFFF2EAE4),
    surface = Color(0xFF15110F), onSurface = Color(0xFFF2EAE4),
    surfaceVariant = Color(0xFF3A312B), onSurfaceVariant = Color(0xFFB9ABA1),
    surfaceContainerLowest = Color(0xFF100D0B), surfaceContainerLow = Color(0xFF1D1815),
    surfaceContainer = Color(0xFF211B18), surfaceContainerHigh = Color(0xFF2B2420),
    surfaceContainerHighest = Color(0xFF3A312B),
    outline = Color(0xFF8E7F75), outlineVariant = Color(0xFF453A33),
    error = Color(0xFFFFB4AB), errorContainer = Color(0xFF5F1512), onErrorContainer = Color(0xFFFFDAD6),
)

@Composable
fun FirenetTheme(content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
