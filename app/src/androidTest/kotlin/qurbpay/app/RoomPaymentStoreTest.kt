package qurbpay.app

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import qurbpay.payment.EvidenceSource
import qurbpay.payment.PaymentState
import qurbpay.payment.UserReport

/** Uses its own database file and never touches the app's history. */
@RunWith(AndroidJUnit4::class)
class RoomPaymentStoreTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val fileName = "payments-test.db"
    private var time = 1_000L
    private lateinit var database: PaymentDatabase
    private lateinit var store: RoomPaymentStore

    private fun open() {
        database = PaymentDatabase.open(context, fileName)
        store = RoomPaymentStore(database) { time++ }
    }

    @Before
    fun setUp() {
        context.deleteDatabase(fileName)
        open()
    }

    @After
    fun tearDown() {
        database.close()
        context.deleteDatabase(fileName)
    }

    @Test
    fun openAttemptSurvivesRestartAndBecomesUnknownOnce() = runBlocking {
        val id = store.begin("fixture@sandbox", "Test Shop", 1234)
        database.close()
        open()

        assertEquals(id, store.settleInterrupted())
        assertNull(store.settleInterrupted())

        val attempt = store.attempts.first().single()
        assertEquals(PaymentState.UNKNOWN, attempt.state)
        assertEquals(1234L, attempt.amountPaise)
        assertEquals("Test Shop", attempt.payeeName)
        val changes = database.payments().changes(id)
        assertEquals(
            listOf(null, PaymentState.CREATED, PaymentState.AWAITING_AUTHORIZATION),
            changes.map { it.fromState },
        )
        assertEquals(
            listOf(PaymentState.CREATED, PaymentState.AWAITING_AUTHORIZATION, PaymentState.UNKNOWN),
            changes.map { it.toState },
        )
        assertEquals(setOf(EvidenceSource.APP), changes.map { it.source }.toSet())
    }

    @Test
    fun forbiddenChangeLeavesStateAndAuditTrailUntouched() = runBlocking {
        val id = store.begin("fixture@sandbox", null, 100)
        val dao = database.payments()
        assertThrows(IllegalStateException::class.java) {
            runBlocking { dao.moveByApp(id, PaymentState.SUCCESS, ChangeReason.LEFT_WITHOUT_RESULT, 1) }
        }
        assertEquals(PaymentState.AWAITING_AUTHORIZATION, dao.find(id)?.state)
        assertEquals(2, dao.changes(id).size)
    }

    @Test
    fun unresolvedPaymentIsFoundUntilReported() = runBlocking {
        val id = store.begin("fixture@sandbox", null, 100)
        store.settleInterrupted()
        assertEquals(id, store.findUnresolved("FIXTURE@Sandbox", 100)?.id)
        assertNull(store.findUnresolved("fixture@sandbox", 101))
        assertNull(store.findUnresolved("other@sandbox", 100))
        store.report(id, UserReport.SAYS_PAID)
        assertNull(store.findUnresolved("fixture@sandbox", 100))
        assertEquals(PaymentState.UNKNOWN, store.attempts.first().single().state)
    }

    @Test
    fun failedLaunchIsFinal() = runBlocking {
        val id = store.begin("fixture@sandbox", null, 100)
        store.launchFailed(id)
        assertNull(store.settleInterrupted())
        assertEquals(PaymentState.FAILED, store.attempts.first().single().state)
    }

    @Test
    fun deletedPaymentsLeaveNoTraceInTheFiles() = runBlocking {
        fun traces(text: String) = context.getDatabasePath(fileName).parentFile!!
            .listFiles { file -> file.name.startsWith(fileName) }!!
            .count { String(it.readBytes(), Charsets.ISO_8859_1).contains(text) }

        val gone = store.begin("secretpayee@sandbox", "Secret Name", 100)
        val kept = store.begin("keptpayee@sandbox", null, 100)
        store.settleInterrupted()
        assertTrue(traces("secretpayee") > 0)

        store.delete(gone)
        assertEquals(listOf(kept), store.attempts.first().map { it.id })
        assertTrue(database.payments().changes(gone).isEmpty())
        assertEquals(3, database.payments().changes(kept).size)
        assertEquals(0, traces("secretpayee") + traces("Secret Name") + traces(gone))

        store.deleteAll()
        assertTrue(store.attempts.first().isEmpty())
        assertEquals(0, traces("keptpayee") + traces(kept))
    }

    @Test
    fun historyIsNewestFirst() = runBlocking {
        val first = store.begin("a@sandbox", null, 100)
        val second = store.begin("b@sandbox", null, 100)
        assertEquals(listOf(second, first), store.attempts.first().map { it.id })
        assertEquals(second, store.settleInterrupted())
    }
}
