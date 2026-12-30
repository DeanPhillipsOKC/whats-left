package dev.whatsleft.simulator

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Gas
import dev.whatsleft.engine.fight.Blow
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.model.EnemyKind
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Place

/** Uses everything there is in a fight: a step back, a shut door, something thrown, furniture, the weapon's own move, a shove, and a guard when nothing else helps. */
class Fighter(private val content: GameContent) {
    private class Option(val action: GameAction, val worth: Double)

    /** Null when there is nothing worth doing. */
    fun choose(view: View): GameAction? {
        val dead = view.deadSeen
        val hunting = dead.filter { it.mood == Mood.HUNTING }
        // Nobody can follow through it.
        if (hunting.size >= 2) view.legal.filterIsInstance<IndoorAction.Shut>().firstOrNull { view.turns(it) == 1 && view.endsTheFight(it) && view.risk(it) == 0 }?.let { return it }
        val options = buildList {
            for (action in view.legal.filterIsInstance<FightAction.Blow>()) blow(view, action)?.let(::add)
            view.legal.filterIsInstance<IndoorAction.PullOver>().filter { view.turns(it) == 1 }.forEach { add(option(view, it, gain = KILL)) }
            if (view.bites.isNotEmpty()) {
                view.legal.firstOrNull { it is FightAction.Guard && view.price(it).health == 0 }?.let { guard ->
                    // Whoever is too heavy to fall only bites again.
                    val falls = dead.any { it.id in view.bites && !content.rules.fight.kinds.getValue(it.kind).isHeavy }
                    add(option(view, guard, gain = (if (falls) FALL else 0.0) - ENERGY))
                }
                getAway(view)?.let { add(option(view, it, gain = if (hunting.any { one -> one.kind == EnemyKind.RUNNER }) 0.0 else AWAY)) }
            }
        }
        return options.maxByOrNull { it.worth }?.takeIf { it.worth > -NEVER }?.action
    }

    private fun option(view: View, action: GameAction, gain: Double) = Option(action, gain - BITE * view.risk(action))

    /** What it does to them, as often as it works, less what it takes from you. */
    private fun blow(view: View, action: FightAction.Blow): Option? {
        val blow = view.blow(action) ?: return null
        val turns = view.turns(action)
        if (turns > 1 && view.bites.isNotEmpty()) return null
        val price = view.price(action)
        val isShot = action is FightAction.Shoot || action is FightAction.Special
        val move = view.survivor.inHand?.let { content.items.getValue(it).move }?.let(content.moves::getValue)
        val bursts = when (blow) { is Blow.Push -> 0; is Blow.Many -> blow.done.sumOf { it.bursts }; is Blow.Hit -> blow.bursts }
        // Nobody strikes themselves dead, burns, or throws away what they still need.
        if (price.health > 0 || bursts >= view.survivor.health || view.feature is Gas && isShot || action is FightAction.Special && move?.flies == true && view.deadSeen.size > 1) return null
        val falls = when (blow) { is Blow.Push -> blow.falls.size; is Blow.Many -> blow.done.count { it.falls && it.healthLeft > 0 }; is Blow.Hit -> 0 }
        val damage = when (blow) { is Blow.Push -> 0; is Blow.Many -> blow.done.sumOf { it.damage }; is Blow.Hit -> blow.damage }
        if (damage == 0 && falls == 0) return null
        val gain = blow.chance / SURE * (view.kills(action) * KILL + falls * FALL + damage) - price.energy * ENERGY - bursts * BITE
        return option(view, action, gain / turns)
    }

    /** As far from all of them as they get, if that is far enough. */
    private fun getAway(view: View): GameAction? {
        val dead = view.deadSeen.filter { !it.isDown && it.mood == Mood.HUNTING }.map { it.at }.ifEmpty { return null }
        val to = view.near.maxByOrNull { place -> dead.minOf { it.away(place) } } ?: return null
        return FightAction.Walk(view.you, to).takeIf { dead.minOf { it.away(to) } > FAR }
    }

    private companion object {
        /** In percent. */
        const val SURE = 100.0

        /** Squared, in points: so far away that nobody bites right after the next turn. */
        const val FAR = 60

        /** What each thing is worth, with a point of damage as 1. */
        const val KILL = 3.0
        const val FALL = 1.5
        const val AWAY = 1.0
        const val BITE = 2.0
        const val ENERGY = 0.5
        const val NEVER = 1_000.0
    }
}

/** The distance in points, squared. Another floor is far away. */
internal fun Place.away(from: Place): Int = if (below != from.below) 1_000_000 else (x - from.x).let { it * it } + (y - from.y).let { it * it }
