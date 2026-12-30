package dev.whatsleft.simulator

import dev.whatsleft.content.GameContent
import dev.whatsleft.content.Gas
import dev.whatsleft.engine.fight.Blow
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.Mood
import dev.whatsleft.model.Pace
import dev.whatsleft.model.Place

/** Uses everything there is in a fight: a shut door, something thrown, furniture, the weapon's own move, somebody to hold one of them, and a guard for the last moment. */
class Fighter(private val content: GameContent) {
    private class Option(val action: FightAction, blow: Blow, view: View) {
        val price = view.price(action)
        val chance = blow.chance
        val kills = view.kills(action)
        val falls = when (blow) { is Blow.Push -> blow.falls.size; is Blow.Many -> blow.done.count { it.falls }; is Blow.Hit -> 0 }
        val damage = when (blow) { is Blow.Push -> 0; is Blow.Many -> blow.done.sumOf { it.damage }; is Blow.Hit -> blow.damage }
        val goes = view.goes(action)
        val bursts = when (blow) { is Blow.Push -> 0; is Blow.Many -> blow.done.sumOf { it.bursts }; is Blow.Hit -> blow.bursts }
    }

    /** Null when there is nothing worth doing for whoever is played. */
    fun choose(view: View): GameAction? {
        if (view.actions == 0) return null
        val energy = view.survivor.energy
        val dead = view.deadSeen
        val loses = view.survivor.inHand?.let { content.items.getValue(it).move }?.let(content.moves::getValue)?.flies == true && dead.size > 1
        // About two for each of them: one to kill it, and one for a guard.
        val needed = 2 * (dead.size - 1)
        val options = view.legal.filterIsInstance<FightAction>().mapNotNull { action -> view.blow(action)?.let { Option(action, it, view) } }
            // Nobody strikes themselves dead, burns, or throws away what they still need. What may fail and costs energy has to be worth it.
            .filter { it.price.health == 0 && it.bursts < view.survivor.health && !(view.feature is Gas && (it.action is FightAction.Shoot || it.action is FightAction.Special)) && !(loses && it.action is FightAction.Special) }
            .filter { it.price.energy == 0 || it.chance == SURE && it.kills > 0 || energy - it.price.energy >= needed || it.kills + it.falls > it.price.energy && energy - it.price.energy >= 2 }
        val guard = FightAction.Guard(view.you).takeIf { it in view.legal && view.price(it).health == 0 }
        val last = view.actions == 1
        val bites = view.bites
        val bitten = bites.isNotEmpty()
        options.filter { it.chance == SURE && it.kills > 0 && !(it.goes && bitten) }.maxWithOrNull(compareBy({ it.kills }, { -it.price.energy }, { !it.goes }))?.let { return it.action }
        // One goes down and a guard stops the next. Any more than that, and it is time to go.
        if (!last && bites.size > if (guard != null) 2 else 1) getAway(view)?.let { return it }
        view.legal.filterIsInstance<IndoorAction.PullOver>().firstOrNull { !(view.goes(it) && bitten) }?.let { return it }
        if (last) helpEachOther(view)?.let { return it }
        if (last && bitten) {
            // A shove costs nothing, so it saves what little is left.
            if (energy <= 3) options.firstOrNull { !it.goes && it.action is FightAction.Shove && bites.size == 1 && it.action.target in bites }?.let { return it.action }
            guard?.let { return it }
            options.filter { !it.goes }.maxWithOrNull(compareBy({ it.kills + it.falls }, { it.chance }))?.let { return it.action }
        }
        // Nothing gets through to it, so they stay out of its way.
        if (!last && bitten && options.none { !it.goes && (it.damage > 0 || it.falls > 0) }) getAway(view)?.let { return it }
        if (!last || !bitten) {
            // Several at once: the more it gets, the better. One: down it goes, and then nobody misses it.
            options.filter { !it.goes && (it.falls > 0 && !last || it.kills > 0 || it.damage > 2) }.maxWithOrNull(compareBy({ it.kills * 3 + it.falls * 2 + it.damage }, { it.chance }, { -it.price.energy }))?.let { return it.action }
        }
        if (!bitten && view.others.isEmpty() && dead.count { it.mood == Mood.HUNTING } >= 2) view.legal.filterIsInstance<IndoorAction.Shut>().firstOrNull(view::endsTheFight)?.let { return it }
        return options.filter { !it.goes && it.damage > 0 }.maxWithOrNull(compareBy({ it.damage }, { it.chance }))?.action
    }

    /** One of two: a hold stops a bite for nothing, whomever it is for. When that can't be, they call it over before the other one falls. */
    private fun helpEachOther(view: View): GameAction? {
        val other = view.others.firstOrNull() ?: return null
        if (view.bites.size > 1) return null
        val bites = view.bites.ifEmpty { other.bites }
        view.legal.filterIsInstance<FightAction.Hold>().firstOrNull { it.target in bites && !(view.goes(it) && view.bites.isNotEmpty()) }?.let { return it }
        return FightAction.Call(view.you).takeIf { it in view.legal && view.bites.isEmpty() && other.actions == 0 && other.risk >= other.survivor.health && view.risk + other.risk < view.survivor.health }
    }

    /** As far from all of them as they get, if that is far enough. */
    private fun getAway(view: View): GameAction? {
        val dead = view.deadSeen.filter { !it.isDown && it.mood == Mood.HUNTING }.map { it.at }.ifEmpty { return null }
        val to = view.reach(Pace.WALK).keys.maxByOrNull { place -> dead.minOf { it.away(place) } } ?: return null
        return FightAction.Walk(view.you, to).takeIf { dead.minOf { it.away(to) } > FAR }
    }

    private companion object {
        /** In percent. */
        const val SURE = 100

        /** Squared, in points: nearly a square. */
        const val FAR = 60
    }
}

/** The distance in points, squared. Another floor is far away. */
internal fun Place.away(from: Place): Int = if (below != from.below) 1_000_000 else (x - from.x).let { it * it } + (y - from.y).let { it * it }
