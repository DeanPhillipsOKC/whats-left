package dev.whatsleft.engine.indoors

import dev.whatsleft.content.ActionCost
import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.engine.fight.of
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Mood

/** What an action does to the noise by the end of it. [passes] is the highest mark it sets off, or null for none. */
data class NoiseAhead(val to: Int, val passes: Int?)

/**
 * The same sums as at the end of each turn, without doing anything, for something with this [cost] that nothing stops. What takes no
 * whole turn is heard at the end of this one. The first [quiet] turns only bring them there.
 * Whoever [stopsAlarm] does so with the last one. One of the dead that screams is only counted while somebody sees it, or this would give it away.
 */
internal fun GameContent.noiseAhead(state: GameState, cost: ActionCost, isLow: Boolean = false, quiet: Int = 0, stopsAlarm: Boolean = false): NoiseAhead {
    val raid = state.raid
    val crowd = checkNotNull(raid.crowd)
    val noise = rules.noise
    val turns = cost.turns.coerceAtLeast(1)
    val screams = crowd.inView(groundOf(raid)).filter { it.mood == Mood.HUNTING && !it.isDown }.sumOf { rules.fight.of(it).screams }
    val alarm = ringing(raid)?.noise ?: 0
    val levels = (1..turns).runningFold(raid.noise) { level, part ->
        val turn = state.turn + part
        val own = (if (part > quiet) share(cost.noise, turns - quiet, part - 1 - quiet) else 0) + if (part == 1) crowd.people.values.sumOf { it.noise } else 0
        val made = own + screams + (if (stopsAlarm && part == turns) 0 else alarm) + raid.lures.filter { it.from == turn }.sumOf { it.noise }
        // What was heard outside is over.
        val from = if (level >= noise.draws.at) noise.draws.dropsTo else level
        if (made > 0) (from + made).coerceAtMost(noise.max) else (from - if (isLow) noise.fallsLyingLow else noise.falls).coerceAtLeast(0)
    }
    val marks = listOf(noise.wakeSleepers.at, noise.draws.at)
    return NoiseAhead(if (levels.last() >= noise.draws.at && turns > 0) noise.draws.dropsTo else levels.last(), levels.zipWithNext().flatMap { (from, to) -> marks.filter { it in from + 1..to } }.maxOrNull())
}
