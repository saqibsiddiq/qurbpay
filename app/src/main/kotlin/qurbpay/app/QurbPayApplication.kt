package qurbpay.app

import android.app.Application

class QurbPayApplication : Application() {
    val paymentStore: PaymentStore by lazy {
        RoomPaymentStore(PaymentDatabase.open(this, "payments.db"))
    }
}
