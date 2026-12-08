package qurbpay.app.simulation

import android.content.Context
import androidx.core.content.edit
import androidx.room.Room
import java.io.File
import java.util.Base64
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import qurbpay.payment.PaymentState
import qurbpay.simulation.PayRequest
import qurbpay.simulation.PhoneCodec
import qurbpay.simulation.StatusRequest

/** How messages leave the phone. Chosen before paying and never changed for a payment that was sent. */
enum class Route { SMS, SHOP }

interface SimulationGateway {
    /** Newest first. */
    val payments: Flow<List<SimPaymentRow>>

    /** Null until the phone is linked to the simulated bank. */
    val deviceId: Flow<Long?>

    val route: StateFlow<Route>

    fun use(route: Route)

    /**
     * Sends a payment exactly once and returns its ID. If it is lost, only [askStatus] can find out.
     * Null means that no shop was found, so there is no payment.
     */
    suspend fun pay(payee: String, amountPaise: Long): String?

    /** Returns false if no shop was found. Asking moves no money, so it may take either route. */
    suspend fun askStatus(txn: String): Boolean

    /** Takes in whatever the relay has left. */
    suspend fun receive()
}

/**
 * Exchanges encrypted messages with the simulated bank, in one of two ways:
 * - SMS: through files in this app's private storage. The relay on the laptop moves them over ADB, which Android
 *   allows for debug builds only, and can send them as real texts.
 * - Shop: by Bluetooth to a device across the counter, which passes them on.
 */
class SimulationClient(
    context: Context,
    private val name: String = "simulation",
    private val shop: Shop = BluetoothShop(context),
    private val now: () -> Long = { System.currentTimeMillis() / 1000 },
) : SimulationGateway {
    private val directory = File(context.filesDir, name)
    private val inbox = File(directory, "inbox")
    private val outbox = File(directory, "outbox")
    private val enrolmentFile = File(directory, "enrolment.json")
    private val keys = SimulationKeys(name)
    private val database = Room.databaseBuilder(context, SimulationDatabase::class.java, "$name.db").build()
    private val dao = database.payments()
    private val settings = context.getSharedPreferences(name, Context.MODE_PRIVATE)
    private val chosen = MutableStateFlow(if (settings.getBoolean(USE_SHOP, false)) Route.SHOP else Route.SMS)

    /** Waits for answers from the shop, whichever screen is open. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Stops a new enrolment from swapping keys while a message is being written or read. */
    private val mutex = Mutex()

    override val payments: Flow<List<SimPaymentRow>> = dao.observePayments()
    override val deviceId: Flow<Long?> = dao.observeDeviceId()

    override val route: StateFlow<Route> = chosen

    override fun use(route: Route) {
        chosen.value = route
        settings.edit { putBoolean(USE_SHOP, route == Route.SHOP) }
    }

    override suspend fun pay(payee: String, amountPaise: Long): String? = pay(payee, amountPaise, DEFAULT_TTL_SECONDS)

    suspend fun pay(payee: String, amountPaise: Long, ttlSeconds: Int): String? =
        deliver { preparePayment(payee, amountPaise, ttlSeconds) }

    override suspend fun askStatus(txn: String): Boolean = deliver { prepareQuestion(txn) } != null

    /** The shop is found first. Only then is anything saved as sent, because from then on it may reach the bank. */
    private suspend fun deliver(prepare: suspend () -> Outgoing): String? {
        if (chosen.value == Route.SMS) {
            return locked { prepare().also { send(it.text) }.txn }
        }
        val connection = shop.connect() ?: return null
        // Once connected, saving and sending belong together, even if the user leaves the screen.
        return withContext(NonCancellable) {
            val message = try {
                locked { prepare() }
            } catch (e: Exception) {
                connection.close()
                throw e
            }
            scope.launch {
                connection.use { it.exchange(message.text) }?.let { locked { accept(it) } }
            }.invokeOnCompletion { connection.close() }
            message.txn
        }
    }

    private class Outgoing(val txn: String, val text: String)

    private suspend fun preparePayment(payee: String, amountPaise: Long, ttlSeconds: Int): Outgoing {
        val request = PayRequest(UUID.randomUUID(), now(), ttlSeconds, amountPaise, payee)
        val message = codec().seal(request)
        val txn = request.txn.toString()
        val row = SimPaymentRow(txn, payee, amountPaise, request.issuedAt, request.expiresAt, PaymentState.CREATED)
        dao.begin(row, message.nonce)
        return Outgoing(txn, message.text)
    }

    private suspend fun prepareQuestion(txn: String): Outgoing {
        val message = codec().seal(StatusRequest(UUID.fromString(txn), now(), DEFAULT_TTL_SECONDS))
        dao.insert(SentMessageRow(message.nonce, txn))
        return Outgoing(txn, message.text)
    }

    /** Whoever delivered it, only the bank's own answer to one of this phone's messages counts. */
    private suspend fun accept(text: String) {
        if (text.length <= PhoneCodec.MAX_CHARS && dao.deviceId() != null) codec().open(text)?.let { dao.apply(it, now()) }
    }

    /** Safe to repeat after a crash, because old results are ignored. */
    override suspend fun receive() = locked {
        importEnrolment()
        for (file in inbox.listFiles { file -> file.extension == "sms" }.orEmpty().sortedBy(File::lastModified)) {
            if (file.length() <= PhoneCodec.MAX_CHARS) accept(file.readText())
            file.delete()
        }
    }

    suspend fun changes(txn: String): List<SimStateChangeRow> = dao.changes(txn)

    fun close() {
        scope.cancel()
        database.close()
    }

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
        private const val USE_SHOP = "useShop"
    }
}
