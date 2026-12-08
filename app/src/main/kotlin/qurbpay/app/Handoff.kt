package qurbpay.app

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.core.net.toUri
import qurbpay.payment.ChannelRules
import qurbpay.payment.ScannedCode

/** An installed app that says it can pay UPI codes. Its name is chosen by its developer and proves nothing. */
data class UpiApp(val label: String, val component: String)

/** Opens other apps in which the user may pay. Each call returns false only if nothing was opened. */
interface Handoff {
    /** Null if this build does not offer UPI apps. */
    fun upiApps(): List<UpiApp>?

    /** Android's own assessment, which can be out of date. */
    fun hasInternet(): Boolean

    fun openDialer(): Boolean

    fun openUpiApp(app: UpiApp, code: ScannedCode): Boolean
}

class SystemHandoff(private val context: Context) : Handoff {
    override fun upiApps(): List<UpiApp>? {
        if (!BuildConfig.UPI_APP_HANDOFF) return null
        val packages = context.packageManager
        val intent = Intent(Intent.ACTION_VIEW, "upi://pay".toUri())
        return packages.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
            .filter { it.activityInfo.exported }
            .map {
                val component = ComponentName(it.activityInfo.packageName, it.activityInfo.name)
                UpiApp(it.loadLabel(packages).toString(), component.flattenToString())
            }
            .sortedBy { it.label.lowercase() }
    }

    override fun hasInternet(): Boolean {
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** Fills in the bank menu code. The user decides whether to call. */
    override fun openDialer(): Boolean =
        // fromParts encodes "#", which would otherwise be cut off as a URI fragment.
        open(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", ChannelRules.USSD_CODE, null)))

    override fun openUpiApp(app: UpiApp, code: ScannedCode): Boolean {
        check(BuildConfig.UPI_APP_HANDOFF) { "not offered in this build" }
        return open(upiIntent(app, code))
    }

    private fun open(intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false // The chosen app does not let others open it.
    }
}

/** Addresses one app, so that no other app receives the code. The scanned text must arrive unchanged. */
internal fun upiIntent(app: UpiApp, code: ScannedCode): Intent =
    Intent(Intent.ACTION_VIEW, code.text.toUri()).setComponent(ComponentName.unflattenFromString(app.component))
