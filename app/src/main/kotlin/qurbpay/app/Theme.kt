package qurbpay.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Dark only. Everything is ink or paper, and colour appears only when it means something. */
object Ui {
    val ink = Color(0xFF0B0C0E)
    val raised = Color(0xFF17191C)

    /** Unlit dots and hairlines. */
    val unlit = Color(0xFF24272B)
    val paper = Color(0xFFF3F1EA)
    val quiet = Color(0xFFA9ABAE)
    val faint = Color(0xFF85888C)

    /** Nobody knows yet, or something needs a look. */
    val unknown = Color(0xFFF2B84B)

    /** Confirmed by a payment authority, and nothing else. */
    val confirmed = Color(0xFF63D08C)
    val refused = Color(0xFFFF7B6B)

    /** Anek, by Ek Type, has Latin and Devanagari in one file, so both languages share one voice. */
    private val anek = FontFamily(Font(R.font.anek_regular, FontWeight.Normal), Font(R.font.anek_semibold, FontWeight.SemiBold))

    private val centred = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None)

    private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        TextStyle(fontFamily = anek, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, fontFeatureSettings = "tnum", lineHeightStyle = centred)

    // Lines are tall enough for the signs above and below Devanagari letters.
    val amount = style(58, 84, FontWeight.SemiBold)
    val big = style(34, 49, FontWeight.SemiBold)
    val value = style(23, 33, FontWeight.SemiBold)
    val name = style(18, 26, FontWeight.SemiBold)
    val body = style(17, 25)
    val small = style(15, 22)

    val gutter = 24.dp
    val shape = RoundedCornerShape(18.dp)
    val sheet = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
}

@Composable
fun QurbPayTheme(content: @Composable BoxScope.() -> Unit) {
    // Only so that Material's own parts (sheets, checkboxes, ripples, selection) match.
    val scheme = darkColorScheme(
        primary = Ui.paper,
        onPrimary = Ui.ink,
        error = Ui.refused,
        background = Ui.ink,
        onBackground = Ui.paper,
        surface = Ui.ink,
        onSurface = Ui.paper,
        onSurfaceVariant = Ui.quiet,
        surfaceContainerLow = Ui.raised,
        outline = Ui.faint,
        outlineVariant = Ui.unlit,
    )
    MaterialTheme(scheme, typography = Typography(bodyLarge = Ui.body, labelLarge = Ui.name)) {
        CompositionLocalProvider(LocalContentColor provides Ui.paper, LocalTextStyle provides Ui.body) {
            Box(Modifier.fillMaxSize().background(Ui.ink), content = content)
        }
    }
}
