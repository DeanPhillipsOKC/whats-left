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
 * whole turn is heard at the end of this one. One of the dead that screams is only counted while somebody sees it, or this would give it away.
 */
internal fun GameContent.noiseAhead(state: GameState, cost: ActionCost, hush: Int = 0): NoiseAhead {
    val raid = state.raid
    val crowd = checkNotNull(raid.crowd)
    val noise = rules.noise
    val turns = cost.turns.coerceAtLeast(1)
    val screams = crowd.inView(groundOf(raid)).filter { it.mood == Mood.HUNTING && !it.isDown }.sumOf { rules.fight.of(it).screams }
    val constant = screams + (ringing(raid)?.noise ?: 0)
    val levels = (1..turns).runningFold(raid.noise) { level, part ->
        val turn = state.turn + part
        val falls = hush + if (turn % noise.fallsEveryTurns == 0) noise.fallsBy else 0
        val own = share(cost.noise, turns, part - 1) + if (part == 1) crowd.people.values.sumOf { it.noise } else 0
        ((level - falls).coerceAtLeast(0) + own + constant + raid.lures.filter { it.from == turn }.sumOf { it.noise }).coerceAtMost(noise.max)
    }
    val marks = listOf(noise.wakeSleepers.at, noise.drawRunner.at, noise.drawGroup.at, noise.swarm.at)
    return NoiseAhead(levels.last(), levels.zipWithNext().flatMap { (from, to) -> marks.filter { it in from + 1..to } }.maxOrNull())
}
