package qurbpay.app.simulation

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import qurbpay.app.Attention
import qurbpay.app.Chip
import qurbpay.app.EnterVpaScreen
import qurbpay.app.Environment
import qurbpay.app.EnvironmentBackground
import qurbpay.app.HomeScreen
import qurbpay.app.HomeState
import qurbpay.app.Look
import qurbpay.app.NumberedSteps
import qurbpay.app.PaymentRow
import qurbpay.app.PrimaryButton
import qurbpay.app.Qurb
import qurbpay.app.R
import qurbpay.app.ReviewScreen
import qurbpay.app.ScanScreen
import qurbpay.app.Screen
import qurbpay.app.SecondaryButton
import qurbpay.app.Sheet
import qurbpay.app.StatePage
import qurbpay.app.StepPage
import qurbpay.app.TopBar
import qurbpay.app.formatTime
import qurbpay.payment.PaymentState
import qurbpay.payment.formatRupees

@Composable
fun SimulationApp(viewModel: SimulationViewModel) {
    val deviceId by viewModel.gateway.deviceId.collectAsStateWithLifecycle(null)
    val payments by viewModel.gateway.payments.collectAsStateWithLifecycle(emptyList())
    SimulationFrame {
        if (deviceId == null) {
            NotLinkedScreen()
            return@SimulationFrame
        }
        BackHandler(enabled = viewModel.screen != SimScreen.Home, onBack = viewModel::back)
        when (val screen = viewModel.screen) {
            SimScreen.Home -> HomeScreen(
                HomeState(toCheck = payments.count { it.state == PaymentState.UNKNOWN }),
                viewModel::scan,
                viewModel::enterVpa,
                viewModel::showHistory,
            )
            SimScreen.Scan -> ScanScreen(viewModel::onQrText, viewModel::back)
            SimScreen.EnterVpa -> EnterVpaScreen(viewModel::review, viewModel::back)
            is SimScreen.Rejected -> StatePage(
                Look.ERROR,
                R.drawable.mark_x,
                stringResource(R.string.rejected_title),
                stringResource(screen.message),
                top = { TopBar(viewModel::back) },
            ) { PrimaryButton(R.string.scan_again, viewModel::scan, icon = R.drawable.ic_qr_code) }
            is SimScreen.Review -> ReviewScreen(Screen.Review(screen.draft, screen.amountText), viewModel::onAmountEntered, viewModel::back)
            is SimScreen.Confirm -> SimConfirmScreen(screen, viewModel::send, viewModel::back)
            SimScreen.History -> SimHistoryScreen(payments, viewModel.now, viewModel::showPayment, viewModel::back)
            is SimScreen.Payment -> payments.find { it.txn == screen.txn }?.let { payment ->
                SimPaymentScreen(payment, viewModel.now, viewModel.mayAsk(payment), { viewModel.askStatus(payment) }, viewModel::back)
            }
        }
    }
}

/** The same app in amber light, with a chip that never leaves the screen, screenshots and videos included. */
@Composable
fun SimulationFrame(content: @Composable () -> Unit) {
    EnvironmentBackground(Environment.DEMO) {
        content()
        Chip(
            stringResource(R.string.sim_chip),
            Modifier.align(Alignment.TopCenter).safeDrawingPadding().padding(top = 11.dp),
            icon = R.drawable.ic_flask,
            look = Look.ATTENTION,
        )
    }
}

@Composable
fun NotLinkedScreen() {
    StatePage(Look.NEUTRAL, R.drawable.mark_wifi_slash, stringResource(R.string.sim_not_linked), stringResource(R.string.sim_not_linked_line)) { }
}

@Composable
fun SimConfirmScreen(screen: SimScreen.Confirm, onSend: () -> Unit, onBack: () -> Unit) {
    var showHelp by rememberSaveable { mutableStateOf(false) }
    StepPage(
        onBack,
        onInfo = { showHelp = true },
        actions = { PrimaryButton(R.string.sim_send, onSend, icon = R.drawable.ic_paper_plane_tilt) },
    ) {
        Text(formatRupees(screen.amountPaise), style = Qurb.amount, textAlign = TextAlign.Center)
        Text(screen.draft.payeeVpa, Modifier.padding(top = 6.dp), style = Qurb.section, textAlign = TextAlign.Center)
        Row(
            Modifier.padding(top = 32.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            listOf(R.string.sim_path_phone, R.string.sim_path_sms, R.string.sim_path_bank).forEachIndexed { index, step ->
                if (index > 0) Icon(painterResource(R.drawable.ic_caret_right), contentDescription = null, Modifier.size(16.dp), tint = Qurb.colors.text3)
                Chip(stringResource(step))
            }
        }
        Text(stringResource(R.string.sim_no_pin), Modifier.padding(top = 14.dp), style = Qurb.quiet, color = Qurb.colors.text2, textAlign = TextAlign.Center)
    }
    if (showHelp) Sheet({ showHelp = false }) { SimulationHelp() }
}

@Composable
fun SimulationHelp() {
    Text(stringResource(R.string.sim_help_title), style = Qurb.title)
    NumberedSteps(stringResource(R.string.sim_help_steps))
    Text(stringResource(R.string.sim_help_more), style = Qurb.quiet, color = Qurb.colors.text2)
}

@Composable
fun SimHistoryScreen(payments: List<SimPaymentRow>, now: Long, onOpen: (String) -> Unit, onBack: () -> Unit) {
    if (payments.isEmpty()) {
        StatePage(
            Look.NEUTRAL,
            R.drawable.mark_qr_code,
            stringResource(R.string.history),
            stringResource(R.string.sim_history_empty),
            top = { TopBar(onBack) },
        ) { PrimaryButton(R.string.done, onBack) }
        return
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(onBack)
        LazyColumn {
            items(payments, key = SimPaymentRow::txn) { payment ->
                val shown = payment.shown(now)
                PaymentRow(shown.look, shown.icon, payment.payee, stringResource(shown.words), payment.amountPaise, payment.issuedAt * 1000) {
                    onOpen(payment.txn)
                }
            }
        }
    }
}

@Composable
fun SimPaymentScreen(payment: SimPaymentRow, now: Long, mayAsk: Boolean, onAsk: () -> Unit, onBack: () -> Unit) {
    val shown = payment.shown(now)
    StatePage(
        shown.look,
        shown.icon,
        stringResource(shown.words),
        shown.line?.let { stringResource(it) },
        top = { TopBar(onBack) },
        below = {
            Text(formatRupees(payment.amountPaise), Modifier.padding(top = 32.dp), style = Qurb.title)
            Text(payment.payee, Modifier.padding(top = 2.dp), color = Qurb.colors.text2)
            Text(formatTime(payment.issuedAt * 1000), Modifier.padding(top = 2.dp), style = Qurb.meta, color = Qurb.colors.text3)
            if (payment.contradicted) Box(Modifier.padding(top = 20.dp)) { Attention(stringResource(R.string.sim_contradiction)) }
        },
    ) {
        if (mayAsk && payment.state == PaymentState.UNKNOWN) SecondaryButton(R.string.sim_ask, onAsk)
        PrimaryButton(R.string.done, onBack)
    }
}

private class Shown(val look: Look, @param:DrawableRes val icon: Int, @param:StringRes val words: Int, @param:StringRes val line: Int? = null)

/** The light travels only while the message can still be accepted. After that, silence is something to look into. */
private fun SimPaymentRow.shown(now: Long): Shown = when (state) {
    PaymentState.SUCCESS -> Shown(Look.HEALTHY, R.drawable.mark_check, R.string.sim_success, R.string.sim_success_line)
    PaymentState.FAILED, PaymentState.CANCELLED -> Shown(Look.ERROR, R.drawable.mark_x, R.string.sim_failed, R.string.sim_failed_line)
    PaymentState.REVERSED -> Shown(Look.NEUTRAL, R.drawable.mark_arrow_counter_clockwise, R.string.sim_reversed)
    else -> if (now <= expiresAt) {
        Shown(Look.MOVING, R.drawable.mark_paper_plane_tilt, R.string.sim_waiting)
    } else {
        Shown(Look.ATTENTION, R.drawable.mark_question, R.string.sim_no_answer, R.string.sim_no_answer_line)
    }
}
