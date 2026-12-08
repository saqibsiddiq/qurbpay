package qurbpay.app

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/** QurbSpace's colours, so that the two apps are one family. [text3] is darker here, so that small print is readable. */
data class QurbColors(
    val bg: Color,
    val surface: Color,
    val surface2: Color,
    val text: Color,
    val text2: Color,
    val text3: Color,
    val border: Color,
    val green: Color,
    /** Behind white words. In dark it is deeper than [green], so that they still read. */
    val button: Color,
    val greenSoft: Color,
    val healthy: Color,
    val healthyRing: Color,
    val attention: Color,
    val attentionBg: Color,
    val attentionRing: Color,
    val error: Color,
    val errorBg: Color,
    val errorRing: Color,
    val neutral: Color,
    val neutralBg: Color,
    val neutralRing: Color,
    val offline: Color,
    val glow: Color,
    val glowLow: Color,
    val cool: Color,
    val warm: Color,
)

private val Light = QurbColors(
    bg = Color(0xFFF6F6F3),
    surface = Color(0xFFFFFFFF),
    surface2 = Color(0xFFEFEFEA),
    text = Color(0xFF161815),
    text2 = Color(0xFF5C605A),
    text3 = Color(0xFF6F736B),
    border = Color(0xFFE4E4DE),
    green = Color(0xFF2F6B57),
    button = Color(0xFF2F6B57),
    greenSoft = Color(0xFFE6EFEA),
    healthy = Color(0xFF287052),
    healthyRing = Color(0x38287052),
    attention = Color(0xFF946A24),
    attentionBg = Color(0xFFF6EEDB),
    attentionRing = Color(0x4D946A24),
    error = Color(0xFFB0443A),
    errorBg = Color(0xFFF7E8E5),
    errorRing = Color(0x38A3423A),
    neutral = Color(0xFF626A68),
    neutralBg = Color(0xFFECEEEC),
    neutralRing = Color(0x38626A68),
    offline = Color(0xFFD64545),
    glow = Color(0x476FAF98),
    glowLow = Color(0x1F6FAF98),
    cool = Color(0x6BC4D0D8),
    warm = Color(0x8CEADEC4),
)

private val Dark = QurbColors(
    bg = Color(0xFF0F1311),
    surface = Color(0xFF171C19),
    surface2 = Color(0xFF1E2420),
    text = Color(0xFFECF0ED),
    text2 = Color(0xFFB5BDB8),
    text3 = Color(0xFF8F9993),
    border = Color(0xFF2A312D),
    green = Color(0xFF55AB8B),
    button = Color(0xFF357A61),
    greenSoft = Color(0xFF18271F),
    healthy = Color(0xFF74C29B),
    healthyRing = Color(0x4074C29B),
    attention = Color(0xFFD9A64A),
    attentionBg = Color(0xFF2A2316),
    attentionRing = Color(0x4DDCB064),
    error = Color(0xFFEF6B5D),
    errorBg = Color(0xFF2B1715),
    errorRing = Color(0x40E5847A),
    neutral = Color(0xFFA2AAA7),
    neutralBg = Color(0xFF232625),
    neutralRing = Color(0x40A2AAA7),
    offline = Color(0xFFEC6B6B),
    glow = Color(0x386FAF98),
    glowLow = Color(0x186FAF98),
    cool = Color(0x4D1E262E),
    warm = Color(0x663A3224),
)

private val LocalColors = staticCompositionLocalOf { Light }

/** Inter covers Latin only. Android falls back to the phone's own font for Hindi. */
private val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
)

private fun style(size: Double, line: Int, weight: FontWeight = FontWeight.Normal, spacing: Double = 0.0) =
    TextStyle(fontFamily = Inter, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = spacing.em)

object Qurb {
    val colors: QurbColors
        @Composable get() = LocalColors.current

    /** An amount of money, the largest thing on its screen. Digits are equally wide. */
    val amount = style(44.0, 52, FontWeight.SemiBold, -0.02).copy(fontFeatureSettings = "tnum")
    val hero = style(26.0, 32, FontWeight.SemiBold, -0.02)
    val title = style(20.0, 26, FontWeight.SemiBold, -0.01)
    val section = style(17.0, 23, FontWeight.SemiBold)
    val body = style(15.5, 22)
    val name = style(15.5, 21, FontWeight.Medium)
    val quiet = style(14.5, 21)
    val meta = style(12.5, 17)
    val button = style(17.0, 22, FontWeight.SemiBold)

    val gutter = 20.dp
    val radiusM = RoundedCornerShape(14.dp)
    val radiusL = RoundedCornerShape(20.dp)
    val sheet = RoundedCornerShape(24.dp)
}

/** Where the light behind the glass comes from. */
enum class Environment {
    /** A breath of green, as in QurbSpace. */
    CALM,

    /** Amber light, for fake money. */
    DEMO,
}

@Composable
fun QurbPayTheme(content: @Composable () -> Unit) {
    val isDark = isSystemInDarkTheme()
    val c = if (isDark) Dark else Light
    // Only so that Material's own parts (text fields, sheets, ripples) match.
    val scheme = (if (isDark) darkColorScheme() else lightColorScheme()).copy(
        primary = c.green,
        onPrimary = Color.White,
        primaryContainer = c.greenSoft,
        onPrimaryContainer = c.green,
        error = c.error,
        background = c.bg,
        onBackground = c.text,
        surface = c.bg,
        onSurface = c.text,
        onSurfaceVariant = c.text2,
        surfaceContainerLow = c.surface,
        surfaceContainerHigh = c.surface,
        outline = c.text3,
        outlineVariant = c.border,
    )
    MaterialTheme(scheme, shapes = Shapes(large = Qurb.radiusL), typography = Typography(bodyLarge = Qurb.body, labelLarge = Qurb.button)) {
        CompositionLocalProvider(LocalColors provides c, LocalContentColor provides c.text, LocalTextStyle provides Qurb.body, content = content)
    }
}

/** Warm off-white with light far too faint to read as shapes. It is still: motion is kept for things that move. */
@Composable
fun EnvironmentBackground(environment: Environment = Environment.CALM, content: @Composable BoxScope.() -> Unit) {
    val c = Qurb.colors
    val glow = if (environment == Environment.DEMO) c.attentionRing else c.glow
    Box(
        Modifier.fillMaxSize().drawBehind {
            drawRect(c.bg)
            fun light(color: Color, x: Float, y: Float, reach: Float) = drawRect(
                Brush.radialGradient(
                    listOf(color, color.copy(alpha = 0f)),
                    Offset(size.width * x, size.height * y),
                    size.minDimension * reach,
                ),
            )
            light(glow, 0f, 0f, 0.95f)
            light(c.cool, 1f, 0.12f, 0.8f)
            light(c.warm, 0.85f, 1f, 1f)
            light(if (environment == Environment.DEMO) c.attentionRing.copy(alpha = 0.12f) else c.glowLow, 0.2f, 0.85f, 0.7f)
        },
        content = content,
    )
}
