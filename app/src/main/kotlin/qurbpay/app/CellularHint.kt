package qurbpay.app

import android.content.Context
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager
import androidx.annotation.StringRes

/** Obvious reasons a call cannot work. Null means no problem was seen, not that the call will succeed. */
enum class CellularHint(@param:StringRes val message: Int) {
    AIRPLANE_MODE(R.string.hint_airplane_mode),
    NO_SIM(R.string.hint_no_sim),
}

/** Uses only information available without the phone permission. */
fun Context.cellularHint(): CellularHint? {
    if (Settings.Global.getInt(contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0) {
        return CellularHint.AIRPLANE_MODE
    }
    val telephony = getSystemService(TelephonyManager::class.java) ?: return CellularHint.NO_SIM
    val slots = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        telephony.activeModemCount
    } else {
        @Suppress("DEPRECATION")
        telephony.phoneCount
    }
    val hasReadySim = (0 until slots).any { telephony.getSimState(it) == TelephonyManager.SIM_STATE_READY }
    return if (hasReadySim) null else CellularHint.NO_SIM
}
