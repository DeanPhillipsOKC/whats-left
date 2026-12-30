package dev.whatsleft.app.home

import android.animation.ValueAnimator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import kotlin.coroutines.coroutineContext
import kotlin.math.atan2

/** Something done at home by somebody at [stand], to the thing [at] this point. */
internal data class Doing(val at: Offset, val stand: Offset, val sleeps: Boolean = false, /** Takes hours. */ val long: Boolean = false, val loud: Boolean = false, val cooks: Boolean = false)

/** A few words that rise, in green when they are about something quiet. */
internal data class Rise(val words: String, val loud: Boolean = false)

/** The survivor in the picture of the home, and what moves while something is being done. It changes nothing in the game. */
internal class Walker(at: Offset) {
    var at by mutableStateOf(at)
        private set
    var angle by mutableFloatStateOf(0.6f)
        private set

    /** Which foot is in front while they walk. */
    var step by mutableIntStateOf(0)
        private set

    /** Until it has been shown. */
    var busy by mutableStateOf(false)
        private set

    /** From 0 to 1 while they work. */
    var work by mutableFloatStateOf(0f)
        private set

    /** How dark the night is that they sleep through. */
    var night by mutableFloatStateOf(0f)
        private set

    /** Words that rise from where they stand, and how far. */
    var rising by mutableStateOf<Pair<List<Rise>, Float>?>(null)
        private set

    /** What is being done, while it is. */
    var doing by mutableStateOf<Doing?>(null)
        private set

    private var skip = false

    /** What is left goes by at once. */
    fun finish() {
        skip = true
    }

    /** Walks to where it is done, does what takes time there, and then lets the game go on. */
    suspend fun act(doing: Doing, then: () -> List<Rise>) {
        if (busy) return
        busy = true
        skip = false
        try {
            for (next in pathTo(at, doing.stand)) walk(next)
            (doing.at - at).let { angle = atan2(it.y, it.x) }
            this.doing = doing
            if (doing.sleeps) over(900) { night = it } else over(if (doing.loud) 1500 else if (doing.long) 900 else 350) { work = it }
            work = 0f
            this.doing = null
            val words = then()
            if (doing.sleeps) over(700) { night = 1 - it }
            night = 0f
            busy = false
            if (words.isNotEmpty()) over(1100) { rising = words to it }
        } finally {
            busy = false
            this.doing = null
            work = 0f
            night = 0f
            rising = null
        }
    }

    private suspend fun walk(to: Offset) {
        val from = at
        val far = (to - from).getDistance()
        if (far < 0.05f) return
        angle = atan2(to.y - from.y, to.x - from.x)
        over((far * 160).toInt()) {
            at = from + (to - from) * it
            step = if (it >= 1f) 0 else listOf(1, 0, -1, 0)[(it * far * 5).toInt() % 4]
        }
    }

    /** Calls [show] with 0 to 1 in this time. The phone's own setting for animations counts. */
    private suspend fun over(millis: Int, show: (Float) -> Unit) {
        val time = millis * (if (ValueAnimator.areAnimatorsEnabled()) coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f else 0f)
        if (time > 0f && !skip) {
            val start = withFrameMillis { it }
            do {
                val passed = withFrameMillis { (it - start) / time }.coerceAtMost(1f)
                show(passed)
            } while (passed < 1f && !skip)
        }
        show(1f)
    }
}

/** Parts of the house and yard, by the doors between them. */
private fun zone(at: Offset) = when {
    at.y < 2.9f -> 'N'
    at.y > 6.9f -> 'S'
    at.x !in 1f..7f -> if (at.y < 4.9f) 'N' else 'S'
    at.x < 4f -> 'L'
    else -> 'R'
}

private val DOORS = mapOf(
    "NL" to listOf(Offset(3.2f, 2.5f), Offset(3.2f, 3.3f)),
    "NR" to listOf(Offset(4.9f, 2.5f), Offset(4.9f, 4.2f)),
    "LR" to listOf(Offset(3.6f, 4.75f), Offset(4.4f, 4.75f)),
    "LS" to listOf(Offset(3.6f, 4.75f), Offset(4.3f, 5.1f), Offset(4.2f, 6.3f), Offset(4f, 7.4f)),
    "RS" to listOf(Offset(4.3f, 6.2f), Offset(4f, 7.4f)),
    "NS" to listOf(Offset(7.5f, 2.5f), Offset(7.5f, 7.3f)),
)

/** The corners on the way, through doors only. */
internal fun pathTo(from: Offset, to: Offset): List<Offset> {
    val (here, there) = zone(from) to zone(to)
    val doors = if (here == there) emptyList() else DOORS["$here$there"] ?: DOORS.getValue("$there$here").asReversed()
    return doors + to
}
