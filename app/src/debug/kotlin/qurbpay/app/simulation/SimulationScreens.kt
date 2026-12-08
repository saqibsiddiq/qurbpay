package qurbpay.app.simulation

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import qurbpay.app.BigWords
import qurbpay.app.Dots
import qurbpay.app.EnterVpaScreen
import qurbpay.app.HomeScreen
import qurbpay.app.HomeState
import qurbpay.app.IconAction
import qurbpay.app.MainButton
import qurbpay.app.NumberedSteps
import qurbpay.app.OtherButton
import qurbpay.app.Page
import qurbpay.app.PaymentFacts
import qurbpay.app.PaymentRow
import qurbpay.app.R
import qurbpay.app.ReviewScreen
import qurbpay.app.ScanScreen
import qurbpay.app.Screen
import qurbpay.app.Sheet
import qurbpay.app.SheetTitle
import qurbpay.app.StatePage
import qurbpay.app.Step
import qurbpay.app.TopBar
import qurbpay.app.Ui
import qurbpay.app.Warning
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
                Dots.CROSS,
                Ui.refused,
                stringResource(R.string.rejected_title),
                stringResource(screen.message),
                top = { TopBar(viewModel::back) },
            ) { MainButton(R.string.scan_again, viewModel::scan, icon = R.drawable.ic_qr_code) }
            is SimScreen.Review -> ReviewScreen(Screen.Review(screen.draft, screen.amountText), viewModel::onAmountEntered, viewModel::back)
            is SimScreen.Confirm -> SimConfirmScreen(screen, viewModel::send, viewModel::back)
            SimScreen.History -> SimHistoryScreen(payments, viewModel.now, viewModel::showPayment, viewModel::back)
            is SimScreen.Payment -> payments.find { it.txn == screen.txn }?.let { payment ->
                SimPaymentScreen(payment, viewModel.now, viewModel.mayAsk(payment), { viewModel.askStatus(payment) }, viewModel::back)
            }
        }
    }
}

/** The same app behind warning tape, with words that never leave the screen, screenshots and videos included. */
@Composable
fun SimulationFrame(content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxWidth().background(Ui.unknown).statusBarsPadding()) {
            Text(
                stringResource(R.string.sim_chip),
                Modifier.fillMaxWidth().padding(vertical = 5.dp),
                color = Ui.ink,
                style = Ui.name,
                textAlign = TextAlign.Center,
            )
            Canvas(Modifier.fillMaxWidth().height(8.dp).clipToBounds()) {
                drawRect(Ui.ink)
                var x = -size.height
                while (x < size.width) {
                    drawLine(Ui.unknown, Offset(x, size.height), Offset(x + size.height, 0f), strokeWidth = 5.dp.toPx())
                    x += 14.dp.toPx()
                }
            }
        }
        Box(Modifier.weight(1f).consumeWindowInsets(WindowInsets.statusBars)) { content() }
    }
}

@Composable
fun NotLinkedScreen() {
    StatePage(Dots.CROSS, Ui.quiet, stringResource(R.string.sim_not_linked), stringResource(R.string.sim_not_linked_line)) { }
}

@Composable
fun SimConfirmScreen(screen: SimScreen.Confirm, onSend: () -> Unit, onBack: () -> Unit) {
    var showHelp by rememberSaveable { mutableStateOf(false) }
    Page(
        { TopBar(onBack) { IconAction(R.drawable.ic_info, R.string.help, { showHelp = true }) } },
        actions = { MainButton(R.string.sim_send, onSend, icon = R.drawable.ic_paper_plane_tilt) },
    ) {
        Text(formatRupees(screen.amountPaise), style = Ui.amount)
        Text(screen.draft.payeeVpa, Modifier.padding(bottom = 32.dp), style = Ui.value, color = Ui.quiet)
        Step(stringResource(R.string.sim_path_phone))
        Step(stringResource(R.string.sim_path_sms))
        Step(stringResource(R.string.sim_path_bank), isLast = true)
        Text(stringResource(R.string.sim_no_pin), Modifier.padding(top = 16.dp), style = Ui.small, color = Ui.quiet)
    }
    if (showHelp) Sheet({ showHelp = false }) { SimulationHelp() }
}

@Composable
fun SimulationHelp() {
    SheetTitle(R.string.sim_help_title)
    NumberedSteps(stringResource(R.string.sim_help_steps))
    Text(stringResource(R.string.sim_help_more), style = Ui.small, color = Ui.quiet)
}

@Composable
fun SimHistoryScreen(payments: List<SimPaymentRow>, now: Long, onOpen: (String) -> Unit, onBack: () -> Unit) {
    if (payments.isEmpty()) {
        StatePage(Dots.NOTE, Ui.quiet, stringResource(R.string.history), stringResource(R.string.sim_history_empty), top = { TopBar(onBack) }) {
            MainButton(R.string.done, onBack)
        }
        return
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(onBack)
        LazyColumn {
            item { BigWords(stringResource(R.string.history), Modifier.padding(horizontal = Ui.gutter, vertical = 12.dp)) }
            items(payments, key = SimPaymentRow::txn) { payment ->
                val shown = payment.shown(now)
                PaymentRow(shown.color, payment.payee, stringResource(shown.words), payment.amountPaise, payment.issuedAt * 1000) { onOpen(payment.txn) }
            }
        }
    }
}

@Composable
fun SimPaymentScreen(payment: SimPaymentRow, now: Long, mayAsk: Boolean, onAsk: () -> Unit, onBack: () -> Unit) {
    val shown = payment.shown(now)
    StatePage(
        shown.dots,
        shown.color,
        stringResource(shown.words),
        shown.line?.let { stringResource(it) },
        top = { TopBar(onBack) },
        more = {
            PaymentFacts(payment.amountPaise, payment.payee, payment.issuedAt * 1000)
            if (payment.contradicted) Box(Modifier.padding(top = 20.dp)) { Warning(stringResource(R.string.sim_contradiction)) }
        },
    ) {
        if (mayAsk && payment.state == PaymentState.UNKNOWN) OtherButton(R.string.sim_ask, onAsk)
        MainButton(R.string.done, onBack)
    }
}

private class Shown(val dots: Dots, val color: Color, @param:StringRes val words: Int, @param:StringRes val line: Int? = null)

/** The signal moves only while the message can still be accepted. After that, silence is something to look into. */
private fun SimPaymentRow.shown(now: Long): Shown = when (state) {
    PaymentState.SUCCESS -> Shown(Dots.CHECK, Ui.confirmed, R.string.sim_success, R.string.sim_success_line)
    PaymentState.FAILED, PaymentState.CANCELLED -> Shown(Dots.CROSS, Ui.refused, R.string.sim_failed, R.string.sim_failed_line)
    PaymentState.REVERSED -> Shown(Dots.BACK, Ui.quiet, R.string.sim_reversed)
    else -> if (now <= expiresAt) {
        Shown(Dots.SIGNAL, Ui.paper, R.string.sim_waiting)
    } else {
        Shown(Dots.QUESTION, Ui.unknown, R.string.sim_no_answer, R.string.sim_no_answer_line)
    }
}
