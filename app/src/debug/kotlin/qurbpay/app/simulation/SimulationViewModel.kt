package qurbpay.app.simulation

import androidx.annotation.StringRes
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import qurbpay.app.R
import qurbpay.payment.AmountCheck
import qurbpay.payment.DraftError
import qurbpay.payment.DraftResult
import qurbpay.payment.PaymentState
import qurbpay.payment.UpiDraft
import qurbpay.payment.UpiDraftParser
import qurbpay.payment.checkAmount
import qurbpay.simulation.isSandboxPayee

sealed interface SimScreen {
    data object Home : SimScreen
    data object Scan : SimScreen
    data object EnterVpa : SimScreen
    data class Rejected(@param:StringRes val message: Int) : SimScreen
    data class Review(val draft: UpiDraft, val amountText: String = "") : SimScreen
    data class Confirm(val draft: UpiDraft, val amountText: String, val amountPaise: Long) : SimScreen
    data object History : SimScreen
    data class Payment(val txn: String, val fromHistory: Boolean) : SimScreen
}

/** The same steps as the real app, with a payment by encrypted message at the end. Fake money only. */
class SimulationViewModel(
    val gateway: SimulationGateway,
    private val clock: () -> Long = { System.currentTimeMillis() / 1000 },
    private val onClosed: () -> Unit = {},
) : ViewModel() {
    var screen: SimScreen by mutableStateOf(SimScreen.Home)
        private set

    var now by mutableLongStateOf(clock())
        private set

    private var isSending = false

    /** When each payment was last asked about, in Unix seconds. */
    private val lastAsked = mutableStateMapOf<String, Long>()

    fun onQrText(text: String) {
        if (screen != SimScreen.Scan) return
        when (val result = UpiDraftParser.parse(text)) {
            is DraftResult.Accepted -> review(result.draft)
            is DraftResult.Rejected -> screen = SimScreen.Rejected(
                if (result.error == DraftError.UNSUPPORTED_URI) R.string.error_not_upi else R.string.error_damaged,
            )
        }
    }

    /** Real shop codes stop here, before any amount can be entered. */
    fun review(draft: UpiDraft) {
        screen = if (isSandboxPayee(draft.payeeVpa)) SimScreen.Review(draft) else SimScreen.Rejected(R.string.sim_real_code)
    }

    fun onAmountEntered(amountText: String) {
        val review = screen as? SimScreen.Review ?: return
        val amount = review.draft.checkAmount(amountText) as? AmountCheck.Valid ?: return
        screen = if (amount.paise <= MAX_AMOUNT_PAISE) {
            SimScreen.Confirm(review.draft, amountText, amount.paise)
        } else {
            SimScreen.Rejected(R.string.sim_too_much)
        }
    }

    fun send() {
        val confirm = screen as? SimScreen.Confirm ?: return
        if (isSending) return
        isSending = true
        viewModelScope.launch {
            try {
                val txn = gateway.pay(confirm.draft.payeeVpa, confirm.amountPaise)
                screen = SimScreen.Payment(txn, fromHistory = false)
            } finally {
                isSending = false
            }
        }
    }

    fun tick() {
        now = clock()
    }

    /** Each question may cost two texts, so leave time for an answer before asking again. */
    fun mayAsk(payment: SimPaymentRow): Boolean =
        now - maxOf(payment.issuedAt, lastAsked[payment.txn] ?: 0) >= SECONDS_BETWEEN_QUESTIONS

    fun askStatus(payment: SimPaymentRow) {
        tick()
        if (payment.state !in listOf(PaymentState.UNKNOWN, PaymentState.SUCCESS) || !mayAsk(payment)) return
        lastAsked[payment.txn] = now
        viewModelScope.launch { gateway.askStatus(payment.txn) }
    }

    fun scan() {
        screen = SimScreen.Scan
    }

    fun enterVpa() {
        screen = SimScreen.EnterVpa
    }

    fun showHistory() {
        screen = SimScreen.History
    }

    fun showPayment(txn: String) {
        screen = SimScreen.Payment(txn, fromHistory = true)
    }

    fun back() {
        screen = when (val current = screen) {
            is SimScreen.Confirm -> SimScreen.Review(current.draft, current.amountText)
            is SimScreen.Payment -> if (current.fromHistory) SimScreen.History else SimScreen.Home
            else -> SimScreen.Home
        }
    }

    override fun onCleared() = onClosed()

    private companion object {
        /** The message format stores the amount in 32 bits. The simulated bank's own limit is far lower. */
        const val MAX_AMOUNT_PAISE = 0xFFFF_FFFFL
        const val SECONDS_BETWEEN_QUESTIONS = 120
    }
}
