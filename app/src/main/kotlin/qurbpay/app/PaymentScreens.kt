package qurbpay.app

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import qurbpay.payment.AmountCheck
import qurbpay.payment.AmountError
import qurbpay.payment.PaymentAttempt
import qurbpay.payment.UpiDraft
import qurbpay.payment.UpiDraftParser
import qurbpay.payment.UserReport
import qurbpay.payment.UssdBanking
import qurbpay.payment.UssdBlocker
import qurbpay.payment.checkAmount
import qurbpay.payment.formatRupees

@Composable
fun EnterVpaScreen(onEntered: (UpiDraft) -> Unit, onBack: () -> Unit) {
    val field = rememberTextFieldState()
    // The text that was refused. The message goes away as soon as it is changed.
    var refused by rememberSaveable { mutableStateOf<String?>(null) }
    fun submit() {
        val text = field.text.toString()
        val draft = UpiDraftParser.fromVpa(text)
        if (draft == null) refused = text else onEntered(draft)
    }
    Page({ TopBar(onBack) }, actions = { MainButton(R.string.next, ::submit, enabled = field.text.isNotBlank()) }) {
        Text(stringResource(R.string.label_vpa), color = Ui.quiet)
        LargeField(field, R.string.enter_vpa, "name@bank", Ui.big, KeyboardType.Email, ::submit)
        FieldError(if (refused == field.text.toString()) R.string.vpa_invalid else null)
    }
}

/** Who and how much. The UPI ID decides who is paid, so it is always shown in full. */
@Composable
fun ReviewScreen(screen: Screen.Review, onAmountEntered: (String) -> Unit, onBack: () -> Unit) {
    val draft = screen.draft
    val field = rememberTextFieldState(screen.amountText)
    var refused by rememberSaveable(screen) { mutableStateOf<String?>(null) }
    var showDetails by rememberSaveable { mutableStateOf(false) }
    val amountText = field.text.toString()
    val check = draft.checkAmount(amountText)
    fun submit() {
        if (check is AmountCheck.Valid) onAmountEntered(amountText) else refused = amountText
    }
    val hasMore = draft.reference != null || draft.note != null || draft.hasUncheckedSignature
    Page(
        { TopBar(onBack) { if (hasMore) IconAction(R.drawable.ic_info, R.string.details, { showDetails = true }) } },
        actions = { MainButton(R.string.next, ::submit, enabled = draft.amountPaise != null || amountText.isNotBlank()) },
    ) {
        BigWords(draft.payeeVpa)
        draft.payeeName?.let { name ->
            Text(name, Modifier.padding(top = 6.dp), color = Ui.quiet, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // Anyone can print any name on a code.
            Tag(stringResource(R.string.not_verified), Ui.unknown, Modifier.padding(top = 4.dp))
        }
        val fixed = draft.amountPaise
        if (fixed != null) {
            Text(formatRupees(fixed), Modifier.padding(top = 24.dp), style = Ui.amount)
        } else {
            LargeField(field, R.string.label_amount, "0", Ui.amount, KeyboardType.Decimal, ::submit, Modifier.padding(top = 24.dp), prefix = "₹")
            FieldError((check as? AmountCheck.Invalid)?.takeIf { refused == amountText }?.error?.message())
            draft.minimumPaise?.let { Fact(R.string.label_minimum, formatRupees(it), Modifier.padding(top = 12.dp)) }
        }
        Text(stringResource(R.string.ask_shop), Modifier.padding(top = 12.dp), style = Ui.small, color = Ui.quiet)
    }
    if (showDetails) Sheet({ showDetails = false }) { CodeDetails(draft) }
}

/** What else the code says, in its own words and not the app's. */
@Composable
fun CodeDetails(draft: UpiDraft) {
    SheetTitle(R.string.details)
    draft.reference?.let { Fact(R.string.label_reference, it) }
    draft.note?.let { Fact(R.string.label_note, it) }
    if (draft.hasUncheckedSignature) Text(stringResource(R.string.signature_unchecked), style = Ui.small, color = Ui.quiet)
}

/** A script for the bank's menu: what to choose and what to type, in order. */
@Composable
fun ConfirmScreen(
    screen: Screen.Confirm,
    hint: CellularHint?,
    mayCall: Boolean,
    onPay: () -> Unit,
    onUsePhoneApp: () -> Unit,
    onScanAgain: () -> Unit,
    onBack: () -> Unit,
) {
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var checkedBank by rememberSaveable(screen) { mutableStateOf(false) }
    val top: @Composable () -> Unit = { TopBar(onBack) { IconAction(R.drawable.ic_info, R.string.help, { showHelp = true }) } }
    val blocker = screen.blocker
    if (blocker != null) {
        StatePage(
            Dots.CROSS,
            Ui.unknown,
            stringResource(R.string.rejected_title),
            stringResource(blocker.message(), formatRupees(UssdBanking.LIMIT_PAISE)),
            top = top,
        ) {
            OtherButton(R.string.online_title, { showHelp = true }, icon = R.drawable.ic_wifi_high)
            MainButton(R.string.scan_again, onScanAgain, icon = R.drawable.ic_qr_code)
        }
    } else {
        Page(
            top,
            actions = {
                if (screen.earlier != null) PayingTwice(screen.earlier, checkedBank) { checkedBank = it }
                if (hint != null) Warning(stringResource(hint.message))
                if (screen.hasInternet) OtherButton(R.string.online_title, { showHelp = true }, icon = R.drawable.ic_wifi_high)
                // Android's own question sounds broader than what the app does.
                if (!screen.byPhoneApp && !mayCall) Text(stringResource(R.string.call_permission), style = Ui.small, color = Ui.quiet)
                MainButton(
                    if (screen.byPhoneApp) R.string.open_dialer else R.string.open_bank_menu,
                    onPay,
                    icon = R.drawable.ic_phone,
                    enabled = screen.earlier == null || checkedBank,
                )
            },
        ) {
            if (screen.byPhoneApp) {
                Step(stringResource(R.string.menu_code))
                Step(stringResource(R.string.menu_send_money))
            }
            WhatToType(screen.draft.payeeVpa, screen.amountPaise)
        }
    }
    if (showHelp) {
        Sheet({ showHelp = false }) {
            PaymentHelp(screen.byPhoneApp) {
                if (blocker == null && !screen.byPhoneApp) {
                    OtherButton(R.string.use_phone_app, {
                        showHelp = false
                        onUsePhoneApp()
                    })
                }
            }
        }
    }
}

/** Stays behind the bank's dialog, so that the details can be read while typing. */
@Composable
fun BankMenuScreen(screen: Screen.BankMenu, onReport: (UserReport) -> Unit, onBack: () -> Unit) {
    Page(
        { TopBar(onBack) },
        actions = {
            TwoButtons(
                { OtherButton(R.string.not_paid, { onReport(UserReport.SAYS_NOT_PAID) }, it) },
                { OtherButton(R.string.paid, { onReport(UserReport.SAYS_PAID) }, it) },
            )
        },
    ) { WhatToType(screen.payeeVpa, screen.amountPaise) }
}

@Composable
private fun WhatToType(payeeVpa: String, amountPaise: Long) {
    Step(payeeVpa, label = stringResource(R.string.menu_upi_id)) { CopyButton(payeeVpa) }
    Step(formatRupees(amountPaise), label = stringResource(R.string.label_amount))
    Step(stringResource(R.string.menu_pin), isLast = true)
    Text(stringResource(R.string.check_name), Modifier.padding(start = 28.dp, top = 2.dp), style = Ui.small, color = Ui.unknown)
}

@Composable
private fun CopyButton(vpa: String) {
    val context = LocalContext.current
    IconAction(R.drawable.ic_copy, R.string.copy, { context.copyVpa(vpa) })
}

/** The one place on this path where full sentences are needed: money could be taken twice. */
@Composable
private fun PayingTwice(earlier: PaymentAttempt, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Warning(stringResource(R.string.earlier_unresolved, formatTime(earlier.createdAtMillis)))
    Row(
        Modifier.fillMaxWidth().clip(Ui.shape).toggleable(checked, role = Role.Checkbox, onValueChange = onChecked).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = null)
        Text(stringResource(R.string.checked_bank), style = Ui.small)
    }
}

@Composable
fun PaymentHelp(byPhoneApp: Boolean, otherWay: @Composable () -> Unit = {}) {
    SheetTitle(R.string.ussd_title)
    NumberedSteps(stringResource(if (byPhoneApp) R.string.ussd_steps else R.string.bank_menu_steps))
    Text(stringResource(R.string.ussd_caveat), style = Ui.small, color = Ui.quiet)
    otherWay()
    SheetTitle(R.string.online_title)
    Text(stringResource(R.string.online_advice))
}

/** Typing straight onto the page, without a box. */
@Composable
private fun LargeField(
    state: TextFieldState,
    @StringRes label: Int,
    placeholder: String,
    style: TextStyle,
    keyboard: KeyboardType,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    prefix: String = "",
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val spoken = stringResource(label)
    val isEmpty = state.text.isEmpty()
    Row(modifier.fillMaxWidth()) {
        if (prefix.isNotEmpty()) Text(prefix, style = style, color = if (isEmpty) Ui.faint else Ui.paper)
        BasicTextField(
            state,
            Modifier.weight(1f).focusRequester(focus).semantics { contentDescription = spoken },
            textStyle = style.copy(color = Ui.paper),
            lineLimits = TextFieldLineLimits.SingleLine,
            cursorBrush = SolidColor(Ui.paper),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = keyboard, imeAction = ImeAction.Done),
            onKeyboardAction = { onDone() },
            decorator = { field ->
                if (isEmpty) Text(placeholder, style = style, color = Ui.faint)
                field()
            },
        )
    }
}

@Composable
private fun FieldError(@StringRes error: Int?) {
    if (error != null) Text(stringResource(error), Modifier.padding(top = 8.dp), color = Ui.refused)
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
