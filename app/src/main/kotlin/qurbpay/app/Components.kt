package qurbpay.app

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** Every screen: content from the top left, actions at the foot, above the keyboard. */
@Composable
fun Page(
    top: @Composable () -> Unit,
    actions: @Composable ColumnScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        top()
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Ui.gutter, vertical = 12.dp),
            content = content,
        )
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Ui.gutter).padding(top = 12.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = actions,
        )
    }
}

@Composable
fun TopBar(onBack: () -> Unit, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(R.drawable.ic_arrow_left, R.string.back, onBack)
        Spacer(Modifier.weight(1f))
        actions()
    }
}

@Composable
fun IconAction(@DrawableRes icon: Int, @StringRes label: Int, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(48.dp)) { Icon(painterResource(icon), stringResource(label), tint = Ui.quiet) }
}

/** One picture, a few words, and at most one quiet line. */
@Composable
fun StatePage(
    dots: Dots,
    color: Color,
    words: String,
    line: String? = null,
    top: @Composable () -> Unit = { Spacer(Modifier.heightIn(min = 56.dp)) },
    onDisplay: (() -> Unit)? = null,
    more: @Composable ColumnScope.() -> Unit = {},
    actions: @Composable ColumnScope.() -> Unit,
) {
    Page(top, actions) {
        DotDisplay(dots, color, Modifier.padding(top = 12.dp).let { if (onDisplay != null) it.clickable(onClick = onDisplay) else it })
        BigWords(words, Modifier.padding(top = 28.dp))
        if (line != null) Text(line, Modifier.padding(top = 2.dp), color = Ui.quiet)
        more()
    }
}

@Composable
fun BigWords(words: String, modifier: Modifier = Modifier) {
    Text(words, modifier.fillMaxWidth().semantics { heading() }, style = Ui.big)
}

/** The one thing to do: paper on ink. */
@Composable
fun MainButton(
    @StringRes label: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    color: Color = Ui.paper,
) {
    Button(
        onClick,
        modifier.fillMaxWidth().heightIn(min = 62.dp),
        enabled = enabled,
        shape = Ui.shape,
        colors = ButtonDefaults.buttonColors(color, Ui.ink, Ui.unlit, Ui.faint),
    ) { ButtonContent(label, icon) }
}

@Composable
fun OtherButton(@StringRes label: Int, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null, enabled: Boolean = true) {
    Button(
        onClick,
        modifier.fillMaxWidth().heightIn(min = 56.dp),
        enabled = enabled,
        shape = Ui.shape,
        colors = ButtonDefaults.buttonColors(Ui.raised, Ui.paper, Ui.raised, Ui.faint),
    ) { ButtonContent(label, icon) }
}

@Composable
private fun ButtonContent(@StringRes label: Int, @DrawableRes icon: Int?) {
    if (icon != null) Icon(painterResource(icon), contentDescription = null, Modifier.padding(end = 10.dp).size(22.dp))
    Text(stringResource(label), style = Ui.name, textAlign = TextAlign.Center)
}

@Composable
fun SquareButton(@DrawableRes icon: Int, @StringRes label: Int, onClick: () -> Unit) {
    Box(Modifier.size(62.dp).clip(Ui.shape).background(Ui.raised).clickable(onClick = onClick), contentAlignment = Alignment.Center) {
        Icon(painterResource(icon), stringResource(label), Modifier.size(24.dp), tint = Ui.paper)
    }
}

/** Two buttons of equal size, the one that goes ahead last. */
@Composable
fun TwoButtons(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        first(Modifier.weight(1f).fillMaxHeight())
        second(Modifier.weight(1f).fillMaxHeight())
    }
}

/** A step to follow in order, joined to the next one by a trail of dots. */
@Composable
fun Step(value: String, isLast: Boolean = false, label: String? = null, action: @Composable (() -> Unit)? = null) {
    // Where the middle of the value is. The dot stands beside it, whatever the text size.
    var middle by remember { mutableFloatStateOf(0f) }
    var columnTop by remember { mutableFloatStateOf(0f) }
    Row(
        Modifier
            .fillMaxWidth()
            .drawBehind {
                val x = 5.dp.toPx()
                val gap = 8.dp.toPx()
                if (!isLast) {
                    // Reaches into the next step and stops short of its dot.
                    var y = columnTop + middle + gap * 1.6f
                    while (y < size.height + gap) {
                        drawCircle(Ui.faint, 1.5.dp.toPx(), Offset(x, y))
                        y += gap
                    }
                }
                drawCircle(Ui.paper, x, Offset(x, columnTop + middle))
            }
            .padding(start = 28.dp, bottom = if (isLast) 0.dp else 18.dp)
            .semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).onPlaced { columnTop = it.positionInParent().y }) {
            if (label != null) Text(label, style = Ui.small, color = Ui.quiet)
            Text(value, Modifier.onPlaced { middle = it.positionInParent().y + it.size.height / 2f }, style = Ui.value)
        }
        action?.invoke()
    }
}

/** A short fact with a dot in its colour. */
@Composable
fun Tag(text: String, color: Color, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(8.dp).background(color, CircleShape))
        Text(text, style = Ui.small, color = color)
    }
}

/** For the few sentences a decision needs, such as a warning about paying twice. */
@Composable
fun Warning(text: String) {
    Row(Modifier.fillMaxWidth().clip(Ui.shape).background(Ui.raised).padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(painterResource(R.drawable.ic_warning), contentDescription = null, Modifier.size(22.dp), tint = Ui.unknown)
        Text(text, style = Ui.small)
    }
}

@Composable
fun Fact(@StringRes label: Int, value: String, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) { }) {
        Text(stringResource(label), style = Ui.small, color = Ui.quiet)
        Text(value, style = Ui.name, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

/** Longer help, for whoever asks for it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    ModalBottomSheet(onClose, containerColor = Ui.raised, contentColor = Ui.paper, shape = Ui.sheet) { SheetContent(content) }
}

@Composable
fun SheetContent(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Ui.gutter).padding(bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        content = content,
    )
}

@Composable
fun SheetTitle(@StringRes title: Int) {
    Text(stringResource(title), Modifier.semantics { heading() }, style = Ui.value)
}

/** Shows lines written as "1. …" with the number set apart. */
@Composable
fun NumberedSteps(text: String) {
    for (line in text.lines()) {
        val (number, words) = Regex("""(\d+)\. (.*)""").matchEntire(line)?.destructured ?: continue
        Row(Modifier.semantics(mergeDescendants = true) { }, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(number, style = Ui.name, color = Ui.faint)
            Text(words)
        }
    }
}
