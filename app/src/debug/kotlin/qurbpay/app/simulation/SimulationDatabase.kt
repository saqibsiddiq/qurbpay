package qurbpay.app.simulation

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import qurbpay.payment.EvidenceSource
import qurbpay.payment.PaymentState
import qurbpay.payment.PaymentStateMachine
import qurbpay.simulation.BankResult
import qurbpay.simulation.PaymentKnowledge
import qurbpay.simulation.Verdict
import qurbpay.simulation.judge

@Entity(tableName = "enrolment")
data class EnrolmentRow(val deviceId: Long, @PrimaryKey val onlyRow: Int = 1)

@Entity(tableName = "sim_payment")
data class SimPaymentRow(
    @PrimaryKey val txn: String,
    val payee: String,
    val amountPaise: Long,
    val issuedAt: Long,
    val expiresAt: Long,
    val state: PaymentState,
    val version: Long = 0,
    val contradicted: Boolean = false,
)

/** Nonces of messages this phone sent. A reply must answer one of them. */
@Entity(
    tableName = "sent_message",
    foreignKeys = [
        ForeignKey(SimPaymentRow::class, parentColumns = ["txn"], childColumns = ["txn"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("txn")],
)
data class SentMessageRow(@PrimaryKey val nonce: String, val txn: String)

@Entity(
    tableName = "sim_state_change",
    foreignKeys = [
        ForeignKey(SimPaymentRow::class, parentColumns = ["txn"], childColumns = ["txn"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index("txn")],
)
data class SimStateChangeRow(
    @PrimaryKey(autoGenerate = true) val sequence: Long = 0,
    val txn: String,
    val fromState: PaymentState,
    val toState: PaymentState,
    val source: EvidenceSource,
    val at: Long,
)

@Dao
abstract class SimulationDao {
    @Query("SELECT * FROM sim_payment ORDER BY issuedAt DESC, rowid DESC")
    abstract fun observePayments(): Flow<List<SimPaymentRow>>

    @Query("SELECT deviceId FROM enrolment")
    abstract fun observeDeviceId(): Flow<Long?>

    @Query("SELECT deviceId FROM enrolment")
    abstract suspend fun deviceId(): Long?

    @Query("SELECT * FROM sim_payment WHERE txn = :txn")
    abstract suspend fun find(txn: String): SimPaymentRow?

    @Query("SELECT * FROM sim_state_change WHERE txn = :txn ORDER BY sequence")
    abstract suspend fun changes(txn: String): List<SimStateChangeRow>

    @Insert
    abstract suspend fun insert(message: SentMessageRow)

    @Insert
    protected abstract suspend fun insert(payment: SimPaymentRow)

    @Insert
    protected abstract suspend fun insert(change: SimStateChangeRow)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    protected abstract suspend fun insert(enrolment: EnrolmentRow)

    @Query("DELETE FROM sim_payment")
    protected abstract suspend fun deletePayments()

    @Query("SELECT EXISTS(SELECT 1 FROM sent_message WHERE nonce = :nonce AND txn = :txn)")
    protected abstract suspend fun wasSent(nonce: String, txn: String): Boolean

    @Query("UPDATE sim_payment SET state = :state, version = :version WHERE txn = :txn")
    protected abstract suspend fun setState(txn: String, state: PaymentState, version: Long)

    @Query("UPDATE sim_payment SET contradicted = 1 WHERE txn = :txn")
    protected abstract suspend fun setContradicted(txn: String)

    /**
     * Old fake payments go too. A new identity would be told that the bank never saw them,
     * which would wrongly look like proof that they failed.
     */
    @Transaction
    open suspend fun enrol(deviceId: Long) {
        deletePayments()
        insert(EnrolmentRow(deviceId))
    }

    /**
     * Saves the payment as UNKNOWN before its message leaves. From then on it may have reached the bank,
     * and only the bank can say what happened.
     */
    @Transaction
    open suspend fun begin(payment: SimPaymentRow, nonce: String) {
        check(payment.state == PaymentState.CREATED) { "new payment must start as CREATED" }
        insert(payment)
        insert(SentMessageRow(nonce, payment.txn))
        move(payment, PaymentState.AWAITING_AUTHORIZATION, 0, EvidenceSource.APP, payment.issuedAt)
        val awaiting = payment.copy(state = PaymentState.AWAITING_AUTHORIZATION)
        move(awaiting, PaymentState.UNKNOWN, 0, EvidenceSource.APP, payment.issuedAt)
    }

    /** Applies an authentic result if it answers this phone and the rules allow it. */
    @Transaction
    open suspend fun apply(result: BankResult, now: Long) {
        val payment = find(result.txn.toString()) ?: return
        if (!wasSent(result.inReplyTo, payment.txn)) return
        val known = PaymentKnowledge(payment.amountPaise, payment.expiresAt, payment.state, payment.version)
        when (val verdict = judge(known, result)) {
            Verdict.Ignore -> Unit
            Verdict.Contradiction -> setContradicted(payment.txn)
            is Verdict.Settle -> move(payment, verdict.state, verdict.version, EvidenceSource.PAYMENT_AUTHORITY, now)
        }
    }

    private suspend fun move(payment: SimPaymentRow, to: PaymentState, version: Long, source: EvidenceSource, at: Long) {
        check(PaymentStateMachine.canMove(payment.state, to, source)) { "${payment.state} to $to is not allowed" }
        setState(payment.txn, to, version)
        insert(SimStateChangeRow(txn = payment.txn, fromState = payment.state, toState = to, source = source, at = at))
    }
}

/** Kept apart from the real history so that fake payments can never be mistaken for real ones. */
@Database(
    entities = [EnrolmentRow::class, SimPaymentRow::class, SentMessageRow::class, SimStateChangeRow::class],
    version = 1,
)
abstract class SimulationDatabase : RoomDatabase() {
    abstract fun payments(): SimulationDao
}
