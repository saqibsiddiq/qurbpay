package qurbpay.app

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import qurbpay.payment.Channel
import qurbpay.payment.DraftError
import qurbpay.payment.PaymentAttempt
import qurbpay.payment.PaymentState
import qurbpay.payment.UserReport
import qurbpay.payment.UssdBlocker

@OptIn(ExperimentalCoroutinesApi::class)
class PaymentViewModelTest {
    private val log = mutableListOf<String>()
    private val store = FakeStore()
    private val handoff = FakeHandoff()
    private val viewModel by lazy { PaymentViewModel(store, handoff) }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun confirm(query: String = "", amount: String = "10"): Screen.Confirm {
        viewModel.scan()
        viewModel.onQrText("upi://pay?pa=fixture@sandbox$query")
        viewModel.onAmountEntered(amount)
        return viewModel.screen as Screen.Confirm
    }

    private fun payByPhoneApp() {
        viewModel.usePhoneApp()
        viewModel.pay()
    }

    @Test
    fun laterFramesCannotReplaceDetailsUnderReview() {
        viewModel.scan()
        viewModel.onQrText("upi://pay?pa=first@sandbox")
        viewModel.onQrText("upi://pay?pa=second@sandbox")
        assertEquals("first@sandbox", (viewModel.screen as Screen.Review).draft.payeeVpa)
    }

    @Test
    fun rejectedCodeCanBeRescanned() {
        viewModel.scan()
        viewModel.onQrText("https://example.invalid")
        assertEquals(Screen.Rejected(DraftError.UNSUPPORTED_URI), viewModel.screen)
        viewModel.scan()
        viewModel.onQrText("upi://pay?pa=fixture@sandbox")
        assertTrue(viewModel.screen is Screen.Review)
    }

    @Test
    fun invalidAmountDoesNotReachConfirmation() {
        viewModel.scan()
        viewModel.onQrText("upi://pay?pa=fixture@sandbox")
        viewModel.onAmountEntered("0")
        assertTrue(viewModel.screen is Screen.Review)
    }

    @Test
    fun goingBackKeepsTheEnteredAmount() {
        confirm(amount = "12.50")
        viewModel.back()
        assertEquals("12.50", (viewModel.screen as Screen.Review).amountText)
    }

    @Test
    fun attemptIsSavedBeforeTheDialerOpens() {
        confirm()
        payByPhoneApp()
        assertEquals(listOf("begin", "dialer"), log)
        assertEquals(PaymentState.AWAITING_AUTHORIZATION, store.rows.value.single().state)
        assertTrue(viewModel.screen is Screen.Attempt)
    }

    @Test
    fun returningFromTheDialerIsUnknownAndNeverPaid() {
        confirm()
        payByPhoneApp()
        viewModel.onResumed()
        assertEquals(PaymentState.UNKNOWN, store.rows.value.single().state)
    }

    @Test
    fun restartAfterBeingKilledShowsTheInterruptedPayment() {
        store.rows.value = listOf(store.attempt("old", PaymentState.AWAITING_AUTHORIZATION))
        viewModel.onResumed()
        assertEquals(Screen.Attempt("old", fromHistory = false), viewModel.screen)
        assertEquals(PaymentState.UNKNOWN, store.rows.value.single().state)
    }

    @Test
    fun missingDialerIsRecordedAsNotSent() {
        handoff.works = false
        confirm()
        payByPhoneApp()
        assertEquals(PaymentState.FAILED, store.rows.value.single().state)
    }

    @Test
    fun doubleTapAndResumeWhileOpeningStartOnlyOnePayment() {
        val gate = CompletableDeferred<Unit>()
        store.gate = gate
        confirm()
        payByPhoneApp()
        payByPhoneApp()
        viewModel.onResumed()
        gate.complete(Unit)
        assertEquals(listOf("begin", "dialer"), log)
        assertEquals(1, store.rows.value.size)
    }

    @Test
    fun repeatingAnUnresolvedPaymentIsFlaggedUntilTheUserSettlesIt() {
        assertNull(confirm().earlier)
        payByPhoneApp()
        viewModel.onResumed()
        assertNotNull(confirm().earlier)
        assertNull("another amount is another payment", confirm(amount = "11").earlier)
        viewModel.report(store.rows.value.single().id, UserReport.SAYS_NOT_PAID)
        assertNull(confirm().earlier)
        assertEquals("a note must not change the state", PaymentState.UNKNOWN, store.rows.value.single().state)
    }

    @Test
    fun blockedPaymentNeverOpensTheDialer() {
        assertEquals(UssdBlocker.OVER_LIMIT, confirm(amount = "5000.01").blocker)
        payByPhoneApp()
        assertEquals(UssdBlocker.HAS_REFERENCE, confirm("&tr=ORDER1").blocker)
        payByPhoneApp()
        assertTrue(log.isEmpty())
    }

    @Test
    fun callFromTheAppIsSavedFirstAndUnknownAtOnce() {
        confirm()
        viewModel.pay()
        assertEquals(listOf("begin", "call fixture@sandbox"), log)
        val attempt = store.rows.value.single()
        assertEquals("the app may never be paused", PaymentState.UNKNOWN, attempt.state)
        assertEquals(Screen.BankMenu(attempt.id, "fixture@sandbox", 1000), viewModel.screen)
        viewModel.onResumed()
        assertTrue("the details stay while the bank asks", viewModel.screen is Screen.BankMenu)
    }

    @Test
    fun oneTapOnPayIsEnoughWhenNothingIsInTheWay() {
        handoff.canCall = true
        viewModel.scan()
        viewModel.onQrText("upi://pay?pa=fixture@sandbox")
        viewModel.onAmountEntered("10")
        viewModel.onAmountEntered("10")
        assertEquals(listOf("begin", "call fixture@sandbox"), log)
        assertTrue(viewModel.screen is Screen.BankMenu)
    }

    @Test
    fun oneTapNeverSkipsAWarningOrTheUsersChoice() {
        handoff.canCall = true
        store.rows.value = listOf(store.attempt("old", PaymentState.UNKNOWN))
        assertNotNull(confirm().earlier)
        assertEquals(UssdBlocker.HAS_REFERENCE, confirm("&tr=ORDER1", "11").blocker)
        assertEquals(UssdBlocker.OVER_LIMIT, confirm(amount = "5000.01").blocker)
        viewModel.scan()
        viewModel.onQrText("upi://pay?pa=fixture@sandbox")
        viewModel.usePhoneApp()
        viewModel.onAmountEntered("12")
        assertTrue((viewModel.screen as Screen.Confirm).byPhoneApp)
        assertTrue(log.isEmpty())
    }

    @Test
    fun leavingTheBankMenuNeverMeansPaid() {
        confirm()
        viewModel.pay()
        viewModel.back()
        val attempt = store.rows.value.single()
        assertEquals(Screen.Attempt(attempt.id, fromHistory = false), viewModel.screen)
        assertTrue(attempt.isUnresolved)
        assertNotNull(confirm().earlier)
    }

    @Test
    fun noteAfterTheBankMenuIsOnlyANote() {
        confirm()
        viewModel.pay()
        val id = store.rows.value.single().id
        viewModel.report(id, UserReport.SAYS_PAID)
        assertEquals(Screen.Attempt(id, fromHistory = false), viewModel.screen)
        assertEquals(PaymentState.UNKNOWN, store.rows.value.single().state)
        assertEquals(UserReport.SAYS_PAID, store.rows.value.single().userReport)
    }

    @Test
    fun callThatCannotBePlacedIsNotSentAndNotRetriedElsewhere() {
        handoff.works = false
        confirm()
        viewModel.pay()
        assertEquals(listOf("begin", "call fixture@sandbox"), log)
        assertEquals(PaymentState.FAILED, store.rows.value.single().state)
        assertTrue(viewModel.screen is Screen.Attempt)
    }

    @Test
    fun refusingTheCallPermissionStartsNothing() {
        confirm()
        viewModel.usePhoneApp()
        assertTrue((viewModel.screen as Screen.Confirm).byPhoneApp)
        assertTrue(log.isEmpty())
    }

    @Test
    fun blockedPaymentIsNeverCalled() {
        confirm(amount = "5000.01")
        viewModel.pay()
        confirm("&tr=ORDER1")
        viewModel.pay()
        assertTrue(log.isEmpty())
    }

    @Test
    fun deletingRemovesThePaymentAndReturnsToHistory() {
        confirm()
        payByPhoneApp()
        viewModel.onResumed()
        val id = store.rows.value.single().id
        viewModel.showAttempt(id)
        viewModel.delete(id)
        assertEquals(Screen.History, viewModel.screen)
        assertTrue(store.rows.value.isEmpty())
        assertNull(confirm().earlier)
    }

    private inner class FakeHandoff : Handoff {
        var works = true
        var canCall = false
        override fun hasInternet() = true
        override fun canCallNow() = canCall
        override fun openDialer(): Boolean {
            log += "dialer"
            return works
        }
        override fun callBankMenu(payeeVpa: String): Boolean {
            log += "call $payeeVpa"
            return works
        }
    }

    private inner class FakeStore : PaymentStore {
        val rows = MutableStateFlow(emptyList<PaymentAttempt>())
        var gate: CompletableDeferred<Unit>? = null
        override val attempts = rows

        fun attempt(id: String, state: PaymentState, vpa: String = "fixture@sandbox", paise: Long = 1000) =
            PaymentAttempt(id, Channel.USSD, vpa, null, paise, state, 0, null)

        private fun change(id: String, change: (PaymentAttempt) -> PaymentAttempt) {
            rows.value = rows.value.map { if (it.id == id) change(it) else it }
        }

        override suspend fun begin(payeeVpa: String, payeeName: String?, amountPaise: Long): String {
            log += "begin"
            gate?.await()
            val id = "attempt-${rows.value.size}"
            rows.value += attempt(id, PaymentState.AWAITING_AUTHORIZATION, payeeVpa, amountPaise)
            return id
        }

        override suspend fun launchFailed(id: String) = change(id) { it.copy(state = PaymentState.FAILED) }

        override suspend fun settleInterrupted(): String? {
            val open = rows.value.filter { it.state == PaymentState.AWAITING_AUTHORIZATION }
            open.forEach { row -> change(row.id) { it.copy(state = PaymentState.UNKNOWN) } }
            return open.firstOrNull()?.id
        }

        override suspend fun findUnresolved(payeeVpa: String, amountPaise: Long) =
            rows.value.firstOrNull { it.payeeVpa == payeeVpa && it.amountPaise == amountPaise && it.isUnresolved }

        override suspend fun report(id: String, report: UserReport) = change(id) { it.copy(userReport = report) }

        override suspend fun delete(id: String) {
            rows.value = rows.value.filter { it.id != id }
        }

        override suspend fun deleteAll() {
            rows.value = emptyList()
        }
    }
}
