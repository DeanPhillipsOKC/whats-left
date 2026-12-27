package dev.whatsleft.app.raid

import android.animation.ValueAnimator
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import dev.whatsleft.model.GameAction
import kotlin.coroutines.coroutineContext

/** One motion being shown. [before] is the game it started from. */
internal class Show(val before: RaidGame, val motion: Motion?) {
    var now by mutableIntStateOf(if (motion == null) AT_REST else 0)
        private set

    /** Until the action has been shown. A tap then finishes it and does nothing else. */
    var busy by mutableStateOf(motion != null)
        private set

    /** The action whose button was pressed, while it is being shown. */
    val pressed: GameAction? get() = if (busy) motion?.action else null

    fun finish() {
        busy = false
        now = AT_REST
    }

    /** Calls [notice] for each beat when it is reached. Beats that are skipped are never noticed. */
    suspend fun play(notice: (Beat) -> Unit) {
        if (motion == null) return
        val scale = coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f
        if (scale <= 0f) return finish()
        val start = withFrameMillis { it }
        val coming = ArrayDeque(motion.beats)
        while (now != AT_REST) {
            withFrameMillis { time ->
                // It may have been finished since the last frame.
                if (now != AT_REST) {
                    val passed = ((time - start) / scale).toInt()
                    while (coming.isNotEmpty() && coming.first().at <= passed) notice(coming.removeFirst())
                    if (passed >= motion.busy) busy = false
                    now = if (passed >= motion.busy + LONGEST_TAIL) AT_REST else passed
                }
            }
        }
    }

    private companion object {
        /** Everything has faded by then. */
        const val LONGEST_TAIL = Ms.PRINT
    }
}

/** Shows how [game] came about when it takes the place of another. A screen that opens on a game shows it as it is. */
@Composable
internal fun play(game: RaidGame): Show {
    val last = remember { arrayOf(game) }
    val show = remember(game) {
        val moves = last[0] !== game && ValueAnimator.areAnimatorsEnabled()
        Show(last[0], if (moves) game.motion else null).also { last[0] = game }
    }
    val context = LocalContext.current
    val buzzer = remember { Buzzer(context) }
    LaunchedEffect(show) { show.play(buzzer::notice) }
    return show
}

/** For the button that was pressed, which fills up while its action is shown. */
internal val LocalShow = compositionLocalOf<Show?> { null }

/** While something moves, a tap anywhere finishes it, and no button under the finger hears of it. */
internal fun Modifier.tapFinishes(show: Show) = pointerInput(show) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        if (!show.busy) return@awaitEachGesture
        show.finish()
        down.consume()
        do {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}
