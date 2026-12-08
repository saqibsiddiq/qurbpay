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
import qurbpay.payment.DraftError
import qurbpay.payment.DraftResult
import qurbpay.payment.PaymentAttempt
import qurbpay.payment.UpiDraft
import qurbpay.payment.UpiDraftParser
import qurbpay.payment.UserReport
import qurbpay.payment.UssdBanking
import qurbpay.payment.UssdBlocker
import qurbpay.payment.checkAmount

sealed interface Screen {
    data object Home : Screen
    data object Scan : Screen
    data object EnterVpa : Screen
    data class Rejected(val error: DraftError) : Screen
    data class Review(val draft: UpiDraft, val amountText: String = "", val byPhoneApp: Boolean = false) : Screen

    /** Shown only if something stands between the Pay button and the bank menu. */
    data class Confirm(
        val draft: UpiDraft,
        val amountText: String,
        val amountPaise: Long,
        val blocker: UssdBlocker?,
        /** An earlier attempt at the same payment whose outcome nobody has settled. */
        val earlier: PaymentAttempt?,
        /** Calling from here is not allowed or not wanted, so the user calls from the phone app. */
        val byPhoneApp: Boolean = false,
    ) : Screen

    /** The bank's dialog is on top, and these are the details to type into it. */
    data class BankMenu(val id: String, val payeeVpa: String, val amountPaise: Long) : Screen
    data object History : Screen
    data class Attempt(val id: String, val fromHistory: Boolean) : Screen
}

/** Drives the payment flow. Drafts live in memory only and raw QR text is never kept. */
class PaymentViewModel(private val store: PaymentStore, private val handoff: Handoff) : ViewModel() {
    var screen: Screen by mutableStateOf(Screen.Home)
        private set

    /** Checked whenever the app comes to the front. */
    var hasInternet by mutableStateOf(handoff.hasInternet())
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
            is Screen.BankMenu -> Screen.Attempt(current.id, fromHistory = false)
            is Screen.Attempt -> if (current.fromHistory) Screen.History else Screen.Home
            else -> Screen.Home
        }
    }

    /** Pays at once, unless the user has to see or decide something first. */
    fun onAmountEntered(amountText: String) {
        val review = screen as? Screen.Review ?: return
        val amount = review.draft.checkAmount(amountText) as? AmountCheck.Valid ?: return
        viewModelScope.launch {
            val earlier = store.findUnresolved(review.draft.payeeVpa, amount.paise)
            if (screen != review) return@launch
            val blocker = UssdBanking.blocker(review.draft, amount.paise)
            screen = Screen.Confirm(review.draft, amountText, amount.paise, blocker, earlier, review.byPhoneApp)
            if (earlier == null && !review.byPhoneApp && handoff.canCallNow()) pay()
        }
    }

    fun usePhoneApp() {
        screen = when (val current = screen) {
            is Screen.Review -> current.copy(byPhoneApp = true)
            is Screen.Confirm -> current.copy(byPhoneApp = true)
            else -> return
        }
    }

    /** Records the attempt first, so that a crash or a closed app cannot lose a payment that may have happened. */
    fun pay() {
        val confirm = screen as? Screen.Confirm ?: return
        if (isLeaving || confirm.blocker != null) return
        isLeaving = true
        viewModelScope.launch {
            try {
                val vpa = confirm.draft.payeeVpa
                val id = store.begin(vpa, confirm.draft.payeeName, confirm.amountPaise)
                val opened = if (confirm.byPhoneApp) handoff.openDialer() else handoff.callBankMenu(vpa)
                if (!opened) store.launchFailed(id)
                screen = if (opened && !confirm.byPhoneApp) {
                    // The dialog may never pause this app, so there is no return to wait for.
                    store.settleInterrupted()
                    Screen.BankMenu(id, vpa, confirm.amountPaise)
                } else {
                    Screen.Attempt(id, fromHistory = false)
                }
            } finally {
                isLeaving = false
            }
        }
    }

    fun onResumed() {
        hasInternet = handoff.hasInternet()
        // An attempt that is just being opened is not an interrupted one.
        if (isLeaving) return
        viewModelScope.launch {
            store.settleInterrupted()?.let { screen = Screen.Attempt(it, fromHistory = false) }
        }
    }

    fun report(id: String, report: UserReport) {
        viewModelScope.launch {
            store.report(id, report)
            if (screen is Screen.BankMenu) back()
        }
    }

    fun delete(id: String) {
        viewModelScope.launch {
            store.delete(id)
            back()
        }
    }

    fun deleteAll() {
        viewModelScope.launch { store.deleteAll() }
    }
}
