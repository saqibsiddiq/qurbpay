package qurbpay.app

import android.animation.ValueAnimator
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A state's colours. Each is always shown with a symbol and words as well. */
enum class Look {
    /** Nothing needs attention, or a payment authority has confirmed. */
    HEALTHY,

    /** Something is on its way. The only look that moves. */
    MOVING,
    ATTENTION,
    ERROR,

    /** A fact without judgement, such as the user's own note. It must not look like a confirmation. */
    NEUTRAL,
    ;

    val fill: Color
        @Composable get() = when (this) {
            HEALTHY, MOVING -> Qurb.colors.surface
            ATTENTION -> Qurb.colors.attentionBg
            ERROR -> Qurb.colors.errorBg
            NEUTRAL -> Qurb.colors.neutralBg
        }

    val ring: Color
        @Composable get() = when (this) {
            HEALTHY -> Qurb.colors.healthyRing
            MOVING -> Qurb.colors.neutralBg
            ATTENTION -> Qurb.colors.attentionRing
            ERROR -> Qurb.colors.errorRing
            NEUTRAL -> Qurb.colors.neutralRing
        }

    val tint: Color
        @Composable get() = when (this) {
            HEALTHY -> Qurb.colors.healthy
            MOVING -> Qurb.colors.green
            ATTENTION -> Qurb.colors.attention
            ERROR -> Qurb.colors.error
            NEUTRAL -> Qurb.colors.neutral
        }
}

/** QurbSpace's status mark: a disc with a wide, faint ring. While something moves, a green light travels round it. */
@Composable
fun StatusMark(look: Look, @DrawableRes icon: Int, modifier: Modifier = Modifier, size: Dp = 168.dp) {
    val fill = look.fill
    val ring = look.ring
    val light = Qurb.colors.green
    // Still if the user has turned animations off.
    val moves = look == Look.MOVING && remember { ValueAnimator.areAnimatorsEnabled() }
    val turned = if (moves) {
        val angle by rememberInfiniteTransition().animateFloat(0f, 360f, infiniteRepeatable(tween(1600, easing = LinearEasing)))
        angle
    } else {
        0f
    }
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val width = this.size.width * 8f / 168f
            val inset = Offset(width / 2, width / 2)
            val oval = Size(this.size.width - width, this.size.height - width)
            drawOval(fill, inset, oval)
            drawOval(ring, inset, oval, style = Stroke(width))
            if (look == Look.MOVING) drawArc(light, turned - 90f, 120f, false, inset, oval, style = Stroke(width, cap = StrokeCap.Round))
        }
        Icon(painterResource(icon), contentDescription = null, Modifier.size(size * 0.36f), tint = look.tint)
    }
}

@Composable
fun TopBar(onBack: () -> Unit, @StringRes title: Int? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconAction(R.drawable.ic_arrow_left, R.string.back, onBack)
        if (title != null) {
            Text(stringResource(title), Modifier.padding(start = 4.dp).semantics { heading() }, style = Qurb.title)
        }
        Spacer(Modifier.weight(1f))
        actions()
    }
}

@Composable
fun IconAction(@DrawableRes icon: Int, @StringRes label: Int, onClick: () -> Unit, tint: Color = Qurb.colors.text2) {
    IconButton(onClick, Modifier.size(48.dp)) { Icon(painterResource(icon), stringResource(label), tint = tint) }
}

/** The one thing to do on a screen. */
@Composable
fun PrimaryButton(
    @StringRes label: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    @DrawableRes icon: Int? = null,
    enabled: Boolean = true,
    color: Color = Qurb.colors.button,
) {
    Button(
        onClick,
        modifier.fillMaxWidth().heightIn(min = 60.dp),
        enabled = enabled,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(color, Color.White, color.copy(alpha = 0.3f), Color.White),
    ) { ButtonContent(label, icon) }
}

@Composable
fun SecondaryButton(@StringRes label: Int, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null, enabled: Boolean = true) {
    OutlinedButton(
        onClick,
        modifier.heightIn(min = 54.dp),
        enabled = enabled,
        shape = CircleShape,
        colors = ButtonDefaults.outlinedButtonColors(Qurb.colors.surface, Qurb.colors.text, Color.Transparent, Qurb.colors.text3),
        border = BorderStroke(1.dp, Qurb.colors.border),
    ) { ButtonContent(label, icon) }
}

@Composable
fun QuietButton(@StringRes label: Int, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null) {
    TextButton(onClick, modifier.heightIn(min = 48.dp), colors = ButtonDefaults.textButtonColors(contentColor = Qurb.colors.green)) {
        ButtonContent(label, icon)
    }
}

@Composable
private fun ButtonContent(@StringRes label: Int, @DrawableRes icon: Int?) {
    if (icon != null) Icon(painterResource(icon), contentDescription = null, Modifier.padding(end = 8.dp).size(22.dp))
    Text(stringResource(label), style = Qurb.button, textAlign = TextAlign.Center)
}

/** A short fact on a pill, such as a step or a state. */
@Composable
fun Chip(text: String, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null, dot: Color? = null, look: Look? = null) {
    Row(
        modifier
            .clip(CircleShape)
            .background(look?.fill?.takeIf { look != Look.HEALTHY } ?: Qurb.colors.surface)
            .heightIn(min = 34.dp)
            .padding(horizontal = 13.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (dot != null) Box(Modifier.size(9.dp).background(dot, CircleShape))
        if (icon != null) Icon(painterResource(icon), contentDescription = null, Modifier.size(17.dp), tint = look?.tint ?: Qurb.colors.text2)
        Text(text, style = Qurb.name, color = look?.tint ?: Qurb.colors.text)
    }
}

/** The state in the middle of the screen: a mark, two or three words, and at most one quiet line. */
@Composable
fun StatePage(
    look: Look,
    @DrawableRes icon: Int,
    words: String,
    line: String? = null,
    top: @Composable () -> Unit = { Spacer(Modifier.heightIn(min = 56.dp)) },
    onMark: (() -> Unit)? = null,
    below: @Composable ColumnScope.() -> Unit = {},
    actions: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        top()
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = Qurb.gutter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            StatusMark(look, icon, if (onMark != null) Modifier.clip(CircleShape).clickable(onClick = onMark) else Modifier)
            // Full width: the tight spacing made a short Hindi word measure too narrow and break.
            Text(words, Modifier.fillMaxWidth().padding(top = 24.dp).semantics { heading() }, style = Qurb.hero, textAlign = TextAlign.Center)
            if (line != null) Text(line, Modifier.padding(top = 8.dp), color = Qurb.colors.text2, textAlign = TextAlign.Center)
            below()
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = Qurb.gutter).padding(top = 12.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            content = actions,
        )
    }
}

/** For the few sentences a decision needs, such as a warning about paying twice. */
@Composable
fun Attention(text: String, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(Qurb.radiusL).background(Qurb.colors.attentionBg).padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(painterResource(R.drawable.ic_warning), contentDescription = null, Modifier.size(22.dp), tint = Qurb.colors.attention)
        Text(text)
    }
}

/** A state's symbol in a tile, at the start of a row. */
@Composable
fun Tile(look: Look, @DrawableRes icon: Int) {
    Box(
        Modifier.size(44.dp).background(if (look == Look.HEALTHY || look == Look.MOVING) Qurb.colors.greenSoft else look.fill, Qurb.radiusM),
        contentAlignment = Alignment.Center,
    ) { Icon(painterResource(icon), contentDescription = null, Modifier.size(22.dp), tint = look.tint) }
}

@Composable
fun Fact(@StringRes label: Int, value: String, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) { }) {
        Text(stringResource(label), style = Qurb.meta, color = Qurb.colors.text3)
        Text(value, style = Qurb.name, maxLines = 4, overflow = TextOverflow.Ellipsis)
    }
}

/** Shows lines written as "1. …" with the number set apart. */
@Composable
fun NumberedSteps(text: String) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        for (line in text.lines()) {
            val (number, words) = Regex("""(\d+)\. (.*)""").matchEntire(line)?.destructured ?: continue
            Row(Modifier.semantics(mergeDescendants = true) { }, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(24.dp).background(Qurb.colors.greenSoft, CircleShape), contentAlignment = Alignment.Center) {
                    Text(number, style = Qurb.meta.copy(fontWeight = Qurb.button.fontWeight), color = Qurb.colors.green)
                }
                Text(words)
            }
        }
    }
}

/** Two buttons of equal width, the one that goes ahead last. */
@Composable
fun EqualPair(first: @Composable (Modifier) -> Unit, second: @Composable (Modifier) -> Unit) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        first(Modifier.weight(1f).fillMaxHeight())
        second(Modifier.weight(1f).fillMaxHeight())
    }
}
