package qurbpay.app

import android.content.ClipData
import android.content.ClipboardManager
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import qurbpay.payment.AmountCheck
import qurbpay.payment.AmountError
import qurbpay.payment.UpiDraft
import qurbpay.payment.UpiDraftParser
import qurbpay.payment.UssdBanking
import qurbpay.payment.UssdBlocker
import qurbpay.payment.checkAmount
import qurbpay.payment.formatRupees

@Composable
fun EnterVpaScreen(onEntered: (UpiDraft) -> Unit, onBack: () -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    var showError by rememberSaveable { mutableStateOf(false) }
    fun submit() {
        val draft = UpiDraftParser.fromVpa(text)
        if (draft == null) showError = true else onEntered(draft)
    }
    Page(R.string.enter_vpa, onBack, actions = { MainButton(R.string.next, ::submit) }) {
        EntryField(
            value = text,
            onValueChange = {
                text = it
                showError = false
            },
            label = R.string.label_vpa,
            error = if (showError) stringResource(R.string.vpa_invalid) else null,
            keyboardType = KeyboardType.Email,
            onDone = ::submit,
        )
    }
}

@Composable
fun ReviewScreen(screen: Screen.Review, onAmountEntered: (String) -> Unit, onBack: () -> Unit) {
    val draft = screen.draft
    var amountText by rememberSaveable(screen) { mutableStateOf(screen.amountText) }
    var showError by rememberSaveable(screen) { mutableStateOf(false) }
    val check = draft.checkAmount(amountText)
    fun submit() {
        if (check is AmountCheck.Valid) onAmountEntered(amountText) else showError = true
    }
    Page(
        R.string.review_title,
        onBack,
        actions = {
            MainButton(R.string.next, ::submit)
            TextButton(onBack, Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(stringResource(R.string.scan_again)) }
        },
    ) {
        Panel {
            // The UPI ID decides who is paid, so it is shown in full and ahead of the name.
            Detail(R.string.label_vpa, draft.payeeVpa, style = MaterialTheme.typography.titleLarge, maxLines = Int.MAX_VALUE)
            draft.payeeName?.let { Detail(R.string.label_name, it) }
            draft.amountPaise?.let {
                Detail(R.string.label_amount, formatRupees(it), style = MaterialTheme.typography.displaySmall)
            }
        }
        if (draft.amountPaise == null) {
            EntryField(
                value = amountText,
                onValueChange = {
                    amountText = it
                    showError = false
                },
                label = R.string.label_amount_entry,
                error = (check as? AmountCheck.Invalid)?.takeIf { showError }?.let { stringResource(it.error.message()) },
                keyboardType = KeyboardType.Decimal,
                onDone = ::submit,
                textStyle = MaterialTheme.typography.displaySmall,
                prefix = "₹",
            )
            draft.minimumPaise?.let { Detail(R.string.label_minimum, formatRupees(it)) }
        }
        Notice(stringResource(R.string.verify_payee))
        if (draft.reference != null || draft.note != null) {
            Panel {
                draft.reference?.let { Detail(R.string.label_reference, it) }
                draft.note?.let { Detail(R.string.label_note, it) }
            }
        }
        if (draft.hasUncheckedSignature) {
            Text(
                stringResource(R.string.signature_unchecked),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun ConfirmScreen(screen: Screen.Confirm, onOpenDialer: () -> Unit, onBack: () -> Unit) {
    Page(R.string.confirm_title, onBack) {
        Panel {
            Detail(R.string.label_amount, formatRupees(screen.amountPaise), style = MaterialTheme.typography.displaySmall)
            CopyableVpa(screen.draft.payeeVpa)
            screen.draft.payeeName?.let { Detail(R.string.label_name, it) }
        }
        // Put the way that should work right now first.
        if (screen.hasInternet) OnlineAdvice()
        UssdOption(screen, onOpenDialer)
        if (!screen.hasInternet) OnlineAdvice()
    }
}

/** QurbPay does not pass codes to UPI apps, because UPI rules bar such payments to individuals and most shops. */
@Composable
private fun OnlineAdvice() = Panel {
    OptionTitle(R.string.online_title)
    Text(stringResource(R.string.online_advice))
}

@Composable
private fun OptionTitle(@StringRes title: Int) {
    Text(
        stringResource(title),
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun CopyableVpa(vpa: String) {
    val context = LocalContext.current
    val label = stringResource(R.string.label_vpa)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Detail(
            R.string.label_vpa,
            vpa,
            Modifier.weight(1f),
            MaterialTheme.typography.titleLarge,
            maxLines = Int.MAX_VALUE,
        )
        TextButton(onClick = {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, vpa))
        }) { Text(stringResource(R.string.copy)) }
    }
}

@Composable
private fun UssdOption(screen: Screen.Confirm, onOpenDialer: () -> Unit) = Panel {
    OptionTitle(R.string.ussd_title)
    if (screen.blocker != null) {
        Text(stringResource(screen.blocker.message(), formatRupees(UssdBanking.LIMIT_PAISE)))
    } else {
        UssdSteps(screen, onOpenDialer)
    }
}

@Composable
private fun UssdSteps(screen: Screen.Confirm, onOpenDialer: () -> Unit) {
    val context = LocalContext.current
    var checkedBank by rememberSaveable(screen) { mutableStateOf(false) }
    var hint by remember { mutableStateOf(context.cellularHint()) }
    LifecycleResumeEffect(Unit) {
        hint = context.cellularHint()
        onPauseOrDispose { }
    }
    // Ahead of the instructions, so that nobody starts following them without seeing it.
    if (screen.earlier != null) {
        Notice(stringResource(R.string.earlier_unresolved, formatTime(screen.earlier.createdAtMillis)))
    }
    NumberedSteps(stringResource(R.string.ussd_steps))
    Text(
        stringResource(R.string.ussd_caveat),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    hint?.let { Notice(stringResource(it.message)) }
    if (screen.earlier != null) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(checkedBank, role = Role.Checkbox, onValueChange = { checkedBank = it })
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Checkbox(checkedBank, onCheckedChange = null)
            Text(stringResource(R.string.checked_bank), Modifier.padding(start = 12.dp))
        }
    }
    MainButton(R.string.open_dialer, onOpenDialer, enabled = screen.earlier == null || checkedBank)
}

@Composable
private fun EntryField(
    value: String,
    onValueChange: (String) -> Unit,
    @StringRes label: Int,
    error: String?,
    keyboardType: KeyboardType,
    onDone: () -> Unit,
    textStyle: TextStyle = MaterialTheme.typography.titleLarge,
    prefix: String? = null,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = Modifier.fillMaxWidth(),
        textStyle = textStyle,
        shape = MaterialTheme.shapes.medium,
        label = { Text(stringResource(label)) },
        prefix = prefix?.let { { Text(it, style = textStyle) } },
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            autoCorrectEnabled = false,
            keyboardType = keyboardType,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
    )
}

@StringRes
private fun AmountError.message(): Int = when (this) {
    AmountError.INVALID -> R.string.amount_invalid
    AmountError.BELOW_MINIMUM -> R.string.amount_below_minimum
}

@StringRes
private fun UssdBlocker.message(): Int = when (this) {
    UssdBlocker.HAS_REFERENCE -> R.string.ussd_has_reference
    UssdBlocker.OVER_LIMIT -> R.string.ussd_over_limit
}
