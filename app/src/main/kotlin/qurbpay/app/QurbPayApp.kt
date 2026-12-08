package qurbpay.app

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import qurbpay.payment.DraftError

@Composable
fun QurbPayApp(viewModel: PaymentViewModel) {
    val attempts by viewModel.attempts.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var hint by remember { mutableStateOf(context.cellularHint()) }
    var mayCall by remember { mutableStateOf(context.mayCall()) }
    val askToCall = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) viewModel.pay() else viewModel.usePhoneApp()
    }
    LifecycleResumeEffect(Unit) {
        hint = context.cellularHint()
        mayCall = context.mayCall()
        onPauseOrDispose { }
    }
    Box(Modifier.fillMaxSize()) {
        BackHandler(enabled = viewModel.screen != Screen.Home, onBack = viewModel::back)
        when (val screen = viewModel.screen) {
            Screen.Home -> HomeScreen(
                HomeState(attempts.orEmpty().count { it.isUnresolved }, viewModel.hasInternet, canCall = hint == null),
                viewModel::scan,
                viewModel::enterVpa,
                viewModel::showHistory,
            )
            Screen.Scan -> ScanScreen(viewModel::onQrText, viewModel::back)
            Screen.EnterVpa -> EnterVpaScreen(viewModel::onVpaEntered, viewModel::back)
            is Screen.Rejected -> StatePage(
                Dots.CROSS,
                Ui.refused,
                stringResource(R.string.rejected_title),
                stringResource(screen.error.message()),
                top = { TopBar(viewModel::back) },
            ) { MainButton(R.string.scan_again, viewModel::scan, icon = R.drawable.ic_qr_code) }
            is Screen.Review -> ReviewScreen(screen, viewModel::onAmountEntered, viewModel::back, R.string.pay) { close ->
                PaymentHelp(screen.byPhoneApp) {
                    close()
                    viewModel.usePhoneApp()
                }
            }
            is Screen.Confirm -> ConfirmScreen(
                screen,
                hint,
                mayCall,
                onPay = { if (screen.byPhoneApp || mayCall) viewModel.pay() else askToCall.launch(Manifest.permission.CALL_PHONE) },
                viewModel::scan,
                viewModel::back,
            )
            is Screen.BankMenu -> BankMenuScreen(screen, { viewModel.report(screen.id, it) }, viewModel::back)
            Screen.History -> HistoryScreen(attempts, viewModel::showAttempt, viewModel::deleteAll, viewModel::back)
            is Screen.Attempt -> attempts?.find { it.id == screen.id }?.let { attempt ->
                AttemptScreen(
                    attempt,
                    onReport = { viewModel.report(attempt.id, it) },
                    onDelete = { viewModel.delete(attempt.id) },
                    onBack = viewModel::back,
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
