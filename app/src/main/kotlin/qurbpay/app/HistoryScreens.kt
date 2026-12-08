package qurbpay.app

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.text.DateFormat
import java.util.Date
import qurbpay.payment.PaymentAttempt
import qurbpay.payment.PaymentState
import qurbpay.payment.UserReport
import qurbpay.payment.formatRupees
import qurbpay.payment.maskMobileNumbers

@Composable
fun HistoryScreen(attempts: List<PaymentAttempt>?, onOpen: (String) -> Unit, onDeleteAll: () -> Unit, onBack: () -> Unit) {
    if (attempts == null) return
    if (attempts.isEmpty()) {
        StatePage(Dots.NOTE, Ui.quiet, stringResource(R.string.history), stringResource(R.string.history_empty), top = { TopBar(onBack) }) {
            MainButton(R.string.done, onBack)
        }
        return
    }
    var asking by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(onBack) { IconAction(R.drawable.ic_trash, R.string.delete, { asking = true }) }
        LazyColumn {
            item { BigWords(stringResource(R.string.history), Modifier.padding(horizontal = Ui.gutter, vertical = 12.dp)) }
            items(attempts, key = PaymentAttempt::id) { attempt ->
                PaymentRow(
                    attempt.look().second,
                    // Anyone can put any name in a QR code, so the UPI ID identifies the payment.
                    maskMobileNumbers(attempt.payeeVpa),
                    stringResource(attempt.status()),
                    attempt.amountPaise,
                    attempt.createdAtMillis,
                    onClick = { onOpen(attempt.id) },
                )
            }
        }
    }
    if (asking) {
        DeleteDialog(R.string.delete_all_question, attempts.any { it.isUnresolved }, { asking = false }) {
            asking = false
            onDeleteAll()
        }
    }
}

@Composable
fun PaymentRow(color: Color, payee: String, status: String, amountPaise: Long, atMillis: Long, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Ui.gutter, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(payee, style = Ui.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Tag(status, color)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(formatRupees(amountPaise), style = Ui.name)
            Text(formatDay(atMillis), style = Ui.small, color = Ui.faint)
        }
    }
}

/** One payment: what is known about it, and what the user can do. Notes are added from History, at leisure. */
@Composable
fun AttemptScreen(
    attempt: PaymentAttempt,
    canAddNote: Boolean,
    onReport: (UserReport) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
) {
    var asking by rememberSaveable { mutableStateOf(false) }
    val (dots, color) = attempt.look()
    StatePage(
        dots,
        color,
        stringResource(attempt.status()),
        attempt.line()?.let { stringResource(it) },
        top = { TopBar(onBack) { IconAction(R.drawable.ic_trash, R.string.delete, { asking = true }) } },
        more = { PaymentFacts(attempt.amountPaise, maskMobileNumbers(attempt.payeeVpa), attempt.createdAtMillis) },
    ) {
        if (canAddNote && attempt.isOpen()) {
            TwoButtons(
                { OtherButton(R.string.not_paid, { onReport(UserReport.SAYS_NOT_PAID) }, it, enabled = attempt.userReport != UserReport.SAYS_NOT_PAID) },
                { OtherButton(R.string.paid, { onReport(UserReport.SAYS_PAID) }, it, enabled = attempt.userReport != UserReport.SAYS_PAID) },
            )
        }
        MainButton(R.string.done, onBack)
    }
    if (asking) {
        DeleteDialog(R.string.delete_one_question, attempt.isUnresolved, { asking = false }) {
            asking = false
            onDelete()
        }
    }
}

@Composable
fun PaymentFacts(amountPaise: Long, payee: String, atMillis: Long) {
    Text(formatRupees(amountPaise), Modifier.padding(top = 28.dp), style = Ui.value)
    Text(payee, color = Ui.quiet)
    Text(formatTime(atMillis), style = Ui.small, color = Ui.faint)
}

@Composable
private fun DeleteDialog(@StringRes question: Int, hasUnresolved: Boolean, onKeep: () -> Unit, onDelete: () -> Unit) {
    Dialog(onKeep) { DeleteQuestion(question, hasUnresolved, onKeep, onDelete) }
}

/** Deleting cannot be undone, so here a few words stay. */
@Composable
fun DeleteQuestion(@StringRes question: Int, hasUnresolved: Boolean, onKeep: () -> Unit, onDelete: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Ui.raised, RoundedCornerShape(28.dp)).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(question), Modifier.semantics { heading() }, style = Ui.value)
        Text(stringResource(R.string.delete_permanent), color = Ui.quiet)
        if (hasUnresolved) Text(stringResource(R.string.delete_unresolved_warning), color = Ui.unknown)
        TwoButtons(
            { MainButton(R.string.keep, onKeep, it, color = Ui.faint) },
            { MainButton(R.string.delete, onDelete, it, color = Ui.refused) },
        )
    }
}

fun formatTime(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))

private fun formatDay(millis: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))

/** No authority has answered, so only the user can say more. */
private fun PaymentAttempt.isOpen() = state == PaymentState.AWAITING_AUTHORIZATION || state == PaymentState.UNKNOWN

private fun PaymentAttempt.look(): Pair<Dots, Color> = when (state) {
    PaymentState.AWAITING_AUTHORIZATION, PaymentState.UNKNOWN ->
        if (userReport == null) Dots.QUESTION to Ui.unknown else Dots.NOTE to Ui.quiet
    PaymentState.SUBMITTED, PaymentState.PENDING -> Dots.QUESTION to Ui.unknown
    PaymentState.SUCCESS -> Dots.CHECK to Ui.confirmed
    PaymentState.FAILED -> Dots.CROSS to Ui.refused
    PaymentState.REVERSED -> Dots.BACK to Ui.quiet
    PaymentState.CREATED, PaymentState.CANCELLED -> Dots.CROSS to Ui.quiet
}

/** A user's own note is worded as theirs, never as a confirmed result. */
@StringRes
private fun PaymentAttempt.status(): Int = when (state) {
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
private fun PaymentAttempt.line(): Int? = when {
    !isOpen() -> if (state == PaymentState.FAILED) R.string.explain_failed else null
    userReport == null -> R.string.check_bank
    else -> R.string.not_confirmed_by_bank
}
