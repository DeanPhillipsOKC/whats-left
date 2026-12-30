package dev.whatsleft.app.raid

import dev.whatsleft.app.home.HomeGame
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.ItemTag
import dev.whatsleft.engine.fight.FightAction
import dev.whatsleft.engine.gear.GearAction
import dev.whatsleft.engine.home.HomeAction
import dev.whatsleft.engine.goal.GoalAction
import dev.whatsleft.engine.indoors.IndoorAction
import dev.whatsleft.engine.town.TownAction
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.Pace
import dev.whatsleft.model.RandomStream

/** At the door of the first building on the first day. */
internal fun RaidGame.Companion.start(content: GameContent, seed: Long): RaidGame = HomeGame.start(content, seed).out(content)

/** Learns what there is to learn, eats when it helps, and goes to one of the places, after a night if it has to be. */
internal fun HomeGame.out(content: GameContent, place: Int = 0): RaidGame {
    var home = this
    while (true) {
        val legal = home.view.deeds.mapNotNull { it.choice?.action }
        val eat = legal.firstOrNull { it is GearAction.UseItem && ItemTag.FOOD in content.items.getValue(it.item).tags }.takeIf { home.view.energy.value <= 5 }
        val places = legal.filterIsInstance<TownAction.GoOut>()
        val action = legal.firstOrNull { it is HomeAction.Learn } ?: eat ?: if (places.isEmpty()) HomeAction.Sleep else places[place % places.size]
        if (action is TownAction.GoOut) return checkNotNull(home.goOut(action))
        home = home.after(action)
    }
}

/** At the next door for whoever got out, and the same game for everybody else. */
internal fun RaidGame.onward(content: GameContent, place: Int = 0): RaidGame = if (isOut) HomeGame.back(this, content).out(content, place) else this

/** Everything that a button does now, whatever is chosen. Buttons on two things can do the same. */
internal fun RaidView.choices(): List<Choice> = deeds().mapNotNull { it.choice }.distinctBy { it.action }

internal fun RaidView.offers(): List<Offer> = (subjects + packItems + floorItems).mapNotNull { it.offer } + plans.map { it.offer }

internal fun RaidView.deeds(): List<Deed> = offers().flatMap { it.all }.flatMap { listOfNotNull(it, it.sneaking) } + listOfNotNull(guard, end)

/** With the one that has a place of its own. */
internal val Offer.all get() = deeds + listOfNotNull(guard)

/** What it is for, when it is only the way there. */
internal val GameAction.wants: GameAction get() = (this as? GoalAction.GoFor)?.what ?: this

/** What somebody does who taps anywhere: mostly a button, and now and then a place on the floor. One who never leaves sees more. */
internal fun RaidGame.tap(dice: RandomStream, leaves: Boolean = true): GameAction? {
    // With somebody else inside, now and then it is their turn.
    if (view.people.size > 1 && dice.nextInt(3) == 0) return turnTo(view.people.first { !it.isPlayed }.id).tapped(dice, leaves)
    return tapped(dice, leaves)
}

private fun RaidGame.tapped(dice: RandomStream, leaves: Boolean): GameAction? {
    // Nobody plays on without a thought for their health, and whoever never hits back sees little of the later days.
    if (view.fighting && dice.nextInt(3) != 0) view.offerFor(view.startPick(null))?.left?.choice?.let { return it.action }
    if (leaves && view.health.value <= 4) view.subjects.mapNotNull { it.offer }.flatMap { it.deeds }.firstOrNull { it.choice?.action is IndoorAction.Leave }?.let { return it.choice!!.action }
    if (dice.nextInt(12) == 0) view.packItems.firstOrNull { it.offer?.deeds.orEmpty().any { deed -> deed.choice?.action is FightAction.ThrowTo } }?.let { bottle ->
        val places = throws(bottle.item!!).keys.toList()
        if (places.isNotEmpty()) return FightAction.ThrowTo(view.plan.you.id, bottle.item, places[dice.nextInt(places.size)])
    }
    if (dice.nextInt(6) == 0) reach(Pace.WALK).keys.toList().let { if (it.isNotEmpty()) return walk(it[dice.nextInt(it.size)], Pace.WALK) }
    // One thing is tapped and then one of its buttons, so nothing else has to be worked out.
    val things: MutableList<() -> List<Deed>> = ((view.subjects + view.packItems + view.floorItems).map { { it.offer?.all.orEmpty() } } + view.plans.map { { it.offer.deeds } } + { listOfNotNull(view.guard, view.end) }).toMutableList()
    var out: GameAction? = null
    while (things.isNotEmpty()) {
        val actions = things.removeAt(dice.nextInt(things.size))().flatMap { listOfNotNull(it, it.sneaking) }.mapNotNull { it.choice?.action }
        val staying = if (leaves) actions else actions.filter { it !is IndoorAction.Leave && it.wants !is IndoorAction.Leave }
        if (staying.isNotEmpty()) return staying[dice.nextInt(staying.size)]
        out = out ?: actions.firstOrNull()
    }
    return out
}
