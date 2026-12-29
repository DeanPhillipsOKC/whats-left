package dev.whatsleft.engine

import dev.whatsleft.content.GameContent
import dev.whatsleft.model.FenceSide
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.Home
import dev.whatsleft.model.Life
import dev.whatsleft.model.Neighborhood
import dev.whatsleft.model.RaidStatus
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
    record(GameEvent.HomeDamaged(lost))
}

/** The next morning, with somebody new in the house. What the dead one had on them stays where they died. */
internal fun Draft.moveIn(content: GameContent, neighborhood: Neighborhood) {
    val rules = content.rules
    val dead = state.survivor
    val diedAtHome = raid.status == RaidStatus.LEFT
    val former = state.home.former + Life(dead.name, state.home.day - state.home.movedIn + 1)
    if (diedAtHome) changeHome { home -> home.copy(stash = dead.pack.fold(home.stash) { stash, stack -> stash.plusStack(stack) }) }
    damageHome()
    val names = RandomStream(state.home.seed).shuffled(rules.home.names.drop(1))
    val name = names.getOrNull(former.size - 1) ?: "Stranger ${former.size + 1}"
    changeSurvivor {
        Survivor(
            SurvivorId(dead.id.value + 1), name, rules.survivor.health, rules.survivor.energy, rules.survivor.stats, pack = emptyList(), inHand = null, worn = emptySet(),
            // The work that went into a weapon is still in it.
            honed = dead.honed.filterKeys { weapon -> state.home.stash.any { it.item == weapon } },
        )
    }
    changeHome { it.copy(former = former, danger = it.danger / 2) }
    growOverNight(content)
    newDay(content, neighborhood)
    changeHome { it.copy(movedIn = it.day) }
    setTurn(0)
    changeRaid { (state.home.places.firstOrNull() ?: it).copy(status = RaidStatus.LEFT) }
    record(GameEvent.MovedIn(name))
}
