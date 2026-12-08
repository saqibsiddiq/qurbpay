package qurbpay.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import qurbpay.payment.UssdBanking

fun interface Dialer {
    /** Returns false only if no phone app could be opened. */
    fun open(): Boolean
}

/** Opens the phone app with the bank menu code filled in. The user decides whether to call. */
class SystemDialer(private val context: Context) : Dialer {
    override fun open(): Boolean {
        // fromParts encodes "#", which would otherwise be cut off as a URI fragment.
        val intent = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", UssdBanking.CODE, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        }
    }
}
