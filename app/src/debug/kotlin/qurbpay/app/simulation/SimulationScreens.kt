package qurbpay.app.simulation

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import qurbpay.app.Detail
import qurbpay.app.EnterVpaScreen
import qurbpay.app.MainButton
import qurbpay.app.MessageScreen
import qurbpay.app.Notice
import qurbpay.app.NumberedSteps
import qurbpay.app.Page
import qurbpay.app.Panel
import qurbpay.app.PaymentRow
import qurbpay.app.R
import qurbpay.app.ReviewScreen
import qurbpay.app.ScanScreen
import qurbpay.app.Screen
import qurbpay.app.StatusPanel
import qurbpay.app.Tone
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
        BackHandler(enabled = viewModel.screen != SimScreen.Scan, onBack = viewModel::back)
        when (val screen = viewModel.screen) {
            SimScreen.Scan -> ScanScreen(viewModel::onQrText, viewModel::enterVpa, viewModel::showHistory)
            SimScreen.EnterVpa -> EnterVpaScreen(viewModel::review, viewModel::back)
            is SimScreen.Rejected -> MessageScreen(
                title = stringResource(R.string.rejected_title),
                message = stringResource(screen.message),
                action = stringResource(R.string.scan_again),
                onAction = viewModel::scan,
                tone = Tone.REFUSED,
            )
            is SimScreen.Review ->
                ReviewScreen(Screen.Review(screen.draft, screen.amountText), viewModel::onAmountEntered, viewModel::scan)
            is SimScreen.Confirm -> SimConfirmScreen(screen, viewModel::send, viewModel::back)
            SimScreen.History -> SimHistoryScreen(payments, viewModel::showPayment, viewModel::scan)
            is SimScreen.Payment -> payments.find { it.txn == screen.txn }?.let { payment ->
                SimPaymentScreen(payment, viewModel.mayAsk(payment), { viewModel.askStatus(payment) }, viewModel::back)
            }
        }
    }
}

/** Every simulation screen sits under this band, including in screenshots and videos. */
@Composable
fun SimulationFrame(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        Column {
            Text(
                stringResource(R.string.sim_band),
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.primary)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                color = MaterialTheme.colorScheme.onPrimary,
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
            )
            Box(Modifier.weight(1f).consumeWindowInsets(WindowInsets.statusBars)) { content() }
        }
    }
}

@Composable
fun NotLinkedScreen() {
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(stringResource(R.string.sim_not_linked_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.sim_not_enrolled))
    }
}

@Composable
fun SimConfirmScreen(screen: SimScreen.Confirm, onSend: () -> Unit, onBack: () -> Unit) {
    Page(R.string.sim_confirm_title, onBack, actions = { MainButton(R.string.sim_send, onSend) }) {
        Panel {
            Detail(R.string.label_amount, formatRupees(screen.amountPaise), style = MaterialTheme.typography.displaySmall)
            Detail(R.string.label_vpa, screen.draft.payeeVpa, style = MaterialTheme.typography.titleLarge)
            screen.draft.payeeName?.let { Detail(R.string.label_name, it) }
        }
        Panel {
            Text(stringResource(R.string.sim_how_title), style = MaterialTheme.typography.titleMedium)
            NumberedSteps(stringResource(R.string.sim_how_steps))
        }
        Notice(stringResource(R.string.sim_no_pin))
    }
}

@Composable
fun SimHistoryScreen(payments: List<SimPaymentRow>, onOpen: (String) -> Unit, onScan: () -> Unit) {
    if (payments.isEmpty()) {
        MessageScreen(
            title = stringResource(R.string.history),
            message = stringResource(R.string.sim_history_empty),
            action = stringResource(R.string.scan_a_code),
            onAction = onScan,
        )
        return
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(R.string.history, onScan)
        LazyColumn {
            items(payments, key = SimPaymentRow::txn) { payment ->
                PaymentRow(
                    payment.state.tone(),
                    payment.payee,
                    payment.amountPaise,
                    stringResource(payment.state.label()),
                    payment.issuedAt * 1000,
                    onClick = { onOpen(payment.txn) },
                )
            }
        }
    }
}

@Composable
fun SimPaymentScreen(payment: SimPaymentRow, mayAsk: Boolean, onAsk: () -> Unit, onDone: () -> Unit) {
    Page(R.string.sim_payment_title, onDone, actions = { MainButton(R.string.done, onDone) }) {
        StatusPanel(
            payment.state.tone(),
            stringResource(payment.state.label()),
            stringResource(payment.state.explanation()),
        )
        if (payment.contradicted) Notice(stringResource(R.string.sim_contradiction))
        Panel {
            Progress(R.string.sim_progress_saved, isDone = true)
            Progress(R.string.sim_progress_message, isDone = true)
            Progress(
                if (payment.state == PaymentState.UNKNOWN) R.string.sim_progress_waiting else R.string.sim_progress_answered,
                isDone = payment.state != PaymentState.UNKNOWN,
            )
        }
        Panel {
            Detail(R.string.label_amount, formatRupees(payment.amountPaise), style = MaterialTheme.typography.displaySmall)
            Detail(R.string.label_vpa, payment.payee)
            Detail(R.string.label_started, formatTime(payment.issuedAt * 1000))
            Detail(R.string.sim_expires, formatTime(payment.expiresAt * 1000))
        }
        if (payment.state == PaymentState.UNKNOWN || payment.state == PaymentState.SUCCESS) {
            OutlinedButton(
                onAsk,
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                enabled = mayAsk,
                shape = MaterialTheme.shapes.medium,
            ) {
                Text(stringResource(if (mayAsk) R.string.sim_ask else R.string.sim_ask_later), textAlign = TextAlign.Center)
            }
        }
    }
}

/** A filled dot is something the phone knows. A hollow one is still open. */
@Composable
private fun Progress(@StringRes text: Int, isDone: Boolean) {
    Row(Modifier.semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(14.dp).background(MaterialTheme.colorScheme.primary, CircleShape), contentAlignment = Alignment.Center) {
            if (!isDone) Box(Modifier.size(9.dp).background(MaterialTheme.colorScheme.surfaceContainerLow, CircleShape))
        }
        Text(stringResource(text), Modifier.padding(start = 14.dp))
    }
}

private fun PaymentState.tone(): Tone = when (this) {
    PaymentState.SUCCESS -> Tone.CONFIRMED
    PaymentState.FAILED, PaymentState.CANCELLED -> Tone.REFUSED
    PaymentState.REVERSED -> Tone.RETURNED
    else -> Tone.UNCERTAIN
}

@StringRes
private fun PaymentState.label(): Int = when (this) {
    PaymentState.SUCCESS -> R.string.sim_success
    PaymentState.FAILED, PaymentState.CANCELLED -> R.string.sim_failed
    PaymentState.REVERSED -> R.string.sim_reversed
    else -> R.string.sim_waiting
}

@StringRes
private fun PaymentState.explanation(): Int = when (this) {
    PaymentState.SUCCESS -> R.string.sim_success_explained
    PaymentState.FAILED, PaymentState.CANCELLED -> R.string.sim_failed_explained
    PaymentState.REVERSED -> R.string.sim_reversed_explained
    else -> R.string.sim_waiting_explained
}
