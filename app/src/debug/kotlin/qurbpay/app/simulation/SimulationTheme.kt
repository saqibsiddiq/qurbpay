package qurbpay.app.simulation

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import qurbpay.app.DarkColors
import qurbpay.app.LightColors
import qurbpay.app.QurbPayTheme

/** The simulation looks like the real app in another colour, so that the two cannot be confused. */
private val SimulationLight = LightColors.copy(
    primary = Color(0xFF4B3F9E),
    primaryContainer = Color(0xFFE2DEFA),
    onPrimaryContainer = Color(0xFF1F1856),
    secondaryContainer = Color(0xFFE5E3F0),
    background = Color(0xFFF8F7FC),
    surface = Color(0xFFF8F7FC),
)

private val SimulationDark = DarkColors.copy(
    primary = Color(0xFFC3BBFF),
    onPrimary = Color(0xFF1F1856),
    primaryContainer = Color(0xFF3A3080),
    onPrimaryContainer = Color(0xFFE2DEFA),
    secondaryContainer = Color(0xFF35324A),
    background = Color(0xFF121119),
    surface = Color(0xFF121119),
)

@Composable
fun SimulationTheme(content: @Composable () -> Unit) = QurbPayTheme(SimulationLight, SimulationDark, content)
