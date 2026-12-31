package dev.whatsleft.engine.home

import dev.whatsleft.content.GameContent
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.backgroundOf
import dev.whatsleft.engine.become
import dev.whatsleft.engine.gear.drop
import dev.whatsleft.engine.plusStack
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.Home
import dev.whatsleft.model.Life
import dev.whatsleft.model.Neighborhood
import dev.whatsleft.model.RandomStream
import dev.whatsleft.model.Survivor
import dev.whatsleft.model.SurvivorId
import dev.whatsleft.model.shuffled

/** With no board and no thing left, there is nothing for a stranger to live in. */
internal fun Home.isBare() = things.isEmpty() && boards.values.all { it == 0 }

/** What a death costs: every board, and the newest thing. */
private fun Draft.damageHome() {
    val lost = state.home.things.lastOrNull()
    changeHome { home -> home.copy(things = home.things.dropLast(1), boards = FenceSide.entries.associateWith { 0 }) }
    record(HomeEvent.HomeDamaged(lost))
}

/** The next morning, with somebody new in the house. What the dead one had on them stays where they died. The stranger brings what goes with who they were. */
internal fun Draft.moveIn(content: GameContent, neighborhood: Neighborhood) {
    val rules = content.rules
    val dead = state.survivor
    val diedAtHome = state.isAtHome
    val former = state.home.former + Life(dead.name, state.home.day - dead.movedIn + 1)
    if (diedAtHome) changeHome { home -> home.copy(stash = dead.pack.fold(home.stash) { stash, stack -> stash.plusStack(stack) }) }
    damageHome()
    val names = RandomStream(state.home.seed).shuffled(rules.home.names.drop(1))
    // You could have chosen one of these for yourself.
    val used = former.map { it.name } + state.people.values.map { it.name }
    val name = names.firstOrNull { it.name !in used }?.name ?: "Stranger ${former.size + 1}"
    changeHome { it.copy(former = former, danger = it.danger / 2) }
    endDay(content, neighborhood, isVisited = false)
    val stranger = Survivor(
        SurvivorId(maxOf(state.people.keys.maxOf { it.value }, former.size) + 1), name, rules.survivor.health, rules.survivor.energy, rules.survivor.stats, pack = emptyList(), inHand = null, worn = emptySet(),
        // The work that went into a weapon is still in it.
        honed = dead.honed.filterKeys { weapon -> state.home.stash.any { it.item == weapon } }, movedIn = state.home.day,
    )
    replaceYou(stranger)
    setTurn(0)
    endRaid(state.home.places.firstOrNull() ?: raid)
    record(HomeEvent.MovedIn(name))
    val background = content.backgroundOf(stranger.id.value, state.home.seed)
    become(background, content)
    record(HomeEvent.Settled(stranger.id, background))
}
