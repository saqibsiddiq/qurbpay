package qurbpay.app

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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

/** One state and one action. A day with nothing to check should look almost boring. */
@Composable
fun HomeScreen(state: HomeState, onScan: () -> Unit, onEnterVpa: () -> Unit, onHistory: () -> Unit) {
    val (look, icon, words) = when {
        state.toCheck > 0 -> Triple(Look.ATTENTION, R.drawable.mark_question, stringResource(R.string.home_check, state.toCheck))
        !state.hasInternet && !state.canCall ->
            Triple(Look.NEUTRAL, R.drawable.mark_wifi_slash, stringResource(R.string.home_no_connection))
        else -> Triple(Look.HEALTHY, R.drawable.mark_check, stringResource(R.string.home_ready))
    }
    StatePage(
        look,
        icon,
        words,
        top = {
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = Qurb.gutter, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.app_name), Modifier.weight(1f), style = Qurb.title)
                IconAction(R.drawable.ic_clock_counter_clockwise, R.string.history, onHistory)
            }
        },
        onMark = onHistory.takeIf { state.toCheck > 0 },
        // Being offline is normal here, so it is a fact and not a warning.
        below = {
            if (!state.hasInternet && state.canCall) {
                Chip(stringResource(R.string.no_internet), Modifier.padding(top = 16.dp), dot = Qurb.colors.offline)
            }
        },
    ) {
        PrimaryButton(R.string.scan, onScan, icon = R.drawable.ic_qr_code)
        QuietButton(R.string.enter_vpa, onEnterVpa, icon = R.drawable.ic_keyboard)
    }
}
