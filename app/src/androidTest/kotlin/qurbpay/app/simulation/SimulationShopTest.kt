package qurbpay.app.simulation

import android.content.Context
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.measureTimedValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import qurbpay.payment.EvidenceSource
import qurbpay.payment.PaymentState

/**
 * Pays over real Bluetooth through the shop program on the laptop. Runs only with `-e shop true`; see docs/SIMULATOR.md.
 * Uses its own keys, database and folder, and needs no screen.
 */
@RunWith(AndroidJUnit4::class)
class SimulationShopTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val name = "simulation-test"
    private val isWanted = InstrumentationRegistry.getArguments().getString("shop") == "true"

    private fun report(text: String) = instrumentation.sendStatus(0, Bundle().apply { putString("shop", text) })

    @Test
    fun everyPaymentResolvesThroughAnUnreliableShop() = runBlocking {
        assumeTrue(isWanted)
        assertEquals(BluetoothState.READY, context.bluetoothState())
        context.deleteDatabase("$name.db")
        val client = SimulationClient(context, name)
        try {
            withTimeout(1.minutes) {
                while (client.deviceId.first() == null) {
                    client.receive()
                    delay(1.seconds)
                }
            }
            client.use(Route.SHOP)
            repeat(PAYMENTS) {
                val (txn, connecting) = measureTimedValue { client.pay("shop@sandbox", AMOUNT_PAISE, ttlSeconds = 30) }
                assertNotNull("no shop found", txn)
                val (answer, answering) = measureTimedValue {
                    withTimeoutOrNull(5.seconds) { client.payments.first { all -> all.first { it.txn == txn }.state != PaymentState.UNKNOWN } }
                }
                report("connected in $connecting, " + if (answer != null) "answered in $answering" else "no answer")
                // Android stops an app that starts more than five searches in 30 seconds.
                delay(7.seconds)
            }
            withTimeout(6.minutes) {
                while (true) {
                    val waiting = client.payments.first().filter { it.state == PaymentState.UNKNOWN }
                    if (waiting.isEmpty()) break
                    client.askStatus(waiting.random().txn)
                    delay(8.seconds)
                }
            }
            val payments = client.payments.first()
            assertEquals(PAYMENTS, payments.size)
            assertNull(payments.find { it.contradicted })
            for (payment in payments) assertEquals(EvidenceSource.PAYMENT_AUTHORITY, client.changes(payment.txn).last().source)
            report("paid=${payments.count { it.state == PaymentState.SUCCESS }} of $PAYMENTS")
        } finally {
            client.close()
            client.deleteKeys()
            context.deleteDatabase("$name.db")
            context.deleteSharedPreferences(name)
        }
    }

    /** The shop here is imitated, because the real one cannot be made to lie. */
    @Test
    fun lyingShopCannotSettleAPayment() = runBlocking {
        assumeTrue(isWanted)
        val heard = mutableListOf<String>()
        var isNear = false
        var isClosed = false
        val liar = object : Shop {
            override suspend fun connect() = if (!isNear) null else object : ShopConnection {
                override suspend fun exchange(text: String): String {
                    heard += text
                    // Its own message back, then rubbish.
                    return if (heard.size == 1) text else "QPSIM1:PAID"
                }
                override fun close() {
                    isClosed = true
                }
            }
        }
        val lab = "simulation-liar"
        context.deleteDatabase("$lab.db")
        val client = SimulationClient(context, lab, liar)
        try {
            val folder = java.io.File(context.filesDir, lab).apply { mkdirs() }
            val key = java.util.Base64.getEncoder()
            java.io.File(folder, "enrolment.json").writeText(
                """{"deviceId":7,"toBankKey":"${key.encodeToString(ByteArray(32) { 1 })}","toPhoneKey":"${key.encodeToString(ByteArray(32) { 2 })}"}""",
            )
            client.receive()
            client.use(Route.SHOP)
            assertNull(client.pay("shop@sandbox", 100))
            assertTrue("no shop, no payment", client.payments.first().isEmpty())
            isNear = true
            val txn = checkNotNull(client.pay("shop@sandbox", 100))
            delay(1.seconds)
            assertTrue(client.askStatus(txn))
            delay(1.seconds)
            assertEquals(2, heard.size)
            assertFalse("a question is not the payment again", heard[0] == heard[1])
            assertTrue(isClosed)
            assertEquals(PaymentState.UNKNOWN, client.payments.first().single().state)
        } finally {
            client.close()
            client.deleteKeys()
            context.deleteDatabase("$lab.db")
            context.deleteSharedPreferences(lab)
            java.io.File(context.filesDir, lab).deleteRecursively()
        }
    }

    private companion object {
        const val PAYMENTS = 8
        const val AMOUNT_PAISE = 100L
    }
}
