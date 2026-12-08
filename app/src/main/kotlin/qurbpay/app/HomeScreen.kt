package qurbpay.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

/** Whether paying will work, and whether an earlier payment needs the user. */
data class HomeState(val toCheck: Int = 0, val hasInternet: Boolean = true, val canCall: Boolean = true)

/** One state, and every action in one row under the thumb. */
@Composable
fun HomeScreen(state: HomeState, onScan: () -> Unit, onEnterVpa: () -> Unit, onHistory: () -> Unit) {
    val (dots, color, words) = when {
        state.toCheck > 0 -> Triple(Dots.QUESTION, Ui.unknown, stringResource(R.string.home_check, state.toCheck))
        !state.hasInternet && !state.canCall -> Triple(Dots.CROSS, Ui.quiet, stringResource(R.string.home_no_connection))
        else -> Triple(Dots.CODE, Ui.paper, stringResource(R.string.home_ready))
    }
    StatePage(
        dots,
        color,
        words,
        top = {
            Box(Modifier.heightIn(min = 56.dp).padding(horizontal = Ui.gutter), contentAlignment = Alignment.CenterStart) {
                Text(stringResource(R.string.app_name), style = Ui.name)
            }
        },
        onDisplay = onHistory.takeIf { state.toCheck > 0 },
        // Being offline is normal here, so it is a fact and not a warning.
        more = {
            if (!state.hasInternet && state.canCall) Tag(stringResource(R.string.no_internet), Ui.quiet, Modifier.padding(top = 10.dp))
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            SquareButton(R.drawable.ic_clock_counter_clockwise, R.string.history, onHistory)
            MainButton(R.string.scan, onScan, Modifier.weight(1f), R.drawable.ic_qr_code)
            SquareButton(R.drawable.ic_keyboard, R.string.enter_vpa, onEnterVpa)
        }
    }
}
