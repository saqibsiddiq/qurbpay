package qurbpay.app.simulation

import android.content.Context
import android.os.Bundle
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import qurbpay.payment.EvidenceSource
import qurbpay.payment.PaymentState

/**
 * Talks to the real simulated bank through the relay. Runs only with `-e relay true`; see docs/SIMULATOR.md.
 * Uses its own keys, database and folder, and needs no screen.
 */
@RunWith(AndroidJUnit4::class)
class SimulationRelayTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context: Context = instrumentation.targetContext
    private val name = "simulation-test"

    @Test
    fun everyPaymentResolvesOverAnUnreliableRelay() = runBlocking {
        assumeTrue(InstrumentationRegistry.getArguments().getString("relay") == "true")
        context.deleteDatabase("$name.db")
        var client = SimulationClient(context, name)
        try {
            withTimeout(1.minutes) {
                while (client.deviceId.first() == null) {
                    client.receive()
                    delay(1.seconds)
                }
            }
            repeat(PAYMENTS) { client.pay("shop@sandbox", AMOUNT_PAISE, ttlSeconds = 15) }
            // Start again from storage alone, as after the app was killed with every payment in flight.
            client.close()
            client = SimulationClient(context, name)

            withTimeout(8.minutes) {
                var round = 0
                while (true) {
                    client.receive()
                    val waiting = client.payments.first().filter { it.state == PaymentState.UNKNOWN }
                    if (waiting.isEmpty()) break
                    // One question every three seconds stays within the bank's rate limit.
                    if (round++ % 3 == 0) client.askStatus(waiting.random().txn)
                    delay(1.seconds)
                }
            }
            // Late copies must not change anything.
            repeat(8) {
                delay(1.seconds)
                client.receive()
            }
            val payments = client.payments.first()
            assertEquals(PAYMENTS, payments.size)
            assertNull(payments.find { it.contradicted })
            for (payment in payments) {
                val changes = client.changes(payment.txn)
                assertEquals(payment.state, changes.last().toState)
                assertEquals(EvidenceSource.PAYMENT_AUTHORITY, changes.last().source)
                assertEquals(3, changes.size)
            }
            val paid = payments.count { it.state == PaymentState.SUCCESS }
            instrumentation.sendStatus(0, Bundle().apply { putString("simulation", "paid=$paid of $PAYMENTS") })
        } finally {
            client.close()
            client.deleteKeys()
            context.deleteDatabase("$name.db")
        }
    }

    private companion object {
        const val PAYMENTS = 15
        const val AMOUNT_PAISE = 100L
    }
}
