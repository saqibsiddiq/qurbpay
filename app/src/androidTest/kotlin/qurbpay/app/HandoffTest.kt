package qurbpay.app

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import qurbpay.payment.DraftResult
import qurbpay.payment.UpiDraftParser

/** Builds intents and lists apps. It never opens anything. */
@RunWith(AndroidJUnit4::class)
class HandoffTest {
    private val app = UpiApp("Fixture", "sandbox.app/sandbox.app.Pay")

    @Test
    fun scannedTextReachesTheOtherAppUnchanged() {
        for (text in listOf(
            "upi://pay?pa=fixture@sandbox",
            "UPI://PAY?pa=fixture%40sandbox&pn=Test Shop+%E0%A4%A6&&am=10.00&sign=ab+c/d==",
            "upi://pay?pa=fixture@sandbox&pn=दुकान&tn=x%2520&url=https://example.invalid/a?b=c",
        )) {
            val draft = (UpiDraftParser.parse(text) as DraftResult.Accepted).draft
            val intent = upiIntent(app, checkNotNull(draft.scannedCode))
            assertEquals(text, intent.dataString)
            assertEquals("sandbox.app", intent.component?.packageName)
        }
    }

    @Test
    fun installedUpiAppsCanBeListed() {
        val apps = SystemHandoff(InstrumentationRegistry.getInstrumentation().targetContext).upiApps()
        assertNotNull(apps)
        InstrumentationRegistry.getInstrumentation().sendStatus(
            0,
            android.os.Bundle().apply { putString("upiApps", apps.orEmpty().joinToString { it.label }) },
        )
    }
}
