package qurbpay.app

import android.content.ClipData
import android.content.ClipboardManager
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import qurbpay.payment.AmountCheck
import qurbpay.payment.AmountError
import qurbpay.payment.UpiDraft
import qurbpay.payment.UpiDraftParser
import qurbpay.payment.UssdBanking
import qurbpay.payment.UssdBlocker
import qurbpay.payment.checkAmount
import qurbpay.payment.formatRupees

/** A step of a payment: content in the middle, one action at the foot, above the keyboard. */
@Composable
fun StepPage(
    onBack: () -> Unit,
    onInfo: (() -> Unit)? = null,
    actions: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(onBack) { if (onInfo != null) IconAction(R.drawable.ic_info, R.string.help, onInfo) }
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Qurb.gutter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            content = content,
        )
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Qurb.gutter).padding(top = 12.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = actions,
        )
    }
}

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
    StepPage(onBack, actions = { PrimaryButton(R.string.next, ::submit, enabled = field.text.isNotBlank()) }) {
        Text(stringResource(R.string.label_vpa), Modifier.semantics { heading() }, style = Qurb.quiet, color = Qurb.colors.text2)
        LargeField(
            field,
            label = R.string.enter_vpa,
            placeholder = "name@bank",
            style = Qurb.hero,
            keyboard = KeyboardType.Email,
            onDone = ::submit,
        )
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
    StepPage(
        onBack,
        onInfo = { showDetails = true }.takeIf { hasMore },
        actions = { PrimaryButton(R.string.next, ::submit, enabled = draft.amountPaise != null || amountText.isNotBlank()) },
    ) {
        Payee(draft)
        val fixed = draft.amountPaise
        if (fixed != null) {
            Text(formatRupees(fixed), Modifier.padding(top = 36.dp), style = Qurb.amount, textAlign = TextAlign.Center)
        } else {
            LargeField(
                field,
                label = R.string.label_amount,
                placeholder = "0",
                style = Qurb.amount,
                keyboard = KeyboardType.Decimal,
                onDone = ::submit,
                modifier = Modifier.padding(top = 36.dp),
                prefix = "₹",
            )
            FieldError((check as? AmountCheck.Invalid)?.takeIf { refused == amountText }?.error?.message())
            draft.minimumPaise?.let { Fact(R.string.label_minimum, formatRupees(it), Modifier.padding(top = 12.dp)) }
        }
    }
    if (showDetails) Sheet({ showDetails = false }) { CodeDetails(draft) }
}

@Composable
private fun Payee(draft: UpiDraft) {
    Text(
        draft.payeeVpa,
        Modifier.fillMaxWidth().semantics { heading() },
        style = Qurb.hero,
        textAlign = TextAlign.Center,
    )
    draft.payeeName?.let { name ->
        Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(name, Modifier.weight(1f, fill = false), color = Qurb.colors.text2, maxLines = 2, overflow = TextOverflow.Ellipsis)
            // Anyone can print any name on a code.
            Chip(stringResource(R.string.not_verified), look = Look.ATTENTION)
        }
    }
    Text(stringResource(R.string.ask_shop), Modifier.padding(top = 12.dp), style = Qurb.quiet, color = Qurb.colors.text2, textAlign = TextAlign.Center)
}

/** What else the code says, in its own words and not the app's. */
@Composable
fun CodeDetails(draft: UpiDraft) {
    SheetTitle(R.string.details)
    draft.reference?.let { Fact(R.string.label_reference, it) }
    draft.note?.let { Fact(R.string.label_note, it) }
    if (draft.hasUncheckedSignature) Text(stringResource(R.string.signature_unchecked), style = Qurb.quiet, color = Qurb.colors.text2)
}

/** Shows the way through the bank's menu instead of describing it. */
@Composable
fun ConfirmScreen(screen: Screen.Confirm, hint: CellularHint?, onOpenDialer: () -> Unit, onScanAgain: () -> Unit, onBack: () -> Unit) {
    var showHelp by rememberSaveable { mutableStateOf(false) }
    var checkedBank by rememberSaveable(screen) { mutableStateOf(false) }
    val blocker = screen.blocker
    StepPage(
        onBack,
        onInfo = { showHelp = true },
        actions = {
            if (blocker != null) {
                Attention(stringResource(blocker.message(), formatRupees(UssdBanking.LIMIT_PAISE)))
                OnlineRow { showHelp = true }
                PrimaryButton(R.string.scan_again, onScanAgain)
            } else {
                if (screen.earlier != null) PayingTwice(screen, checkedBank) { checkedBank = it }
                if (hint != null) Attention(stringResource(hint.message))
                if (screen.hasInternet) OnlineRow { showHelp = true }
                PrimaryButton(
                    R.string.open_dialer,
                    onOpenDialer,
                    icon = R.drawable.ic_phone,
                    enabled = screen.earlier == null || checkedBank,
                )
            }
        },
    ) {
        Text(formatRupees(screen.amountPaise), style = Qurb.amount, textAlign = TextAlign.Center)
        CopyableVpa(screen.draft.payeeVpa)
        if (blocker == null) {
            MenuPath()
            Text(
                stringResource(R.string.check_name),
                Modifier.padding(top = 14.dp),
                style = Qurb.quiet,
                color = Qurb.colors.text2,
                textAlign = TextAlign.Center,
            )
        }
    }
    if (showHelp) Sheet({ showHelp = false }) { PaymentHelp() }
}

@Composable
private fun MenuPath() {
    val steps = listOf(R.string.menu_code, R.string.menu_send_money, R.string.menu_upi_id).map { stringResource(it) }
    FlowRow(
        Modifier.padding(top = 32.dp).semantics(mergeDescendants = true) { },
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        steps.forEachIndexed { index, step ->
            if (index > 0) Icon(painterResource(R.drawable.ic_caret_right), contentDescription = null, Modifier.size(16.dp), tint = Qurb.colors.text3)
            Chip(step)
        }
    }
}

@Composable
private fun CopyableVpa(vpa: String) {
    val context = LocalContext.current
    val label = stringResource(R.string.label_vpa)
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(vpa, Modifier.weight(1f, fill = false), style = Qurb.section, textAlign = TextAlign.Center)
        IconAction(
            R.drawable.ic_copy,
            R.string.copy,
            { context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText(label, vpa)) },
            tint = Qurb.colors.green,
        )
    }
}

/** The one place on this path where a full sentence is needed: money could be taken twice. */
@Composable
private fun PayingTwice(screen: Screen.Confirm, checked: Boolean, onChecked: (Boolean) -> Unit) {
    val earlier = screen.earlier ?: return
    Attention(stringResource(R.string.earlier_unresolved, formatTime(earlier.createdAtMillis)))
    Row(
        Modifier.fillMaxWidth().clip(Qurb.radiusM).toggleable(checked, role = Role.Checkbox, onValueChange = onChecked).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked, onCheckedChange = null)
        Text(stringResource(R.string.checked_bank))
    }
}

@Composable
private fun OnlineRow(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(Qurb.radiusL).clickable(onClick = onClick).heightIn(min = 64.dp).padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Tile(Look.HEALTHY, R.drawable.ic_wifi_high)
        Text(stringResource(R.string.online_title), Modifier.weight(1f), style = Qurb.name)
        Icon(painterResource(R.drawable.ic_caret_right), contentDescription = null, Modifier.size(20.dp), tint = Qurb.colors.text3)
    }
}

@Composable
fun PaymentHelp() {
    SheetTitle(R.string.ussd_title)
    NumberedSteps(stringResource(R.string.ussd_steps))
    Text(stringResource(R.string.ussd_caveat), style = Qurb.quiet, color = Qurb.colors.text2)
    SheetTitle(R.string.online_title)
    Text(stringResource(R.string.online_advice))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onClose, containerColor = Qurb.colors.surface, shape = Qurb.sheet) { SheetContent(content) }
}

@Composable
fun SheetContent(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Qurb.gutter).padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        content = content,
    )
}

@Composable
private fun SheetTitle(@StringRes title: Int) {
    Text(stringResource(title), Modifier.semantics { heading() }, style = Qurb.title)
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
    prefix: String? = null,
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val spoken = stringResource(label)
    val isEmpty = state.text.isEmpty()
    val aligned = style.copy(color = Qurb.colors.text, textAlign = if (prefix == null) TextAlign.Center else TextAlign.Start)
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (prefix != null) Text(prefix, style = style, color = if (isEmpty) Qurb.colors.text3 else Qurb.colors.text)
        BasicTextField(
            state,
            Modifier.focusRequester(focus).semantics { contentDescription = spoken }.let { if (prefix == null) it.fillMaxWidth() else it.width(IntrinsicSize.Min).widthIn(min = 28.dp) },
            textStyle = aligned,
            lineLimits = TextFieldLineLimits.SingleLine,
            cursorBrush = SolidColor(Qurb.colors.green),
            keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = keyboard, imeAction = ImeAction.Done),
            onKeyboardAction = { onDone() },
            decorator = { field ->
                if (isEmpty) Text(placeholder, Modifier.let { if (prefix == null) it.fillMaxWidth() else it }, style = aligned, color = Qurb.colors.text3)
                field()
            },
        )
    }
}

@Composable
private fun FieldError(@StringRes error: Int?) {
    if (error != null) Text(stringResource(error), Modifier.padding(top = 8.dp), color = Qurb.colors.error, textAlign = TextAlign.Center)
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
