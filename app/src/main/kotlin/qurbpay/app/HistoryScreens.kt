package qurbpay.app

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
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
        StatePage(
            Look.NEUTRAL,
            R.drawable.mark_qr_code,
            stringResource(R.string.history),
            stringResource(R.string.history_empty),
            top = { TopBar(onBack) },
        ) { PrimaryButton(R.string.done, onBack) }
        return
    }
    var asking by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(onBack, R.string.history) { IconAction(R.drawable.ic_trash, R.string.delete, { asking = true }) }
        LazyColumn {
            items(attempts, key = PaymentAttempt::id) { attempt ->
                val (look, icon) = attempt.look()
                PaymentRow(
                    look,
                    icon,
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
fun PaymentRow(look: Look, @DrawableRes icon: Int, payee: String, status: String, amountPaise: Long, atMillis: Long, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp).padding(horizontal = Qurb.gutter, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tile(look, icon)
        Column(Modifier.weight(1f)) {
            Text(payee, style = Qurb.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(status, style = Qurb.quiet, color = if (look == Look.ATTENTION) look.tint else Qurb.colors.text2)
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(formatRupees(amountPaise), style = Qurb.name)
            Text(formatDay(atMillis), style = Qurb.meta, color = Qurb.colors.text3)
        }
    }
}

/** One payment: what is known about it, and what the user can do. */
@Composable
fun AttemptScreen(attempt: PaymentAttempt, onReport: (UserReport) -> Unit, onDelete: () -> Unit, onBack: () -> Unit) {
    var asking by rememberSaveable { mutableStateOf(false) }
    val (look, icon) = attempt.look()
    StatePage(
        look,
        icon,
        stringResource(attempt.status()),
        attempt.line()?.let { stringResource(it) },
        top = { TopBar(onBack) { IconAction(R.drawable.ic_trash, R.string.delete, { asking = true }) } },
        below = {
            Text(formatRupees(attempt.amountPaise), Modifier.padding(top = 32.dp), style = Qurb.title)
            Text(maskMobileNumbers(attempt.payeeVpa), Modifier.padding(top = 2.dp), color = Qurb.colors.text2, textAlign = TextAlign.Center)
            Text(formatTime(attempt.createdAtMillis), Modifier.padding(top = 2.dp), style = Qurb.meta, color = Qurb.colors.text3)
        },
    ) {
        if (attempt.isOpen()) {
            EqualPair(
                { SecondaryButton(R.string.not_paid, { onReport(UserReport.SAYS_NOT_PAID) }, it, R.drawable.ic_x, attempt.userReport != UserReport.SAYS_NOT_PAID) },
                { SecondaryButton(R.string.paid, { onReport(UserReport.SAYS_PAID) }, it, R.drawable.ic_check, attempt.userReport != UserReport.SAYS_PAID) },
            )
        }
        PrimaryButton(R.string.done, onBack)
    }
    if (asking) {
        DeleteDialog(R.string.delete_one_question, attempt.isUnresolved, { asking = false }) {
            asking = false
            onDelete()
        }
    }
}

@Composable
private fun DeleteDialog(@StringRes question: Int, hasUnresolved: Boolean, onKeep: () -> Unit, onDelete: () -> Unit) {
    Dialog(onKeep) { DeleteQuestion(question, hasUnresolved, onKeep, onDelete) }
}

/** Deleting cannot be undone, so here a few words stay. */
@Composable
fun DeleteQuestion(@StringRes question: Int, hasUnresolved: Boolean, onKeep: () -> Unit, onDelete: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Qurb.colors.surface, Qurb.sheet).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StatusMark(Look.ERROR, R.drawable.mark_trash, size = 72.dp)
        Text(stringResource(question), Modifier.semantics { heading() }, style = Qurb.title, textAlign = TextAlign.Center)
        Text(stringResource(R.string.delete_permanent), color = Qurb.colors.text2, textAlign = TextAlign.Center)
        if (hasUnresolved) Attention(stringResource(R.string.delete_unresolved_warning))
        EqualPair(
            { SecondaryButton(R.string.keep, onKeep, it) },
            { PrimaryButton(R.string.delete, onDelete, it, color = Qurb.colors.error) },
        )
    }
}

fun formatTime(millis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(millis))

private fun formatDay(millis: Long): String = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(millis))

/** No authority has answered, so only the user can say more. */
private fun PaymentAttempt.isOpen() = state == PaymentState.AWAITING_AUTHORIZATION || state == PaymentState.UNKNOWN

private fun PaymentAttempt.look(): Pair<Look, Int> = when (state) {
    PaymentState.AWAITING_AUTHORIZATION, PaymentState.UNKNOWN ->
        if (userReport == null) Look.ATTENTION to R.drawable.mark_question else Look.NEUTRAL to R.drawable.mark_pencil_simple
    PaymentState.SUBMITTED, PaymentState.PENDING -> Look.ATTENTION to R.drawable.mark_question
    PaymentState.SUCCESS -> Look.HEALTHY to R.drawable.mark_check
    PaymentState.FAILED -> Look.ERROR to R.drawable.mark_x
    PaymentState.REVERSED -> Look.NEUTRAL to R.drawable.mark_arrow_counter_clockwise
    PaymentState.CREATED, PaymentState.CANCELLED -> Look.NEUTRAL to R.drawable.mark_x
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
