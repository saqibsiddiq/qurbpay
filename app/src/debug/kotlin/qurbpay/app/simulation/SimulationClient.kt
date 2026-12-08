package qurbpay.app.simulation

import android.content.Context
import androidx.room.Room
import java.io.File
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import qurbpay.payment.PaymentState
import qurbpay.simulation.PayRequest
import qurbpay.simulation.PhoneCodec
import qurbpay.simulation.StatusRequest

interface SimulationGateway {
    /** Newest first. */
    val payments: Flow<List<SimPaymentRow>>

    /** Null until the phone is linked to the simulated bank. */
    val deviceId: Flow<Long?>

    /** Sends a payment exactly once and returns its ID. If it is lost, only [askStatus] can find out. */
    suspend fun pay(payee: String, amountPaise: Long): String

    suspend fun askStatus(txn: String)

    /** Takes in whatever the relay has left. */
    suspend fun receive()
}

/**
 * Exchanges encrypted messages with the simulated bank through files in this app's private storage.
 * The relay on the laptop moves them over ADB, which Android allows for debug builds only.
 */
class SimulationClient(
    context: Context,
    private val name: String = "simulation",
    private val now: () -> Long = { System.currentTimeMillis() / 1000 },
) : SimulationGateway {
    private val directory = File(context.filesDir, name)
    private val inbox = File(directory, "inbox")
    private val outbox = File(directory, "outbox")
    private val enrolmentFile = File(directory, "enrolment.json")
    private val keys = SimulationKeys(name)
    private val database = Room.databaseBuilder(context, SimulationDatabase::class.java, "$name.db").build()
    private val dao = database.payments()

    /** Stops a new enrolment from swapping keys while a message is being written or read. */
    private val mutex = Mutex()

    override val payments: Flow<List<SimPaymentRow>> = dao.observePayments()
    override val deviceId: Flow<Long?> = dao.observeDeviceId()

    override suspend fun pay(payee: String, amountPaise: Long): String = pay(payee, amountPaise, DEFAULT_TTL_SECONDS)

    suspend fun pay(payee: String, amountPaise: Long, ttlSeconds: Int): String = locked {
        val request = PayRequest(UUID.randomUUID(), now(), ttlSeconds, amountPaise, payee)
        val message = codec().seal(request)
        val txn = request.txn.toString()
        val row = SimPaymentRow(txn, payee, amountPaise, request.issuedAt, request.expiresAt, PaymentState.CREATED)
        dao.begin(row, message.nonce)
        send(message.text)
        txn
    }

    override suspend fun askStatus(txn: String) = locked {
        val message = codec().seal(StatusRequest(UUID.fromString(txn), now(), DEFAULT_TTL_SECONDS))
        dao.insert(SentMessageRow(message.nonce, txn))
        send(message.text)
    }

    /** Safe to repeat after a crash, because old results are ignored. */
    override suspend fun receive() = locked {
        importEnrolment()
        for (file in inbox.listFiles { file -> file.extension == "sms" }.orEmpty().sortedBy(File::lastModified)) {
            if (file.length() <= PhoneCodec.MAX_CHARS && dao.deviceId() != null) {
                codec().open(file.readText())?.let { dao.apply(it, now()) }
            }
            file.delete()
        }
    }

    suspend fun changes(txn: String): List<SimStateChangeRow> = dao.changes(txn)

    fun close() = database.close()

    fun deleteKeys() = keys.delete()

    private suspend fun <T> locked(work: suspend () -> T): T =
        withContext(Dispatchers.IO) { mutex.withLock { work() } }

    private suspend fun codec(): PhoneCodec = PhoneCodec(
        checkNotNull(dao.deviceId()) { "not enrolled" },
        checkNotNull(keys.toBank) { "key missing" },
        checkNotNull(keys.toPhone) { "key missing" },
    )

    private suspend fun importEnrolment() {
        if (!enrolmentFile.exists()) return
        val enrolment = JSONObject(enrolmentFile.readText())
        val decoder = Base64.getDecoder()
        keys.import(decoder.decode(enrolment.getString("toBankKey")), decoder.decode(enrolment.getString("toPhoneKey")))
        dao.enrol(enrolment.getLong("deviceId"))
        // Last, so that an interrupted import is simply repeated.
        check(enrolmentFile.delete()) { "enrolment file could not be removed" }
    }

    /** The rename makes the message appear to the relay all at once. */
    private fun send(text: String) {
        outbox.mkdirs()
        val id = UUID.randomUUID()
        val draft = File(outbox, "$id.tmp")
        draft.writeText(text)
        check(draft.renameTo(File(outbox, "$id.sms"))) { "message could not be queued" }
    }

    companion object {
        const val DEFAULT_TTL_SECONDS = 600
    }
}
