package qurbpay.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Roles with a fixed meaning: tertiary (amber) is for anything uncertain, error (red) for refusals and deletion.
internal val LightColors = lightColorScheme(
    primary = Color(0xFF0A4F46),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCFE9E2),
    onPrimaryContainer = Color(0xFF06302B),
    secondary = Color(0xFF4A635E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDDE7E3),
    onSecondaryContainer = Color(0xFF1B2B28),
    tertiary = Color(0xFF8A5A00),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE7B3),
    onTertiaryContainer = Color(0xFF3B2700),
    error = Color(0xFFA8261C),
    errorContainer = Color(0xFFFBDDD9),
    onErrorContainer = Color(0xFF4A0B06),
    background = Color(0xFFF7F9F7),
    onBackground = Color(0xFF131C1A),
    surface = Color(0xFFF7F9F7),
    onSurface = Color(0xFF131C1A),
    onSurfaceVariant = Color(0xFF52615D),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFEEF2F0),
    surfaceContainerHigh = Color(0xFFE7ECEA),
    surfaceContainerHighest = Color(0xFFE0E7E4),
    outline = Color(0xFF788682),
    outlineVariant = Color(0xFFD5DDDA),
)

internal val DarkColors = darkColorScheme(
    primary = Color(0xFF8FD8C8),
    onPrimary = Color(0xFF06302B),
    primaryContainer = Color(0xFF114A42),
    onPrimaryContainer = Color(0xFFCFE9E2),
    secondary = Color(0xFFB2C8C2),
    onSecondary = Color(0xFF1E302C),
    secondaryContainer = Color(0xFF2B3D39),
    onSecondaryContainer = Color(0xFFDDE7E3),
    tertiary = Color(0xFFF5C463),
    onTertiary = Color(0xFF3B2700),
    tertiaryContainer = Color(0xFF523A06),
    onTertiaryContainer = Color(0xFFFFE7B3),
    error = Color(0xFFFFB4AA),
    errorContainer = Color(0xFF6B1B13),
    onErrorContainer = Color(0xFFFBDDD9),
    background = Color(0xFF0E1513),
    onBackground = Color(0xFFE2E9E6),
    surface = Color(0xFF0E1513),
    onSurface = Color(0xFFE2E9E6),
    onSurfaceVariant = Color(0xFFA9B8B3),
    surfaceContainerLowest = Color(0xFF0A100E),
    surfaceContainerLow = Color(0xFF17201D),
    surfaceContainer = Color(0xFF1B2522),
    surfaceContainerHigh = Color(0xFF242F2B),
    surfaceContainerHighest = Color(0xFF2E3A36),
    outline = Color(0xFF83918D),
    outlineVariant = Color(0xFF34413D),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
)

// The phone's own font covers Hindi and needs no download. "tnum" keeps digits in amounts equally wide.
private val AppTypography = Typography().run {
    copy(
        displaySmall = displaySmall.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum", letterSpacing = (-0.5).sp),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp),
        labelLarge = labelLarge.copy(letterSpacing = 0.sp),
        bodyLarge = bodyLarge.copy(letterSpacing = 0.1.sp),
        bodyMedium = bodyMedium.copy(letterSpacing = 0.1.sp),
    )
}

@Composable
fun QurbPayTheme(
    light: ColorScheme = LightColors,
    dark: ColorScheme = DarkColors,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) dark else light,
        shapes = AppShapes,
        typography = AppTypography,
        content = content,
    )
}
