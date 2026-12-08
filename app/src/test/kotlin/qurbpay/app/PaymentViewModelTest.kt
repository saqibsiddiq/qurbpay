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
import qurbpay.payment.ScannedCode
import qurbpay.payment.UpiDraftParser
import qurbpay.payment.UserReport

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

    @Test
    fun laterFramesCannotReplaceDetailsUnderReview() {
        viewModel.onQrText("upi://pay?pa=first@sandbox")
        viewModel.onQrText("upi://pay?pa=second@sandbox")
        assertEquals("first@sandbox", (viewModel.screen as Screen.Review).draft.payeeVpa)
    }

    @Test
    fun rejectedCodeCanBeRescanned() {
        viewModel.onQrText("https://example.invalid")
        assertEquals(Screen.Rejected(DraftError.UNSUPPORTED_URI), viewModel.screen)
        viewModel.scan()
        viewModel.onQrText("upi://pay?pa=fixture@sandbox")
        assertTrue(viewModel.screen is Screen.Review)
    }

    @Test
    fun invalidAmountDoesNotReachConfirmation() {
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
        viewModel.payByUssd()
        assertEquals(listOf("begin", "dialer"), log)
        assertEquals(PaymentState.AWAITING_AUTHORIZATION, store.rows.value.single().state)
        assertTrue(viewModel.screen is Screen.Attempt)
    }

    @Test
    fun returningFromTheDialerIsUnknownAndNeverPaid() {
        confirm()
        viewModel.payByUssd()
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
        viewModel.payByUssd()
        assertEquals(PaymentState.FAILED, store.rows.value.single().state)
    }

    @Test
    fun doubleTapAndResumeWhileOpeningStartOnlyOnePayment() {
        val gate = CompletableDeferred<Unit>()
        store.gate = gate
        confirm()
        viewModel.payByUssd()
        viewModel.payByUssd()
        viewModel.onResumed()
        gate.complete(Unit)
        assertEquals(listOf("begin", "dialer"), log)
        assertEquals(1, store.rows.value.size)
    }

    @Test
    fun repeatingAnUnresolvedPaymentIsFlaggedUntilTheUserSettlesIt() {
        assertNull(confirm().earlier)
        viewModel.payByUssd()
        viewModel.onResumed()
        assertNotNull(confirm().earlier)
        assertNull("another amount is another payment", confirm(amount = "11").earlier)
        viewModel.report(store.rows.value.single().id, UserReport.SAYS_NOT_PAID)
        assertNull(confirm().earlier)
        assertEquals("a note must not change the state", PaymentState.UNKNOWN, store.rows.value.single().state)
    }

    @Test
    fun blockedChannelNeverOpens() {
        confirm(amount = "5000.01")
        viewModel.payByUssd()
        confirm("&tr=ORDER1")
        viewModel.payByUssd()
        viewModel.onVpaEntered(checkNotNull(UpiDraftParser.fromVpa("fixture@sandbox")))
        viewModel.onAmountEntered("10")
        viewModel.payWithUpiApp(handoff.app)
        handoff.apps = null
        confirm()
        viewModel.payWithUpiApp(handoff.app)
        assertTrue(log.isEmpty())
    }

    @Test
    fun upiAppGetsTheScannedCodeUnchangedAfterTheAttemptIsSaved() {
        confirm("&pn=Test Shop&sign=ab+c==")
        viewModel.payWithUpiApp(handoff.app)
        assertEquals(listOf("begin", "upi://pay?pa=fixture@sandbox&pn=Test Shop&sign=ab+c=="), log)
        assertEquals(Channel.UPI_APP, store.rows.value.single().channel)
        viewModel.onResumed()
        assertEquals(PaymentState.UNKNOWN, store.rows.value.single().state)
    }

    @Test
    fun switchingChannelAfterAnUnknownOutcomeIsFlagged() {
        confirm()
        viewModel.payWithUpiApp(handoff.app)
        viewModel.payByUssd()
        viewModel.onResumed()
        assertEquals("nothing may start on its own", 1, store.rows.value.size)
        assertNotNull(confirm().earlier)
    }

    private inner class FakeHandoff : Handoff {
        val app = UpiApp("Fixture UPI", "sandbox/.Pay")
        var apps: List<UpiApp>? = listOf(app)
        var works = true
        override fun upiApps() = apps
        override fun hasInternet() = true
        override fun openDialer(): Boolean {
            log += "dialer"
            return works
        }
        override fun openUpiApp(app: UpiApp, code: ScannedCode): Boolean {
            log += code.text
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

        override suspend fun begin(channel: Channel, payeeVpa: String, payeeName: String?, amountPaise: Long): String {
            log += "begin"
            gate?.await()
            val id = "attempt-${rows.value.size}"
            rows.value += attempt(id, PaymentState.AWAITING_AUTHORIZATION, payeeVpa, amountPaise).copy(channel = channel)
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
    }
}
