package dev.whatsleft.app.town

import android.animation.ValueAnimator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.geometry.Offset
import dev.whatsleft.model.NeighborhoodId
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.atan2

/** How long it takes to fly down into a neighborhood, and back. */
private const val FLIGHT = 620
private const val STROLL = 900
private const val EACH_HOUR = 800

/** What of the town is on the screen, and your own person on its roads. It changes nothing in the game. */
internal class Trip(start: NeighborhoodId?, home: NeighborhoodId) {
    /** The neighborhood that is or was last shown. */
    var part by mutableStateOf(start ?: home)
        private set

    /** At 0 it is the whole city, and at 1 the neighborhood. In between, one turns into the other. */
    var zoom by mutableFloatStateOf(if (start == null) 0f else 1f)
        private set

    /** Where the map is going, so that what is under it can change at once. */
    var isInside by mutableStateOf(start != null)
        private set

    /** The way that is being walked, and how far along it is. */
    var way by mutableStateOf<Way?>(null)
        private set
    var share by mutableFloatStateOf(0f)
        private set

    /** How many hours the walk has taken so far. */
    var passed by mutableFloatStateOf(0f)
        private set

    val isWalking: Boolean get() = way != null

    private var flight = 0
    private var skip = false

    /** What is left of a walk goes by at once. */
    fun finish() {
        skip = true
    }

    suspend fun into(next: NeighborhoodId, millis: Int = FLIGHT) {
        if (zoom > 0f && part != next) fly(0f, (millis * 0.7f).toInt())
        part = next
        fly(1f, millis)
    }

    suspend fun whole(millis: Int = FLIGHT) = fly(0f, millis)

    private suspend fun fly(to: Float, millis: Int) {
        val mine = ++flight
        val from = zoom
        isInside = to == 1f
        if (from != to) over(millis) { if (mine == flight) zoom = from + (to - from) * it * it * (3 - 2 * it) }
    }

    /** All the way to another place, and then [arrive]. */
    suspend fun walk(way: Way, hours: Int, to: NeighborhoodId, arrive: () -> Unit) {
        if (isWalking) return
        skip = false
        share = 0f
        passed = 0f
        this.way = way
        try {
            if (way.sight == Sight.CITY) whole(520) else into(to, 300)
            over(if (way.sight == Sight.CITY) EACH_HOUR * hours + 500 else STROLL) {
                share = it
                passed = hours * it
            }
            if (way.sight == Sight.CITY) into(to, 560)
            arrive()
        } finally {
            this.way = null
            passed = 0f
        }
    }

    /** Calls [show] with 0 to 1 in this time. The phone's own setting for animations counts. */
    private suspend fun over(millis: Int, show: (Float) -> Unit) {
        val time = millis * (if (ValueAnimator.areAnimatorsEnabled()) coroutineContext[MotionDurationScale]?.scaleFactor ?: 1f else 0f)
        if (time > 0f && !(skip && isWalking)) {
            val start = withFrameMillis { it }
            do {
                val passed = withFrameMillis { (it - start) / time }.coerceAtMost(1f)
                show(passed)
            } while (passed < 1f && !(skip && isWalking))
        }
        show(1f)
    }
}

/** Where somebody is after this [share] of the way, and where they look, on a picture with these sides. */
internal fun List<Offset>.at(share: Float, wide: Float, high: Float): Pair<Offset, Float> {
    val legs = zipWithNext { one, next -> Offset((next.x - one.x) * wide, (next.y - one.y) * high).getDistance() }
    var left = share * legs.sum()
    val leg = legs.indexOfFirst { length -> (left <= length).also { if (!it) left -= length } }.let { if (it < 0) legs.lastIndex else it }
    val (one, next) = this[leg] to this[leg + 1]
    // They look a few steps ahead, or every bend would turn them around.
    val ahead = this[minOf(lastIndex, leg + 3)]
    val part = if (legs[leg] == 0f) 1f else (left / legs[leg]).coerceIn(0f, 1f)
    return one + (next - one) * part to atan2((ahead.y - one.y) * high, (ahead.x - one.x) * wide)
}

/** Toward you. */
internal const val FRONT = (PI / 2).toFloat()
