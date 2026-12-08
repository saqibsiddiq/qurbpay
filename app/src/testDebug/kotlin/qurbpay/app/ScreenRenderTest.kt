package qurbpay.app

import android.content.ComponentName
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import java.io.File
import java.time.Duration
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import qurbpay.app.simulation.ConnectingScreen
import qurbpay.app.simulation.NoShopScreen
import qurbpay.app.simulation.NotLinkedScreen
import qurbpay.app.simulation.Route
import qurbpay.app.simulation.SimConfirmScreen
import qurbpay.app.simulation.SimHistoryScreen
import qurbpay.app.simulation.SimPaymentRow
import qurbpay.app.simulation.SimPaymentScreen
import qurbpay.app.simulation.SimScreen
import qurbpay.app.simulation.SimulationFrame
import qurbpay.app.simulation.SimulationHelp
import qurbpay.payment.Channel
import qurbpay.payment.DraftResult
import qurbpay.payment.PaymentAttempt
import qurbpay.payment.PaymentState
import qurbpay.payment.UpiDraftParser
import qurbpay.payment.UserReport
import qurbpay.payment.UssdBlocker

/** Draws every screen on the computer, in both languages. The pictures are in app/build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = android.app.Application::class)
class ScreenRenderTest {
    private val time = 1_796_715_962_000L

    private fun draft(query: String) =
        (UpiDraftParser.parse("upi://pay?pa=chaistall@sandbox&pn=Demo Tea Stall$query") as DraftResult.Accepted).draft

    private fun attempt(id: Int, state: PaymentState, report: UserReport? = null, vpa: String = "chaistall@sandbox") =
        PaymentAttempt("$id", Channel.USSD, vpa, "Demo Tea Stall", 12_050L * id, state, time - id * 7_000_000L, report)

    private fun confirm(query: String = "", earlier: PaymentAttempt? = null, blocker: UssdBlocker? = null) =
        Screen.Confirm(draft(query), "120.50", 120_50, blocker, earlier)

    private val history = listOf(
        attempt(1, PaymentState.UNKNOWN),
        attempt(2, PaymentState.UNKNOWN, UserReport.SAYS_PAID, "9000000001@sandbox"),
        attempt(3, PaymentState.UNKNOWN, UserReport.SAYS_NOT_PAID),
        attempt(4, PaymentState.FAILED, vpa = "a.very.long.address.for.a.shop.in.town@sandbox"),
    )

    private fun simPayment(state: PaymentState) =
        SimPaymentRow("$state", "chaistall@sandbox", 120_50, time / 1000, time / 1000 + 600, state)

    private val fakeCamera: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize().background(Color(0xFF6E7F78)))
        ScanFrame()
    }

    private val realScreens: Map<String, @Composable () -> Unit> = mapOf(
        "home" to { HomeScreen(HomeState(), {}, {}, {}) },
        "home-offline" to { HomeScreen(HomeState(hasInternet = false), {}, {}, {}) },
        "home-check" to { HomeScreen(HomeState(toCheck = 1, hasInternet = false), {}, {}, {}) },
        "home-nothing" to { HomeScreen(HomeState(hasInternet = false, canCall = false), {}, {}, {}) },
        "scan" to { ScanScreen({}, {}, fakeCamera) },
        "enter" to { EnterVpaScreen({}, {}) },
        "review-open" to { ReviewScreen(Screen.Review(draft("")), {}, {}, R.string.pay) {} },
        "review-typed" to { ReviewScreen(Screen.Review(draft(""), "120.50"), {}, {}, R.string.pay) {} },
        "review-fixed" to { ReviewScreen(Screen.Review(draft("&am=120.50&tr=ORDER-17&tn=Two teas&sign=x")), {}, {}, R.string.pay) {} },
        "pay" to { ConfirmScreen(confirm(), null, true, {}, {}, {}) },
        "pay-permission" to { ConfirmScreen(confirm(), null, false, {}, {}, {}) },
        "pay-phone-app" to { ConfirmScreen(confirm().copy(byPhoneApp = true), null, false, {}, {}, {}) },
        "bank-menu" to { BankMenuScreen(Screen.BankMenu("chaistall@sandbox", 120_50), {}) },
        "pay-again" to { ConfirmScreen(confirm(earlier = history[0]), null, true, {}, {}, {}) },
        "pay-blocked" to { ConfirmScreen(confirm("&tr=1", blocker = UssdBlocker.HAS_REFERENCE), null, true, {}, {}, {}) },
        "help" to { SheetContent { PaymentHelp(byPhoneApp = false) {} } },
        "help-phone-app" to { SheetContent { PaymentHelp(byPhoneApp = true) {} } },
        "details" to { SheetContent { CodeDetails(draft("&tr=ORDER-17&tn=Two teas&sign=x")) } },
        "history" to { HistoryScreen(history, {}, {}, {}) },
        "history-empty" to { HistoryScreen(emptyList(), {}, {}, {}) },
        "outcome" to { AttemptScreen(history[0], canAddNote = false, {}, {}, {}) },
        "outcome-note" to { AttemptScreen(history[1], canAddNote = true, {}, {}, {}) },
        "delete" to { DeleteQuestion(R.string.delete_one_question, true, {}, {}) },
    )

    private val simulationScreens: Map<String, @Composable () -> Unit> = mapOf(
        "sim-unlinked" to { NotLinkedScreen() },
        "sim-home" to { HomeScreen(HomeState(), {}, {}, {}) },
        "sim-scan" to { ScanScreen({}, {}, fakeCamera) },
        "sim-review" to { ReviewScreen(Screen.Review(draft(""), "20"), {}, {}) },
        "sim-confirm" to { SimConfirmScreen(SimScreen.Confirm(draft(""), "120.50", 120_50), Route.SMS, {}, {}, {}) },
        "sim-confirm-shop" to { SimConfirmScreen(SimScreen.Confirm(draft(""), "120.50", 120_50), Route.SHOP, {}, {}, {}) },
        "sim-connecting" to { ConnectingScreen {} },
        "sim-no-shop" to { NoShopScreen {} },
        "sim-help" to { SheetContent { SimulationHelp() } },
        "sim-waiting" to { SimPaymentScreen(simPayment(PaymentState.UNKNOWN), time / 1000, false, {}, {}) },
        "sim-late" to { SimPaymentScreen(simPayment(PaymentState.UNKNOWN), time / 1000 + 601, true, {}, {}) },
        "sim-success" to { SimPaymentScreen(simPayment(PaymentState.SUCCESS), time / 1000, true, {}, {}) },
        "sim-failed" to { SimPaymentScreen(simPayment(PaymentState.FAILED), time / 1000, true, {}, {}) },
        "sim-history" to {
            val states = listOf(PaymentState.SUCCESS, PaymentState.FAILED, PaymentState.REVERSED, PaymentState.UNKNOWN)
            SimHistoryScreen(states.map(::simPayment), time / 1000, {}, {})
        },
    )

    private fun draw(name: String, qualifiers: String, content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        val application = RuntimeEnvironment.getApplication()
        shadowOf(application.packageManager).addActivityIfNotPresent(ComponentName(application, ComponentActivity::class.java))
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            activity.setContent { content() }
            // Not idle(): the travelling light never finishes.
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(300))
            val view = activity.findViewById<View>(android.R.id.content)
            assertTrue("$name has no size", view.width > 0 && view.height > 0)
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            val first = bitmap.getPixel(0, 0)
            assertTrue("$name is blank", (0 until bitmap.height step 7).any { y -> (0 until bitmap.width step 7).any { bitmap.getPixel(it, y) != first } })
            val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
            file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test
    fun realAppInBothLanguages() {
        for ((suffix, qualifiers) in listOf("en" to "en-w384dp-h832dp-xhdpi", "hi" to "hi-w384dp-h832dp-xhdpi")) {
            for ((name, content) in realScreens) {
                draw("$name-$suffix", qualifiers) { QurbPayTheme { content() } }
            }
        }
    }

    @Test
    @Config(qualifiers = "en")
    fun largeTextOnASmallPhone() {
        RuntimeEnvironment.setFontScale(1.6f)
        for (name in listOf("home-check", "review-typed", "pay-again", "pay-permission", "bank-menu", "history", "outcome")) {
            draw("$name-large", "hi-w340dp-h680dp-xhdpi") { QurbPayTheme { realScreens.getValue(name)() } }
        }
    }

    @Test
    fun simulation() {
        for ((name, content) in simulationScreens) {
            draw(name, "en-w384dp-h832dp-xhdpi") { QurbPayTheme { SimulationFrame { content() } } }
        }
    }
}
