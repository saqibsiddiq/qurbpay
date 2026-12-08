package qurbpay.app

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import qurbpay.payment.DraftError

@Composable
fun QurbPayApp(viewModel: PaymentViewModel) {
    val attempts by viewModel.attempts.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize()) {
        BackHandler(enabled = viewModel.screen != Screen.Scan, onBack = viewModel::back)
        when (val screen = viewModel.screen) {
            Screen.Scan -> ScanScreen(viewModel::onQrText, viewModel::enterVpa, viewModel::showHistory)
            Screen.EnterVpa -> EnterVpaScreen(viewModel::onVpaEntered, viewModel::back)
            is Screen.Rejected -> MessageScreen(
                title = stringResource(R.string.rejected_title),
                message = stringResource(screen.error.message()),
                action = stringResource(R.string.scan_again),
                onAction = viewModel::scan,
                tone = Tone.REFUSED,
            )
            is Screen.Review -> ReviewScreen(screen, viewModel::onAmountEntered, viewModel::scan)
            is Screen.Confirm -> ConfirmScreen(screen, viewModel::openDialer, viewModel::back)
            Screen.History -> HistoryScreen(attempts, viewModel::showAttempt, viewModel::scan, viewModel::deleteAll)
            is Screen.Attempt -> attempts?.find { it.id == screen.id }?.let { attempt ->
                AttemptScreen(
                    attempt,
                    onReport = { viewModel.report(attempt.id, it) },
                    onDelete = { viewModel.delete(attempt.id) },
                    onDone = viewModel::back,
                )
            }
        }
    }
}

@StringRes
private fun DraftError.message(): Int = when (this) {
    DraftError.UNSUPPORTED_URI -> R.string.error_not_upi
    DraftError.MALFORMED_URI, DraftError.MALFORMED_PARAMETER -> R.string.error_damaged
    DraftError.DUPLICATE_PARAMETER -> R.string.error_duplicate
    DraftError.INVALID_PAYEE -> R.string.error_payee
    DraftError.INVALID_AMOUNT -> R.string.error_amount
    DraftError.UNSUPPORTED_CURRENCY -> R.string.error_currency
}
