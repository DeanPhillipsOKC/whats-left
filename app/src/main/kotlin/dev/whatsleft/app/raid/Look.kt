package dev.whatsleft.app.raid

import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The one look of the game, by day and by night: a dark building lit by the lamp, over a dock of paper. */
internal object Look {
    val night = Color(0xFF12151C)
    val paper = Color(0xFFF1EBDD)
    val card = Color(0xFFFFFBF1)
    val ink = Color(0xFF25252A)
    val soft = Color(0xFF6B665C)
    val line = Color(0xFFD3C9B4)

    /** Red means danger, and nothing else. */
    val danger = Color(0xFFB4311F)

    /** The same on the dark. */
    val alarm = Color(0xFFFF6B52)

    /** Nobody hears it. */
    val quiet = Color(0xFF3F6B45)

    /** Chosen or found. */
    val lamp = Color(0xFFF2B84B)
    val chip = Color(0xFFE5DCC8)
    val edge = Color(0xFFCDBFA5)
    val deadChip = Color(0xFFEBCFC4)
    val deadInk = Color(0xFF7D1E10)
}

/** Heights grow with the size of the letters that the player set on the phone, and never with a text. */
@Composable
internal fun Dp.grown(): Dp = this * LocalDensity.current.fontScale.coerceIn(1f, 1.6f)

/** Hears every text on the screen, and whether it was cut off. Only tests listen. */
internal val LocalReader = staticCompositionLocalOf<((String, Boolean) -> Unit)?> { null }

/** Height of a line of text, as a share of the size of its letters. */
private const val LINE = 1.08f

/** Newsreader, or the phone's own letters for numbers in badges. Where [least] is given, letters shrink to fit, down to that size on a phone set to normal letters. */
@Composable
internal fun Words(
    text: String,
    modifier: Modifier = Modifier,
    size: Int = 15,
    bold: Boolean = false,
    color: Color = Look.ink,
    lines: Int = Int.MAX_VALUE,
    least: Int = size,
    align: TextAlign = TextAlign.Start,
    plain: Boolean = false,
    glow: Boolean = false,
    wraps: Boolean = true,
) {
    val reader = LocalReader.current
    val style = TextStyle(
        color = color,
        fontSize = size.sp,
        // With letters that shrink, the lines shrink along.
        lineHeight = if (least < size) TextStyle.Default.lineHeight else (size * LINE).sp,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        fontFamily = if (plain) FontFamily.SansSerif else Newsreader,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
        textAlign = align,
        shadow = if (glow) Shadow(Color.Black, Offset(0f, 2f), 14f) else null,
    )
    BasicText(
        text, modifier, style,
        onTextLayout = reader?.let { read -> { read(text, it.hasVisualOverflow) } },
        maxLines = lines,
        overflow = if (wraps) TextOverflow.Ellipsis else TextOverflow.Clip,
        softWrap = wraps,
        autoSize = if (least < size) TextAutoSize.StepBased((least / LocalDensity.current.fontScale.coerceAtLeast(1f)).sp, size.sp, 0.25.sp) else null,
    )
}

/** Between two things in the dock. */
internal val GAP = 8.dp
