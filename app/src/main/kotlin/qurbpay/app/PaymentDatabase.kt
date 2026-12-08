package qurbpay.app

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import qurbpay.payment.Channel
import qurbpay.payment.EvidenceSource
import qurbpay.payment.PaymentState
import qurbpay.payment.PaymentStateMachine
import qurbpay.payment.UserReport

@Entity(tableName = "attempt")
data class AttemptRow(
    @PrimaryKey val id: String,
    val payeeVpa: String,
    val payeeName: String?,
    val amountPaise: Long,
    val state: PaymentState,
    val createdAtMillis: Long,
    val userReport: UserReport?,
    /** Version 1 of the database knew only *99#. */
    @ColumnInfo(defaultValue = "USSD") val channel: Channel,
)

/** Stored by name, so existing names must not change. */
enum class ChangeReason {
    USER_CONFIRMED,
    OPENING_DIALER,
    DIALER_UNAVAILABLE,
    LEFT_WITHOUT_RESULT,

    // Written by test builds of version 0.3.0 only.
    OPENING_UPI_APP,
    UPI_APP_UNAVAILABLE,
}

/** Audit trail of state changes. Rows are only added, until the user deletes the attempt. */
@Entity(
    tableName = "state_change",
    foreignKeys = [ForeignKey(entity = AttemptRow::class, parentColumns = ["id"], childColumns = ["attemptId"])],
    indices = [Index("attemptId")],
)
data class StateChangeRow(
    @PrimaryKey(autoGenerate = true) val sequence: Long = 0,
    val attemptId: String,
    val fromState: PaymentState?,
    val toState: PaymentState,
    val source: EvidenceSource,
    val reason: ChangeReason,
    val atMillis: Long,
)

@Dao
abstract class PaymentDao {
    @Query("SELECT * FROM attempt ORDER BY createdAtMillis DESC, rowid DESC")
    abstract fun observeAttempts(): Flow<List<AttemptRow>>

    @Query("SELECT * FROM attempt WHERE id = :id")
    abstract suspend fun find(id: String): AttemptRow?

    @Query("SELECT * FROM attempt WHERE state = :state ORDER BY createdAtMillis DESC, rowid DESC")
    abstract suspend fun findInState(state: PaymentState): List<AttemptRow>

    /** UPI IDs do not distinguish upper and lower case. */
    @Query(
        "SELECT * FROM attempt WHERE payeeVpa = :payeeVpa COLLATE NOCASE AND amountPaise = :amountPaise " +
            "ORDER BY createdAtMillis DESC, rowid DESC",
    )
    abstract suspend fun findSamePayment(payeeVpa: String, amountPaise: Long): List<AttemptRow>

    @Query("SELECT * FROM state_change WHERE attemptId = :attemptId ORDER BY sequence")
    abstract suspend fun changes(attemptId: String): List<StateChangeRow>

    @Query("UPDATE attempt SET userReport = :report WHERE id = :id")
    abstract suspend fun setUserReport(id: String, report: UserReport): Int

    @Insert
    protected abstract suspend fun insert(attempt: AttemptRow)

    @Insert
    protected abstract suspend fun insert(change: StateChangeRow)

    @Query("UPDATE attempt SET state = :state WHERE id = :id")
    protected abstract suspend fun setState(id: String, state: PaymentState)

    @Transaction
    open suspend fun begin(attempt: AttemptRow) {
        check(attempt.state == PaymentState.CREATED) { "new attempt must start as CREATED" }
        insert(attempt)
        insert(
            StateChangeRow(
                attemptId = attempt.id,
                fromState = null,
                toState = PaymentState.CREATED,
                source = EvidenceSource.APP,
                reason = ChangeReason.USER_CONFIRMED,
                atMillis = attempt.createdAtMillis,
            ),
        )
        moveByApp(attempt.id, PaymentState.AWAITING_AUTHORIZATION, ChangeReason.OPENING_DIALER, attempt.createdAtMillis)
    }

    /** The state and its audit record are saved together or not at all. */
    @Transaction
    open suspend fun moveByApp(id: String, to: PaymentState, reason: ChangeReason, atMillis: Long) {
        val from = checkNotNull(find(id)) { "attempt not found" }.state
        check(PaymentStateMachine.canMove(from, to, EvidenceSource.APP)) { "$from to $to is not allowed" }
        setState(id, to)
        insert(
            StateChangeRow(
                attemptId = id,
                fromState = from,
                toState = to,
                source = EvidenceSource.APP,
                reason = reason,
                atMillis = atMillis,
            ),
        )
    }

    @Query("DELETE FROM state_change WHERE :id IS NULL OR attemptId = :id")
    protected abstract suspend fun deleteChanges(id: String?)

    @Query("DELETE FROM attempt WHERE :id IS NULL OR id = :id")
    protected abstract suspend fun deleteAttempts(id: String?)

    /** Deletes one attempt with its audit trail, or everything if [id] is null. */
    @Transaction
    open suspend fun delete(id: String?) {
        deleteChanges(id)
        deleteAttempts(id)
    }

    @Transaction
    open suspend fun settleInterrupted(atMillis: Long): String? {
        val interrupted = findInState(PaymentState.AWAITING_AUTHORIZATION)
        for (attempt in interrupted) {
            moveByApp(attempt.id, PaymentState.UNKNOWN, ChangeReason.LEFT_WITHOUT_RESULT, atMillis)
        }
        return interrupted.firstOrNull()?.id
    }
}

@Database(
    entities = [AttemptRow::class, StateChangeRow::class],
    version = 2,
    autoMigrations = [AutoMigration(from = 1, to = 2)],
)
abstract class PaymentDatabase : RoomDatabase() {
    abstract fun payments(): PaymentDao

    /** Also clears deleted rows from the write-ahead log, where SQLite would keep them for a while. */
    suspend fun erase(id: String?): Unit = withContext(Dispatchers.IO) {
        payments().delete(id)
        openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
    }

    companion object {
        fun open(context: Context, name: String): PaymentDatabase =
            Room.databaseBuilder(context, PaymentDatabase::class.java, name).addCallback(OverwriteDeletedRows).build()
    }

    private object OverwriteDeletedRows : Callback() {
        override fun onOpen(db: SupportSQLiteDatabase) {
            db.query("PRAGMA secure_delete = ON").use { it.moveToFirst() }
        }
    }
}
