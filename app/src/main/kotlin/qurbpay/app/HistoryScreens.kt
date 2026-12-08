package qurbpay.app

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.text.DateFormat
import java.util.Date
import qurbpay.payment.PaymentAttempt
import qurbpay.payment.PaymentState
import qurbpay.payment.UserReport
import qurbpay.payment.formatRupees
import qurbpay.payment.maskMobileNumbers

@Composable
fun HistoryScreen(
    attempts: List<PaymentAttempt>?,
    onOpen: (String) -> Unit,
    onScan: () -> Unit,
    onDeleteAll: () -> Unit,
) {
    if (attempts == null) return
    if (attempts.isEmpty()) {
        MessageScreen(
            title = stringResource(R.string.history),
            message = stringResource(R.string.history_empty),
            action = stringResource(R.string.scan_a_code),
            onAction = onScan,
        )
        return
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(R.string.history, onScan)
        LazyColumn {
            items(attempts, key = PaymentAttempt::id) { attempt ->
                PaymentRow(
                    tone = attempt.tone(),
                    // Anyone can put any name in a QR code, so the UPI ID identifies the payment.
                    payee = maskMobileNumbers(attempt.payeeVpa),
                    amountPaise = attempt.amountPaise,
                    status = stringResource(attempt.statusLabel()),
                    atMillis = attempt.createdAtMillis,
                    onClick = { onOpen(attempt.id) },
                )
            }
            item {
                DeleteButton(
                    label = R.string.delete_all,
                    question = R.string.delete_all_question,
                    warning = if (attempts.any { it.isUnresolved }) R.string.delete_unresolved_warning else null,
                    onDelete = onDeleteAll,
                    modifier = Modifier.padding(20.dp),
                )
            }
        }
    }
}

@Composable
fun PaymentRow(tone: Tone, payee: String, amountPaise: Long, status: String, atMillis: Long, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp)) {
        ToneSymbol(tone)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Row {
                Text(
                    payee,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(formatRupees(amountPaise), Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
            }
            Text(status, style = MaterialTheme.typography.bodyMedium)
            Text(
                formatTime(atMillis),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DeleteButton(
    @StringRes label: Int,
    @StringRes question: Int,
    @StringRes warning: Int?,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var asking by rememberSaveable { mutableStateOf(false) }
    TextButton({ asking = true }, modifier.fillMaxWidth()) {
        Text(stringResource(label), color = MaterialTheme.colorScheme.error)
    }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(question)) },
            text = {
                val lines = listOfNotNull(R.string.delete_permanent, warning).map { stringResource(it) }
                Text(lines.joinToString("\n\n"))
            },
            confirmButton = {
                TextButton({
                    asking = false
                    onDelete()
                }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton({ asking = false }) { Text(stringResource(R.string.keep)) } },
        )
    }
}

@Composable
fun AttemptScreen(
    attempt: PaymentAttempt,
    onReport: (UserReport) -> Unit,
    onDelete: () -> Unit,
    onDone: () -> Unit,
) {
    Page(R.string.history, onDone, actions = { MainButton(R.string.done, onDone) }) {
        StatusPanel(
            attempt.tone(),
            stringResource(attempt.statusLabel()),
            attempt.explanation()?.let { stringResource(it) },
        )
        Panel {
            Detail(R.string.label_amount, formatRupees(attempt.amountPaise), style = MaterialTheme.typography.displaySmall)
            Detail(R.string.label_vpa, maskMobileNumbers(attempt.payeeVpa))
            attempt.payeeName?.let { Detail(R.string.label_name, maskMobileNumbers(it)) }
            Detail(R.string.label_started, formatTime(attempt.createdAtMillis))
        }
        if (attempt.needsUserReport()) {
            Panel {
                Text(stringResource(R.string.report_prompt), style = MaterialTheme.typography.titleMedium)
                if (attempt.userReport != UserReport.SAYS_PAID) ReportButton(R.string.report_paid) { onReport(UserReport.SAYS_PAID) }
                if (attempt.userReport != UserReport.SAYS_NOT_PAID) {
                    ReportButton(R.string.report_not_paid) { onReport(UserReport.SAYS_NOT_PAID) }
                }
            }
        }
        DeleteButton(
            label = R.string.delete_one,
            question = R.string.delete_one_question,
            warning = if (attempt.isUnresolved) R.string.delete_unresolved_warning else null,
            onDelete = onDelete,
        )
    }
}

@Composable
private fun ReportButton(@StringRes label: Int, onClick: () -> Unit) {
    OutlinedButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) {
        Text(stringResource(label), textAlign = TextAlign.Center)
    }
}

fun formatTime(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))

private fun PaymentAttempt.needsUserReport() =
    state == PaymentState.AWAITING_AUTHORIZATION || state == PaymentState.UNKNOWN

private fun PaymentAttempt.tone(): Tone = when (state) {
    PaymentState.AWAITING_AUTHORIZATION, PaymentState.UNKNOWN -> if (userReport == null) Tone.UNCERTAIN else Tone.NOTE
    PaymentState.SUBMITTED, PaymentState.PENDING -> Tone.UNCERTAIN
    PaymentState.SUCCESS -> Tone.CONFIRMED
    PaymentState.FAILED -> Tone.REFUSED
    PaymentState.REVERSED -> Tone.RETURNED
    PaymentState.CREATED, PaymentState.CANCELLED -> Tone.NOTE
}

/** A user's own note is worded as theirs, never as a confirmed result. */
@StringRes
private fun PaymentAttempt.statusLabel(): Int = when (state) {
    PaymentState.CREATED -> R.string.status_created
    PaymentState.AWAITING_AUTHORIZATION, PaymentState.UNKNOWN -> when (userReport) {
        null -> R.string.status_unknown
        UserReport.SAYS_PAID -> R.string.status_user_paid
        UserReport.SAYS_NOT_PAID -> R.string.status_user_not_paid
    }
    PaymentState.SUBMITTED, PaymentState.PENDING -> R.string.status_pending
    PaymentState.SUCCESS -> R.string.status_success
    PaymentState.FAILED -> R.string.status_failed
    PaymentState.REVERSED -> R.string.status_reversed
    PaymentState.CANCELLED -> R.string.status_cancelled
}

@StringRes
private fun PaymentAttempt.explanation(): Int? = when {
    !needsUserReport() -> if (state == PaymentState.FAILED) R.string.explain_failed else null
    userReport == null -> R.string.explain_unknown
    else -> R.string.explain_user_report
}
