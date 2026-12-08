package qurbpay.app

import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import qurbpay.payment.Channel
import qurbpay.payment.PaymentAttempt
import qurbpay.payment.PaymentState
import qurbpay.payment.UserReport

class RoomPaymentStore(
    private val database: PaymentDatabase,
    private val now: () -> Long = System::currentTimeMillis,
) : PaymentStore {
    private val dao = database.payments()

    override val attempts: Flow<List<PaymentAttempt>> =
        dao.observeAttempts().map { rows -> rows.map(AttemptRow::toAttempt) }

    override suspend fun begin(payeeVpa: String, payeeName: String?, amountPaise: Long): String {
        require(amountPaise > 0) { "amount must be positive" }
        val id = UUID.randomUUID().toString()
        dao.begin(AttemptRow(id, payeeVpa, payeeName, amountPaise, PaymentState.CREATED, now(), null, Channel.USSD))
        return id
    }

    override suspend fun launchFailed(id: String) =
        dao.moveByApp(id, PaymentState.FAILED, ChangeReason.DIALER_UNAVAILABLE, now())

    override suspend fun settleInterrupted(): String? = dao.settleInterrupted(now())

    override suspend fun findUnresolved(payeeVpa: String, amountPaise: Long): PaymentAttempt? =
        dao.findSamePayment(payeeVpa, amountPaise).map(AttemptRow::toAttempt).firstOrNull { it.isUnresolved }

    override suspend fun report(id: String, report: UserReport) =
        check(dao.setUserReport(id, report) == 1) { "attempt not found" }

    override suspend fun delete(id: String) = database.erase(id)

    override suspend fun deleteAll() = database.erase(id = null)
}

private fun AttemptRow.toAttempt() =
    PaymentAttempt(id, channel, payeeVpa, payeeName, amountPaise, state, createdAtMillis, userReport)
