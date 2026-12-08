package qurbpay.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import qurbpay.payment.AmountCheck
import qurbpay.payment.Channel
import qurbpay.payment.ChannelOption
import qurbpay.payment.ChannelRules
import qurbpay.payment.DraftError
import qurbpay.payment.DraftResult
import qurbpay.payment.PaymentAttempt
import qurbpay.payment.UpiDraft
import qurbpay.payment.UpiDraftParser
import qurbpay.payment.UserReport
import qurbpay.payment.checkAmount

sealed interface Screen {
    data object Scan : Screen
    data object EnterVpa : Screen
    data class Rejected(val error: DraftError) : Screen
    data class Review(val draft: UpiDraft, val amountText: String = "") : Screen
    data class Confirm(
        val draft: UpiDraft,
        val amountText: String,
        val amountPaise: Long,
        val options: List<ChannelOption>,
        val upiApps: List<UpiApp>,
        val hasInternet: Boolean,
        /** An earlier attempt at the same payment whose outcome nobody has settled. */
        val earlier: PaymentAttempt?,
    ) : Screen
    data object History : Screen
    data class Attempt(val id: String, val fromHistory: Boolean) : Screen
}

/** Drives the payment flow. Drafts, including the scanned text, live in memory only. */
class PaymentViewModel(private val store: PaymentStore, private val handoff: Handoff) : ViewModel() {
    var screen: Screen by mutableStateOf(Screen.Scan)
        private set

    /** Null until the history has been read. */
    val attempts: StateFlow<List<PaymentAttempt>?> =
        store.attempts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private var isLeaving = false

    /** The first code wins, so a late camera frame cannot replace details under review. */
    fun onQrText(text: String) {
        if (screen != Screen.Scan) return
        screen = when (val result = UpiDraftParser.parse(text)) {
            is DraftResult.Accepted -> Screen.Review(result.draft)
            is DraftResult.Rejected -> Screen.Rejected(result.error)
        }
    }

    fun enterVpa() {
        screen = Screen.EnterVpa
    }

    fun onVpaEntered(draft: UpiDraft) {
        screen = Screen.Review(draft)
    }

    fun showHistory() {
        screen = Screen.History
    }

    fun showAttempt(id: String) {
        screen = Screen.Attempt(id, fromHistory = true)
    }

    fun scan() {
        screen = Screen.Scan
    }

    fun back() {
        screen = when (val current = screen) {
            is Screen.Confirm -> Screen.Review(current.draft, current.amountText)
            is Screen.Attempt -> if (current.fromHistory) Screen.History else Screen.Scan
            else -> Screen.Scan
        }
    }

    fun onAmountEntered(amountText: String) {
        val review = screen as? Screen.Review ?: return
        val amount = review.draft.checkAmount(amountText) as? AmountCheck.Valid ?: return
        viewModelScope.launch {
            val earlier = store.findUnresolved(review.draft.payeeVpa, amount.paise)
            if (screen != review) return@launch
            val upiApps = handoff.upiApps()
            val hasInternet = handoff.hasInternet()
            val options = ChannelRules.options(review.draft, amount.paise, upiApps?.isNotEmpty(), hasInternet)
            screen = Screen.Confirm(
                review.draft, amountText, amount.paise, options, upiApps.orEmpty(), hasInternet, earlier,
            )
        }
    }

    fun payByUssd() = leave(Channel.USSD) { handoff.openDialer() }

    fun payWithUpiApp(app: UpiApp) = leave(Channel.UPI_APP) { confirm ->
        confirm.draft.scannedCode?.let { handoff.openUpiApp(app, it) } ?: false
    }

    /** Records the attempt first, so that a crash or a closed app cannot lose a payment that may have happened. */
    private fun leave(channel: Channel, open: (Screen.Confirm) -> Boolean) {
        val confirm = screen as? Screen.Confirm ?: return
        if (isLeaving || confirm.options.none { it.channel == channel && it.blocker == null }) return
        isLeaving = true
        viewModelScope.launch {
            try {
                val id = store.begin(channel, confirm.draft.payeeVpa, confirm.draft.payeeName, confirm.amountPaise)
                if (!open(confirm)) store.launchFailed(id)
                screen = Screen.Attempt(id, fromHistory = false)
            } finally {
                isLeaving = false
            }
        }
    }

    fun onResumed() {
        // An attempt that is just being opened is not an interrupted one.
        if (isLeaving) return
        viewModelScope.launch {
            store.settleInterrupted()?.let { screen = Screen.Attempt(it, fromHistory = false) }
        }
    }

    fun report(id: String, report: UserReport) {
        viewModelScope.launch { store.report(id, report) }
    }
}
