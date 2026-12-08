package qurbpay.app

import kotlinx.coroutines.flow.Flow
import qurbpay.payment.PaymentAttempt
import qurbpay.payment.UserReport

/** The durable record of payment attempts. */
interface PaymentStore {
    /** Newest first. */
    val attempts: Flow<List<PaymentAttempt>>

    /** Records that a payment screen is about to open. Call this before opening it. */
    suspend fun begin(payeeVpa: String, payeeName: String?, amountPaise: Long): String

    /** The payment screen provably never opened. */
    suspend fun launchFailed(id: String)

    /**
     * Marks every attempt that was left open as having an unknown outcome and returns the newest, if any.
     * Covers both returning from another app and restarting after the process was killed.
     */
    suspend fun settleInterrupted(): String?

    suspend fun findUnresolved(payeeVpa: String, amountPaise: Long): PaymentAttempt?

    suspend fun report(id: String, report: UserReport)

    /** Erases one attempt and its audit trail. */
    suspend fun delete(id: String)

    /** Erases the whole history. */
    suspend fun deleteAll()
}
