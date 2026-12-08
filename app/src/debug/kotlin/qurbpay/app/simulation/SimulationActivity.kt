package qurbpay.app.simulation

import android.app.Application
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import qurbpay.app.Notice
import qurbpay.app.QurbPayTheme
import qurbpay.app.R
import qurbpay.app.ScrollingPage
import qurbpay.app.formatTime
import qurbpay.payment.PaymentState
import qurbpay.payment.UpiDraftParser
import qurbpay.payment.formatRupees
import qurbpay.simulation.isSandboxPayee

class SimulationViewModel(application: Application) : AndroidViewModel(application) {
    val client = SimulationClient(application)

    fun pay(payee: String, amountPaise: Long) {
        viewModelScope.launch { client.pay(payee, amountPaise) }
    }

    /** When each payment was last asked about, in Unix seconds. */
    private val lastAsked = mutableStateMapOf<String, Long>()

    var now by mutableLongStateOf(System.currentTimeMillis() / 1000)
        private set

    fun tick() {
        now = System.currentTimeMillis() / 1000
    }

    /** Each question may cost two texts, so leave time for an answer before asking again. */
    fun mayAsk(payment: SimPaymentRow): Boolean =
        now - maxOf(payment.issuedAt, lastAsked[payment.txn] ?: 0) >= SECONDS_BETWEEN_QUESTIONS

    fun askStatus(payment: SimPaymentRow) {
        tick()
        if (!mayAsk(payment)) return
        lastAsked[payment.txn] = now
        viewModelScope.launch { client.askStatus(payment.txn) }
    }

    override fun onCleared() = client.close()
}

/** A separate app icon for fake payments. It exists in debug builds only. */
class SimulationActivity : ComponentActivity() {
    private val viewModel: SimulationViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    viewModel.client.receive()
                    viewModel.tick()
                    delay(700.milliseconds)
                }
            }
        }
        setContent {
            QurbPayTheme {
                Surface(Modifier.fillMaxSize()) { SimulationScreen(viewModel) }
            }
        }
    }
}

@Composable
private fun SimulationScreen(viewModel: SimulationViewModel) {
    val deviceId by viewModel.client.deviceId.collectAsStateWithLifecycle(null)
    val payments by viewModel.client.payments.collectAsStateWithLifecycle(emptyList())
    ScrollingPage(R.string.sim_title) {
        Notice(stringResource(R.string.sim_notice))
        if (deviceId == null) {
            Text(stringResource(R.string.sim_not_enrolled))
        } else {
            PaymentForm(viewModel::pay)
        }
        for (payment in payments) {
            HorizontalDivider()
            PaymentItem(payment, viewModel.mayAsk(payment), onAsk = { viewModel.askStatus(payment) })
        }
    }
}

@Composable
private fun PaymentForm(onPay: (String, Long) -> Unit) {
    var payee by rememberSaveable { mutableStateOf("shop@sandbox") }
    var amount by rememberSaveable { mutableStateOf("") }
    var showErrors by rememberSaveable { mutableStateOf(false) }
    val paise = UpiDraftParser.parseAmountPaise(amount.trim())?.takeIf { it <= MAX_AMOUNT_PAISE }
    val validPayee = isSandboxPayee(payee.trim())
    OutlinedTextField(
        payee,
        { payee = it },
        Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.sim_payee)) },
        isError = showErrors && !validPayee,
        supportingText = if (showErrors && !validPayee) ({ Text(stringResource(R.string.sim_payee_invalid)) }) else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email),
    )
    OutlinedTextField(
        amount,
        { amount = it },
        Modifier.fillMaxWidth(),
        label = { Text(stringResource(R.string.label_amount_entry)) },
        isError = showErrors && paise == null,
        supportingText = if (showErrors && paise == null) ({ Text(stringResource(R.string.amount_invalid)) }) else null,
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
    )
    Button(
        onClick = {
            showErrors = paise == null || !validPayee
            if (paise != null && validPayee) {
                onPay(payee.trim(), paise)
                // Clearing the amount stops a double tap from sending a second payment.
                amount = ""
            }
        },
        modifier = Modifier.fillMaxWidth(),
    ) { Text(stringResource(R.string.sim_send)) }
}

@Composable
private fun PaymentItem(payment: SimPaymentRow, mayAsk: Boolean, onAsk: () -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Text(stringResource(payment.state.label()), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(R.string.sim_payment_line, formatRupees(payment.amountPaise), payment.payee))
        Text(formatTime(payment.issuedAt * 1000), style = MaterialTheme.typography.bodySmall)
        if (payment.contradicted) Notice(stringResource(R.string.sim_contradiction))
        if (payment.state == PaymentState.UNKNOWN || payment.state == PaymentState.SUCCESS) {
            TextButton(onAsk, enabled = mayAsk) {
                Text(stringResource(if (mayAsk) R.string.sim_ask else R.string.sim_ask_later))
            }
        }
    }
}

@StringRes
private fun PaymentState.label(): Int = when (this) {
    PaymentState.SUCCESS -> R.string.sim_success
    PaymentState.FAILED, PaymentState.CANCELLED -> R.string.sim_failed
    PaymentState.REVERSED -> R.string.sim_reversed
    else -> R.string.sim_waiting
}

/** The message format stores the amount in 32 bits. The pretend bank's own limit is far lower. */
private const val MAX_AMOUNT_PAISE = 0xFFFF_FFFFL

private const val SECONDS_BETWEEN_QUESTIONS = 120
