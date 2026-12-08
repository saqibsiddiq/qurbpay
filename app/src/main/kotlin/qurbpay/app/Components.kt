package qurbpay.app

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

private val pagePadding = 20.dp

/** A page with a back button, scrolling content and actions that stay within reach of the thumb. */
@Composable
fun Page(
    @StringRes title: Int,
    onBack: () -> Unit,
    actions: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        TopBar(title, onBack)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = pagePadding, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
        if (actions != null) {
            Column(Modifier.padding(horizontal = pagePadding, vertical = 12.dp), content = actions)
        }
    }
}

@Composable
fun TopBar(@StringRes title: Int, onBack: () -> Unit) {
    Row(Modifier.padding(start = 8.dp, end = pagePadding, top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.back)) }
        Text(
            stringResource(title),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.padding(start = 4.dp).semantics { heading() },
        )
    }
}

@Composable
fun MainButton(@StringRes label: Int, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick,
        modifier.fillMaxWidth().heightIn(min = 56.dp),
        enabled = enabled,
        shape = MaterialTheme.shapes.medium,
    ) {
        Text(stringResource(label), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

/** Groups facts or instructions that belong together. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp), content = content)
    }
}

/** For things the user must not miss. */
@Composable
fun Notice(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        shape = MaterialTheme.shapes.medium,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text, Modifier.padding(16.dp))
    }
}

@Composable
fun Detail(
    @StringRes label: Int,
    value: String,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.bodyLarge,
    maxLines: Int = 3,
) {
    Column(modifier.semantics(mergeDescendants = true) { }) {
        Text(
            stringResource(label),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = style, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
    }
}

/** Shows lines written as "1. …" with the number set apart. Other lines are shown as they are. */
@Composable
fun NumberedSteps(text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (line in text.lines()) {
            val step = Regex("""(\d+)\. (.*)""").matchEntire(line)
            Row(Modifier.semantics(mergeDescendants = true) { }) {
                if (step != null) {
                    Box(
                        Modifier.size(26.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            step.groupValues[1],
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
                Text(
                    step?.groupValues?.get(2) ?: line,
                    Modifier.padding(start = if (step != null) 12.dp else 0.dp, top = 1.dp),
                )
            }
        }
    }
}

/** Colour and symbol always go together, so that the meaning does not depend on seeing colour. */
enum class Tone(@param:DrawableRes val icon: Int) {
    UNCERTAIN(R.drawable.ic_unknown),
    CONFIRMED(R.drawable.ic_check),
    REFUSED(R.drawable.ic_close),
    RETURNED(R.drawable.ic_return),

    /** The user's own note. It must not look like a confirmation. */
    NOTE(R.drawable.ic_note),
    ;

    val container: Color
        @Composable get() = when (this) {
            UNCERTAIN -> MaterialTheme.colorScheme.tertiaryContainer
            CONFIRMED -> MaterialTheme.colorScheme.primaryContainer
            REFUSED -> MaterialTheme.colorScheme.errorContainer
            RETURNED, NOTE -> MaterialTheme.colorScheme.surfaceContainerHighest
        }

    val content: Color
        @Composable get() = when (this) {
            UNCERTAIN -> MaterialTheme.colorScheme.onTertiaryContainer
            CONFIRMED -> MaterialTheme.colorScheme.onPrimaryContainer
            REFUSED -> MaterialTheme.colorScheme.onErrorContainer
            RETURNED, NOTE -> MaterialTheme.colorScheme.onSurface
        }
}

@Composable
fun ToneSymbol(tone: Tone, modifier: Modifier = Modifier) {
    Box(modifier.size(40.dp).background(tone.container, CircleShape), contentAlignment = Alignment.Center) {
        Icon(painterResource(tone.icon), contentDescription = null, Modifier.size(22.dp), tint = tone.content)
    }
}

/** The outcome, first and largest, with what it does and does not mean. */
@Composable
fun StatusPanel(tone: Tone, status: String, explanation: String?) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = tone.container, contentColor = tone.content) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(painterResource(tone.icon), contentDescription = null, Modifier.size(32.dp))
            Text(status, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            if (explanation != null) Text(explanation)
        }
    }
}

@Composable
fun MessageScreen(
    message: String,
    action: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier,
    title: String? = null,
    tone: Tone? = null,
) {
    Column(
        modifier = modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (tone != null) ToneSymbol(tone, Modifier.size(64.dp))
        if (title != null) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { heading() },
            )
        }
        Text(message, textAlign = TextAlign.Center)
        Button(onAction, Modifier.padding(top = 8.dp).heightIn(min = 48.dp), shape = MaterialTheme.shapes.medium) { Text(action) }
    }
}
