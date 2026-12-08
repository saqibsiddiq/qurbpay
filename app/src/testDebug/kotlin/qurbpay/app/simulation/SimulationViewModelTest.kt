package qurbpay.app.simulation

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import qurbpay.app.R
import qurbpay.payment.PaymentState

@OptIn(ExperimentalCoroutinesApi::class)
class SimulationViewModelTest {
    private val sent = mutableListOf<String>()
    private var time = 1_000L
    private var gate: CompletableDeferred<Unit>? = null
    private val viewModel by lazy { SimulationViewModel(FakeGateway(), { time }) }

    @Before
    fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun scannedCodeLeadsToOnePayment() {
        viewModel.scan()
        viewModel.onQrText("upi://pay?pa=shop@sandbox&pn=Demo%20Tea%20Stall&am=20")
        viewModel.onAmountEntered("")
        assertEquals(2000L, (viewModel.screen as SimScreen.Confirm).amountPaise)
        gate = CompletableDeferred()
        viewModel.send()
        viewModel.send()
        gate!!.complete(Unit)
        viewModel.send()
        assertEquals(listOf("pay shop@sandbox 2000"), sent)
        assertEquals(SimScreen.Payment("txn", fromHistory = false), viewModel.screen)
    }

    @Test
    fun realAddressesNeverReachTheAmountScreen() {
        for (code in listOf("upi://pay?pa=someone@realbank", "upi://pay?pa=shop@sandbox.realbank", "upi://pay?pa=Shop@SANDBOX")) {
            viewModel.scan()
            viewModel.onQrText(code)
            assertEquals(code, SimScreen.Rejected(R.string.sim_real_code), viewModel.screen)
        }
    }

    @Test
    fun amountMustFitTheMessage() {
        viewModel.scan()
        viewModel.onQrText("upi://pay?pa=shop@sandbox")
        viewModel.onAmountEntered("42949672.96")
        assertEquals(SimScreen.Rejected(R.string.sim_too_much), viewModel.screen)
    }

    @Test
    fun questionsAreLimited() {
        val payment = SimPaymentRow("txn", "shop@sandbox", 100, time, time + 600, PaymentState.UNKNOWN)
        viewModel.askStatus(payment)
        time += 120
        viewModel.tick()
        assertTrue(viewModel.mayAsk(payment))
        viewModel.askStatus(payment)
        viewModel.askStatus(payment)
        assertEquals(listOf("ask txn"), sent)
        assertFalse(viewModel.mayAsk(payment))
        time += 120
        viewModel.askStatus(payment.copy(state = PaymentState.FAILED))
        assertEquals("a final answer needs no question", 1, sent.size)
    }

    private inner class FakeGateway : SimulationGateway {
        override val payments = MutableStateFlow(emptyList<SimPaymentRow>())
        override val deviceId = MutableStateFlow<Long?>(1)
        override suspend fun pay(payee: String, amountPaise: Long): String {
            gate?.await()
            sent += "pay $payee $amountPaise"
            return "txn"
        }
        override suspend fun askStatus(txn: String) {
            sent += "ask $txn"
        }
        override suspend fun receive() = Unit
    }
}
