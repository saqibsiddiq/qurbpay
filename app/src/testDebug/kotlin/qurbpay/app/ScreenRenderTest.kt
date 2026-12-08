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
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import qurbpay.app.simulation.NotLinkedScreen
import qurbpay.app.simulation.SimConfirmScreen
import qurbpay.app.simulation.SimHistoryScreen
import qurbpay.app.simulation.SimPaymentRow
import qurbpay.app.simulation.SimPaymentScreen
import qurbpay.app.simulation.SimScreen
import qurbpay.app.simulation.SimulationFrame
import qurbpay.app.simulation.SimulationTheme
import qurbpay.payment.Channel
import qurbpay.payment.DraftResult
import qurbpay.payment.PaymentAttempt
import qurbpay.payment.PaymentState
import qurbpay.payment.UpiDraftParser
import qurbpay.payment.UserReport
import qurbpay.payment.UssdBlocker

/** Draws every screen on the computer, in both languages and themes. The pictures are in app/build/screens. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = android.app.Application::class)
class ScreenRenderTest {
    private val time = 1_796_715_962_000L

    private fun draft(query: String) =
        (UpiDraftParser.parse("upi://pay?pa=chaistall@sandbox&pn=Demo Tea Stall$query") as DraftResult.Accepted).draft

    private fun attempt(id: Int, state: PaymentState, report: UserReport? = null, vpa: String = "chaistall@sandbox") =
        PaymentAttempt("$id", Channel.USSD, vpa, "Demo Tea Stall", 12_050L * id, state, time - id * 7_000_000L, report)

    private fun confirm(query: String = "", earlier: PaymentAttempt? = null, internet: Boolean = false, blocker: UssdBlocker? = null) =
        Screen.Confirm(draft(query), "120.50", 120_50, blocker, internet, earlier)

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
        "scan" to { ScanScreen({}, {}, {}, fakeCamera) },
        "enter" to { EnterVpaScreen({}, {}) },
        "review-open" to { ReviewScreen(Screen.Review(draft("")), {}, {}) },
        "review-typed" to { ReviewScreen(Screen.Review(draft(""), "120.50"), {}, {}) },
        "review-fixed" to { ReviewScreen(Screen.Review(draft("&am=120.50&tr=ORDER-17&tn=Two teas&sign=x")), {}, {}) },
        "pay-offline" to { ConfirmScreen(confirm(), {}, {}) },
        "pay-again" to { ConfirmScreen(confirm(earlier = history[0]), {}, {}) },
        "pay-blocked" to { ConfirmScreen(confirm("&tr=1", internet = true, blocker = UssdBlocker.HAS_REFERENCE), {}, {}) },
        "history" to { HistoryScreen(history, {}, {}, {}) },
        "history-empty" to { HistoryScreen(emptyList(), {}, {}, {}) },
        "outcome-unknown" to { AttemptScreen(history[0], {}, {}, {}) },
        "outcome-note" to { AttemptScreen(history[1], {}, {}, {}) },
    )

    private val simulationScreens: Map<String, @Composable () -> Unit> = mapOf(
        "sim-unlinked" to { NotLinkedScreen() },
        "sim-scan" to { ScanScreen({}, {}, {}, fakeCamera) },
        "sim-confirm" to { SimConfirmScreen(SimScreen.Confirm(draft(""), "120.50", 120_50), {}, {}) },
        "sim-waiting" to { SimPaymentScreen(simPayment(PaymentState.UNKNOWN), false, {}, {}) },
        "sim-success" to { SimPaymentScreen(simPayment(PaymentState.SUCCESS), true, {}, {}) },
        "sim-failed" to { SimPaymentScreen(simPayment(PaymentState.FAILED), true, {}, {}) },
        "sim-history" to {
            SimHistoryScreen(listOf(PaymentState.SUCCESS, PaymentState.FAILED, PaymentState.REVERSED, PaymentState.UNKNOWN).map(::simPayment), {}, {})
        },
    )

    private fun draw(name: String, qualifiers: String, content: @Composable () -> Unit) {
        RuntimeEnvironment.setQualifiers(qualifiers)
        val application = RuntimeEnvironment.getApplication()
        shadowOf(application.packageManager).addActivityIfNotPresent(ComponentName(application, ComponentActivity::class.java))
        Robolectric.buildActivity(ComponentActivity::class.java).use { controller ->
            val activity = controller.setup().get()
            activity.setContent { content() }
            shadowOf(Looper.getMainLooper()).idle()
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
    fun realAppInBothLanguagesAndThemes() {
        for ((suffix, qualifiers) in listOf("en" to "en-w384dp-h832dp-notnight-xhdpi", "hi-dark" to "hi-w384dp-h832dp-night-xhdpi")) {
            for ((name, content) in realScreens) {
                draw("$name-$suffix", qualifiers) { QurbPayTheme { Surface(Modifier.fillMaxSize()) { content() } } }
            }
        }
    }

    @Test
    @Config(qualifiers = "en")
    fun largeTextOnASmallPhone() {
        RuntimeEnvironment.setFontScale(1.6f)
        for (name in listOf("scan", "review-open", "pay-again", "history", "outcome-unknown")) {
            draw("$name-large", "hi-w340dp-h680dp-notnight-xhdpi") { QurbPayTheme { Surface(Modifier.fillMaxSize()) { realScreens.getValue(name)() } } }
        }
    }

    @Test
    fun simulation() {
        for ((name, content) in simulationScreens) {
            draw(name, "en-w384dp-h832dp-notnight-xhdpi") { SimulationTheme { SimulationFrame { content() } } }
        }
    }
}
