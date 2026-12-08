package qurbpay.app

import android.animation.ValueAnimator
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.hypot

private const val SIDE = 13

/** Pictures of 13 by 13 dots, like a QR code or the screen of a basic phone. Words always stand beside them. */
enum class Dots(picture: String) {
    CODE(
        """
        #####.#.#####
        #...#...#...#
        #.#.#.#.#.#.#
        #...#...#...#
        #####.#.#####
        .............
        #.#.#.##.#.#.
        .............
        #####.#..##.#
        #...#..#...#.
        #.#.#.#..#..#
        #...#..##..#.
        #####.#...#.#
        """,
    ),
    QUESTION(
        """
        .............
        ....#####....
        ...##...##...
        ...##...##...
        ........##...
        .......##....
        ......##.....
        ......##.....
        .............
        ......##.....
        ......##.....
        .............
        .............
        """,
    ),
    CHECK(
        """
        .............
        .............
        ...........#.
        ..........##.
        .........##..
        ........##...
        .#.....##....
        .##...##.....
        ..##.##......
        ...###.......
        ....#........
        .............
        .............
        """,
    ),
    CROSS(
        """
        .............
        .............
        ..#.......#..
        ..##.....##..
        ...##...##...
        ....##.##....
        .....###.....
        ....##.##....
        ...##...##...
        ..##.....##..
        ..#.......#..
        .............
        .............
        """,
    ),
    BACK(
        """
        .............
        ....#........
        ...##........
        ..########...
        .##########..
        ..####....##.
        ...##......#.
        ....#......#.
        ...........#.
        ..........##.
        ....#######..
        ....######...
        .............
        """,
    ),
    NOTE(
        """
        .............
        .............
        .###########.
        .............
        .............
        .#########...
        .............
        .............
        .###########.
        .............
        .............
        .######......
        .............
        """,
    ),
    CAMERA(
        """
        .............
        ....#####....
        .###########.
        .#.........#.
        .#...###...#.
        .#..#...#..#.
        .#..#...#..#.
        .#..#...#..#.
        .#...###...#.
        .#.........#.
        .###########.
        .............
        .............
        """,
    ),

    /** Not a picture but a signal leaving the phone, drawn while a message is on its way. */
    SIGNAL(".............\n".repeat(13)),
    ;

    private val rows = picture.trimIndent().trim().lines()

    init {
        require(rows.size == SIDE && rows.all { it.length == SIDE }) { "$name must be $SIDE by $SIDE" }
    }

    fun isLit(x: Int, y: Int) = rows[y][x] == '#'
}

@Composable
fun DotDisplay(dots: Dots, color: Color, modifier: Modifier = Modifier, size: Dp = 208.dp) {
    // Still if the user has turned animations off.
    val moves = dots == Dots.SIGNAL && remember { ValueAnimator.areAnimatorsEnabled() }
    val phase = if (moves) {
        val travelled by rememberInfiniteTransition().animateFloat(0f, WAVE, infiniteRepeatable(tween(1400, easing = LinearEasing)))
        travelled
    } else {
        WAVE / 2
    }
    Canvas(modifier.size(size)) {
        val cell = this.size.width / SIDE
        for (y in 0 until SIDE) for (x in 0 until SIDE) {
            val light = when {
                dots == Dots.SIGNAL -> signal(x, y, phase)
                dots.isLit(x, y) -> 1f
                else -> 0f
            }
            drawCircle(lerp(Ui.unlit, color, light), cell * 0.36f, Offset((x + 0.5f) * cell, (y + 0.5f) * cell))
        }
    }
}

private const val WAVE = 6f

/** Rings spreading from the left edge, as if from the phone in the hand. */
private fun signal(x: Int, y: Int, phase: Float): Float {
    val distance = hypot(x + 1f, y - 6f)
    if (abs(y - 6) > x + 1.5f) return 0f
    val fromRing = abs((distance - phase).mod(WAVE).let { minOf(it, WAVE - it) })
    return (1.4f - fromRing).coerceIn(0f, 1f)
}
