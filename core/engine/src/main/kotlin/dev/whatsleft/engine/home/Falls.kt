package dev.whatsleft.engine.home

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.fight.groundOf
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Home
import dev.whatsleft.model.LeftPack
import dev.whatsleft.model.LeftPlace
import dev.whatsleft.model.Life
import dev.whatsleft.model.Neighborhood
import dev.whatsleft.model.SearchState

/** How many more times you can fall before you are dead. At 0 the next one is the end. */
internal fun GameContent.fallsLeft(state: GameState): Int = ((state.home.falls ?: rules.falls.survives) - state.survivor.wounds).coerceAtLeast(0)

/** What you have with you stays where you went down. Your hands are empty after that. */
internal fun Draft.losePack(content: GameContent, died: Boolean) {
    val you = state.survivor
    val room = raid.fellAt?.let { content.groundOf(raid).roomAt(it) }?.id ?: raid.room
    val at = raid.fellAt ?: raid.building.rooms.first { it.id == room }.let { content.groundOf(raid).middleOf(it) }
    if (you.pack.isNotEmpty()) {
        val pack = LeftPack(you.name, died, room, at, you.pack, you.honed.filterKeys { weapon -> you.pack.any { it.item == weapon } }, you.features)
        changeRaid { it.copy(packs = it.packs + pack) }
    }
    changeSurvivor { it.copy(pack = emptyList(), inHand = null, worn = emptySet(), honed = it.honed.filterKeys { weapon -> state.home.stash.any { stack -> stack.item == weapon } }) }
}

/** Nobody is in there any more. When there is still a pack in it, the building stays as it is now until somebody has taken that. */
internal fun Draft.markPlace(neighborhood: Neighborhood) {
    val packs = raid.packs.filter { it.pack.isNotEmpty() }
    val building = raid.building
    val before = state.home.left
    val others = before.filter { it.place != building.id }
    if (packs.isEmpty() && others.size == before.size) return
    val place = LeftPlace(
        building.id, raid.since, building.rooms.filter { it.search != SearchState.UNTOUCHED || it.searching != null }.map { it.id }.toSet(),
        building.prize.opened, building.feature?.used == true, raid.crowd?.dead.orEmpty().size, packs,
    )
    changeHome { it.copy(left = if (packs.isEmpty()) others else others + place) }
    changeHome { it.copy(places = neighborhood.placesFor(it)) }
}

/** The next morning, in your own bed. Either somebody brought you and your pack, or you came home with nothing. */
internal fun Draft.wakeUp(content: GameContent, neighborhood: Neighborhood) {
    val by = raid.broughtBy
    if (by == null) losePack(content, died = false) else if (raid.building.prize.opened) changeSurvivor { it.copy(prizes = it.prizes + 1) }
    markPlace(neighborhood)
    // As much as it takes to get home. The night does the rest, as it does for anybody.
    changeSurvivor { it.copy(health = 1) }
    endRaid()
    unpackForHome(content, neighborhood)
    endDay(content, neighborhood)
    changeSurvivor { it.copy(falls = it.falls + 1, wounds = it.wounds + 1, healsIn = content.rules.falls.nights) }
    record(HomeEvent.WokeUp(state.you, by))
}

/** You are dead, and what you had on you stays there. */
internal fun Draft.bury(content: GameContent, neighborhood: Neighborhood) {
    if (state.isAtHome) return
    losePack(content, died = true)
    markPlace(neighborhood)
}

internal fun Home.withDead(name: String, movedIn: Int): Home = copy(former = former + Life(name, day - movedIn + 1), danger = danger / 2)

/** Those at home who can go on when you are dead. */
internal fun heirs(state: GameState) = state.people.values.filter { it.id != state.you && it.id !in state.raid.team && it.health > 0 }.map { it.id }

/** Somebody from your home goes on. They know the house, so nothing in it changes but the day. */
internal fun Draft.goOnAs(action: HomeAction.GoOnAs, content: GameContent, neighborhood: Neighborhood) {
    val dead = state.survivor
    bury(content, neighborhood)
    changeHome { it.withDead(dead.name, dead.movedIn) }
    // From now on they choose for themselves, hour by hour.
    replaceYou(state.people.getValue(action.who).copy(task = null))
    endRaid()
    endDay(content, neighborhood)
    setTurn(0)
    record(HomeEvent.GoesOn(action.who))
}
