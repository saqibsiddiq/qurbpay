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
    private val route = MutableStateFlow(Route.SMS)
    private var isShopNear = true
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

    private fun confirmAtShop() {
        route.value = Route.SHOP
        viewModel.scan()
        viewModel.onQrText("upi://pay?pa=shop@sandbox&am=20")
        viewModel.onAmountEntered("")
    }

    @Test
    fun withoutAShopThereIsNoPayment() {
        isShopNear = false
        confirmAtShop()
        val confirm = viewModel.screen
        viewModel.send()
        assertEquals(SimScreen.NoShop(confirm), viewModel.screen)
        assertTrue(sent.isEmpty())
        viewModel.back()
        assertEquals(confirm, viewModel.screen)
    }

    @Test
    fun leavingWhileLookingForTheShopSendsNothing() {
        gate = CompletableDeferred()
        confirmAtShop()
        val confirm = viewModel.screen as SimScreen.Confirm
        viewModel.send()
        assertEquals(SimScreen.Connecting(confirm), viewModel.screen)
        viewModel.back()
        gate!!.complete(Unit)
        assertEquals(confirm, viewModel.screen)
        assertTrue(sent.isEmpty())
        viewModel.send()
        assertEquals(listOf("pay shop@sandbox 2000"), sent)
    }

    @Test
    fun questionThatFoundNoShopCanBeRepeated() {
        route.value = Route.SHOP
        val payment = SimPaymentRow("txn", "shop@sandbox", 100, time, time + 600, PaymentState.UNKNOWN)
        viewModel.showPayment("txn")
        time += 12
        isShopNear = false
        viewModel.askStatus(payment)
        assertEquals(SimScreen.NoShop(SimScreen.Payment("txn", fromHistory = true)), viewModel.screen)
        viewModel.back()
        isShopNear = true
        viewModel.askStatus(payment)
        viewModel.askStatus(payment)
        assertEquals(listOf("ask txn"), sent)
    }

    private inner class FakeGateway : SimulationGateway {
        override val route = this@SimulationViewModelTest.route
        override fun use(route: Route) {
            this.route.value = route
        }
        override val payments = MutableStateFlow(emptyList<SimPaymentRow>())
        override val deviceId = MutableStateFlow<Long?>(1)
        override suspend fun pay(payee: String, amountPaise: Long): String? {
            gate?.await()
            if (!isShopNear) return null
            sent += "pay $payee $amountPaise"
            return "txn"
        }
        override suspend fun askStatus(txn: String): Boolean {
            if (isShopNear) sent += "ask $txn"
            return isShopNear
        }
        override suspend fun receive() = Unit
    }
}
