package qurbpay.app

import android.app.Application
import androidx.room.Room

class QurbPayApplication : Application() {
    val paymentStore: PaymentStore by lazy {
        RoomPaymentStore(Room.databaseBuilder(this, PaymentDatabase::class.java, "payments.db").build().payments())
    }
}
