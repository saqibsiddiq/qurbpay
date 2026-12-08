package qurbpay.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF0B5D51),
    onPrimary = Color.White,
    tertiaryContainer = Color(0xFFFFE9B8),
    onTertiaryContainer = Color(0xFF3D2E00),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF84D6C6),
    onPrimary = Color(0xFF00382F),
    tertiaryContainer = Color(0xFF574400),
    onTertiaryContainer = Color(0xFFFFE9B8),
)

@Composable
fun QurbPayTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) DarkColors else LightColors, content = content)
}
