package qurbpay.app

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.telecom.TelecomManager
import androidx.core.content.ContextCompat
import qurbpay.payment.UssdBanking

interface Handoff {
    /** Android's own assessment, which can be out of date. */
    fun hasInternet(): Boolean

    /** Fills in the bank menu code in the phone app. Returns false only if no phone app could be opened. */
    fun openDialer(): Boolean

    /** Calls are allowed and no obvious problem, such as airplane mode, was seen. */
    fun canCallNow(): Boolean

    /**
     * Copies the UPI ID and calls the bank menu without leaving the app. The user answers in Android's own dialog,
     * which this app cannot read. Returns false only if no call was placed.
     */
    fun callBankMenu(payeeVpa: String): Boolean
}

fun Context.mayCall(): Boolean =
    ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED

fun Context.copyVpa(vpa: String) =
    getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(getString(R.string.label_vpa), vpa))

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

    override fun canCallNow(): Boolean = context.mayCall() && context.cellularHint() == null

    override fun callBankMenu(payeeVpa: String): Boolean {
        val telecom = context.getSystemService(TelecomManager::class.java)
        if (telecom == null || !context.mayCall()) return false
        context.copyVpa(payeeVpa)
        return try {
            // Always this fixed code. Nothing from a QR code may ever reach the number that is called.
            telecom.placeCall(Uri.fromParts("tel", UssdBanking.UPI_ID_CODE, null), null)
            true
        } catch (_: SecurityException) {
            false
        }
    }
}
