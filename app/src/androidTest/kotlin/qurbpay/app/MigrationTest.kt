package qurbpay.app

import android.content.Context
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import qurbpay.payment.Channel
import qurbpay.payment.PaymentAttempt
import qurbpay.payment.PaymentState
import qurbpay.payment.UserReport

/** Opens a database as an older app left it. Room itself checks that the upgraded tables are right. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "migration-test.db"

    @Before
    @After
    fun deleteDatabase() {
        context.deleteDatabase(name)
    }

    @Test
    fun paymentsFromVersion1AreKeptAsUssd() = runBlocking {
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { old ->
            version1.forEach(old::execSQL)
            old.execSQL("INSERT INTO attempt VALUES ('a', 'fixture@sandbox', NULL, 1050, 'UNKNOWN', 5, 'SAYS_PAID')")
            old.execSQL("INSERT INTO state_change VALUES (1, 'a', NULL, 'CREATED', 'APP', 'USER_CONFIRMED', 5)")
            old.version = 1
        }
        val database = Room.databaseBuilder(context, PaymentDatabase::class.java, name).build()
        try {
            assertEquals(
                listOf(
                    PaymentAttempt(
                        "a", Channel.USSD, "fixture@sandbox", null, 1050, PaymentState.UNKNOWN, 5, UserReport.SAYS_PAID,
                    ),
                ),
                RoomPaymentStore(database.payments()).attempts.first(),
            )
            assertEquals(ChangeReason.USER_CONFIRMED, database.payments().changes("a").single().reason)
        } finally {
            database.close()
        }
    }

    private companion object {
        /** Copied from schemas/qurbpay.app.PaymentDatabase/1.json. */
        val version1 = listOf(
            """CREATE TABLE IF NOT EXISTS `attempt` (`id` TEXT NOT NULL, `payeeVpa` TEXT NOT NULL, `payeeName` TEXT, `amountPaise` INTEGER NOT NULL, `state` TEXT NOT NULL, `createdAtMillis` INTEGER NOT NULL, `userReport` TEXT, PRIMARY KEY(`id`))""",
            """CREATE TABLE IF NOT EXISTS `state_change` (`sequence` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `attemptId` TEXT NOT NULL, `fromState` TEXT, `toState` TEXT NOT NULL, `source` TEXT NOT NULL, `reason` TEXT NOT NULL, `atMillis` INTEGER NOT NULL, FOREIGN KEY(`attemptId`) REFERENCES `attempt`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION )""",
            """CREATE INDEX IF NOT EXISTS `index_state_change_attemptId` ON `state_change` (`attemptId`)""",
            """CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)""",
            """INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, '5971cf278fed92d604d37cd086ac49ca')""",
        )
    }
}
