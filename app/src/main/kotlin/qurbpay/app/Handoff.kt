package qurbpay.app

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import qurbpay.payment.UssdBanking

interface Handoff {
    /** Android's own assessment, which can be out of date. */
    fun hasInternet(): Boolean

    /** Fills in the bank menu code in the phone app. Returns false only if no phone app could be opened. */
    fun openDialer(): Boolean
}

class SystemHandoff(private val context: Context) : Handoff {
    override fun hasInternet(): Boolean {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    override fun openDialer(): Boolean {
        // The user decides whether to call. fromParts encodes "#", which would otherwise be cut off as a fragment.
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
