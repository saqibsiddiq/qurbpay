package qurbpay.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import qurbpay.payment.DraftError
import qurbpay.payment.DraftResult
import qurbpay.payment.UpiDraft
import qurbpay.payment.UpiDraftParser

sealed interface ScanState {
    data object Scanning : ScanState
    data class Review(val draft: UpiDraft) : ScanState
    data class Rejected(val error: DraftError) : ScanState
}

/** Holds the current scan in memory only. The raw QR text is never kept. */
class ScanViewModel : ViewModel() {
    var state: ScanState by mutableStateOf(ScanState.Scanning)
        private set

    /** The first code wins, so a late camera frame cannot replace details under review. */
    fun onQrText(text: String) {
        if (state != ScanState.Scanning) return
        state = when (val result = UpiDraftParser.parse(text)) {
            is DraftResult.Accepted -> ScanState.Review(result.draft)
            is DraftResult.Rejected -> ScanState.Rejected(result.error)
        }
    }

    fun scanAgain() {
        state = ScanState.Scanning
    }
}
