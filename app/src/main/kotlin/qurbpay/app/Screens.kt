package qurbpay.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import qurbpay.payment.DraftError
import qurbpay.payment.UpiDraft
import qurbpay.payment.formatRupees

@Composable
fun QurbPayApp(state: ScanState, onQrText: (String) -> Unit, onScanAgain: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {
        BackHandler(enabled = state != ScanState.Scanning, onBack = onScanAgain)
        when (state) {
            ScanState.Scanning -> ScanScreen(onQrText)
            is ScanState.Review -> ReviewScreen(state.draft, onScanAgain)
            is ScanState.Rejected -> MessageScreen(
                title = stringResource(R.string.rejected_title),
                message = stringResource(state.error.message()),
                action = stringResource(R.string.scan_again),
                onAction = onScanAgain,
            )
        }
    }
}

@Composable
private fun ScanScreen(onQrText: (String) -> Unit) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    fun isGranted() =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    var granted by remember { mutableStateOf(isGranted()) }
    var mustUseSettings by rememberSaveable { mutableStateOf(false) }
    var unavailable by remember { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        granted = allowed
        // Android stops showing the prompt after repeated refusals.
        mustUseSettings = !allowed && activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == false
    }
    LifecycleResumeEffect(Unit) {
        granted = isGranted()
        onPauseOrDispose { }
    }

    when {
        !granted && mustUseSettings -> MessageScreen(
            message = stringResource(R.string.camera_needed),
            action = stringResource(R.string.open_settings),
            onAction = {
                context.startActivity(
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                )
            },
        )
        !granted -> MessageScreen(
            message = stringResource(R.string.camera_needed),
            action = stringResource(R.string.allow_camera),
            onAction = { request.launch(Manifest.permission.CAMERA) },
        )
        unavailable -> MessageScreen(
            message = stringResource(R.string.camera_unavailable),
            action = stringResource(R.string.try_again),
            onAction = { unavailable = false },
        )
        else -> Box(Modifier.fillMaxSize()) {
            CameraScanner(onQrText, onUnavailable = { unavailable = true }, Modifier.fillMaxSize())
            Surface(
                modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(24.dp),
                shape = MaterialTheme.shapes.large,
            ) {
                Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.scan_prompt), style = MaterialTheme.typography.titleMedium)
                    Text(stringResource(R.string.scan_offline), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
private fun ReviewScreen(draft: UpiDraft, onScanAgain: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            stringResource(R.string.review_title),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.semantics { heading() },
        )
        Notice(stringResource(R.string.not_paid))
        // The UPI ID decides who is paid, so it is shown in full and ahead of the name.
        Detail(R.string.label_vpa, draft.payeeVpa, MaterialTheme.typography.titleLarge, maxLines = Int.MAX_VALUE)
        draft.payeeName?.let { Detail(R.string.label_name, it) }
        Detail(
            R.string.label_amount,
            draft.amountPaise?.let(::formatRupees) ?: stringResource(R.string.amount_open),
            MaterialTheme.typography.titleLarge,
        )
        if (draft.amountPaise == null) {
            draft.minimumPaise?.let { Detail(R.string.label_minimum, formatRupees(it)) }
        }
        draft.reference?.let { Detail(R.string.label_reference, it) }
        draft.note?.let { Detail(R.string.label_note, it) }
        Text(stringResource(R.string.verify_payee), style = MaterialTheme.typography.bodyMedium)
        if (draft.hasUncheckedSignature) {
            Text(stringResource(R.string.signature_unchecked), style = MaterialTheme.typography.bodyMedium)
        }
        Button(onScanAgain, Modifier.fillMaxWidth()) { Text(stringResource(R.string.scan_again)) }
    }
}

@Composable
private fun Notice(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text, Modifier.padding(16.dp))
    }
}

@Composable
private fun Detail(
    @StringRes label: Int,
    value: String,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    maxLines: Int = 3,
) {
    Column(Modifier.semantics(mergeDescendants = true) { }) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MessageScreen(message: String, action: String, onAction: () -> Unit, title: String? = null) {
    Column(
        modifier = Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (title != null) {
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
        }
        Text(message, style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
        Button(onAction) { Text(action) }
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
