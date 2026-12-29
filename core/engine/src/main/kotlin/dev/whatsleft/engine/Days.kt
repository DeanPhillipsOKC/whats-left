package dev.whatsleft.engine

import dev.whatsleft.content.DayRules
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.HourRules
import dev.whatsleft.model.GameAction
import dev.whatsleft.model.GameEvent
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Neighborhood
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.Survivor

/** The hours of light that are left today, also while the survivor is in a building. */
internal fun GameState.lightLeft(day: DayRules, hour: HourRules): Int =
    (day.light - home.hour - if (raid.status == RaidStatus.ACTIVE) hoursInside(hour) else 0).coerceAtLeast(0)

/** Nobody goes out in the dark, or while somebody else is out. */
internal fun outActions(state: GameState, content: GameContent): List<GameAction> =
    if (state.raid.team.isNotEmpty() || state.lightLeft(content.rules.day, content.rules.hour) == 0) emptyList() else state.home.places.map { GameAction.GoOut(it.building.id) }

/** The survivor is carried over, and the clock and the noise of the building start fresh. */
internal fun Draft.goOut(action: GameAction.GoOut, content: GameContent) {
    val place = state.home.places.first { it.building.id == action.to }
    // One that was left behind is no longer the one that turns up later.
    changeSurvivor { it.copy(honed = it.honed.filterKeys { weapon -> it.pack.any { stack -> stack.item == weapon } || state.home.stash.any { stack -> stack.item == weapon } }) }
    changeRaid { place.copy(startedAt = state.turn, team = listOf(state.you)) }
    changeHome { it.copy(places = it.places - place, searched = it.searched + (action.to to it.day)) }
    passHours(content.rules.day.road)
    record(GameEvent.BuildingEntered(action.to))
}

/** An hour that has begun counts as a whole one. */
internal fun Draft.comeHome(content: GameContent, neighborhood: Neighborhood) {
    val turns = content.rules.hour.turns
    passHours((state.turn - raid.startedAt + turns - 1) / turns + content.rules.day.road)
    val noise = content.rules.home.noise
    val isLate = state.home.hour > content.rules.day.light
    val isLoud = raid.loudest >= noise.loudFrom
    // However many places somebody goes to, their noise alone never brings anybody to a quiet home.
    val followed = if (isLoud && state.home.loudRaids == 0) noise.afterLoudRaid else 0
    if (isLoud) changeHome { it.copy(loudRaids = it.loudRaids + 1) }
    changeHomeNoise(followed + if (isLate) noise.afterDark else 0, content)
    unpackForHome(content, neighborhood)
}

internal fun Draft.passHours(hours: Int) {
    if (hours == 0) return
    changeHome { it.copy(hour = it.hour + hours) }
    record(GameEvent.HoursPassed(hours))
}

internal fun GameContent.sleepHealth(survivor: Survivor): Int = rules.home.sleep.health + skill(survivor) { sleep } + rules.home.books.filter(survivor::knows).sumOf { it.sleep }

/** Nobody is woken or hurt at night, whoever comes to the fence. One who has nothing left goes hungry, which never takes the last health. */
internal fun Draft.sleep(content: GameContent, neighborhood: Neighborhood) {
    restore(content.sleepHealth(state.survivor), energy = 0, content)
    growOverNight(content)
    nightVisit(content)
    newDay(content, neighborhood)
}

/** Before anybody comes, so that what they trample is missing in the morning. */
internal fun Draft.growOverNight(content: GameContent) = grow(content.rules.home.garden.perNight, content)

/** What every night does to a home, whoever was in it. */
internal fun Draft.newDay(content: GameContent, neighborhood: Neighborhood) {
    changeHomeNoise(-content.rules.home.noise.fallsPerNight, content)
    changeHome { it.copy(day = it.day + 1, danger = it.danger + 1, hour = 0, loudRaids = 0) }
    changeHome { it.copy(places = neighborhood.placesFor(it)) }
    record(GameEvent.DayBegan(state.home.day))
}
