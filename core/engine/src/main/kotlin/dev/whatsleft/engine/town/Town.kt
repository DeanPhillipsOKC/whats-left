package dev.whatsleft.engine.town

import dev.whatsleft.content.DayRules
import dev.whatsleft.content.GameContent
import dev.whatsleft.content.HourRules
import dev.whatsleft.engine.Draft
import dev.whatsleft.engine.home.changeHomeNoise
import dev.whatsleft.engine.home.markPlace
import dev.whatsleft.engine.home.passHours
import dev.whatsleft.engine.home.unpackForHome
import dev.whatsleft.engine.indoors.sayGoodbye
import dev.whatsleft.engine.indoors.withPlaces
import dev.whatsleft.engine.raid.hoursInside
import dev.whatsleft.model.GameState
import dev.whatsleft.model.Neighborhood
import dev.whatsleft.model.RaidStatus
import dev.whatsleft.model.RandomStream

/** The hours of light that are left today, also while the survivor is in a building. */
internal fun GameState.lightLeft(day: DayRules, hour: HourRules): Int =
    (day.light - home.hour - if (raid.status == RaidStatus.ACTIVE) hoursInside(hour) else 0).coerceAtLeast(0)

/** Nobody goes out in the dark, or while somebody else is out. */
internal fun outActions(state: GameState, content: GameContent): List<TownAction> =
    if (state.raid.team.isNotEmpty() || state.lightLeft(content.rules.day, content.rules.hour) == 0) emptyList() else state.home.places.map { TownAction.GoOut(it.building.id) }

/** The survivor is carried over, and the clock and the noise of the building start fresh. */
internal fun Draft.goOut(action: TownAction.GoOut, content: GameContent, random: RandomStream) {
    val place = state.home.places.first { it.building.id == action.to }
    // One that was left behind is no longer the one that turns up later.
    changeSurvivor { it.copy(honed = it.honed.filterKeys { weapon -> it.pack.any { stack -> stack.item == weapon } || state.home.stash.any { stack -> stack.item == weapon } }) }
    changeRaid { place.copy(startedAt = state.turn, team = listOf(state.you)) }
    changeHome { it.copy(places = it.places - place, searched = it.searched + (action.to to it.day)) }
    changeRaid { content.withPlaces(state, random).raid }
    passHours(content.rules.day.road)
    record(TownEvent.BuildingEntered(action.to))
}

/** An hour that has begun counts as a whole one. */
internal fun Draft.comeHome(content: GameContent, neighborhood: Neighborhood) {
    val turns = content.rules.hour.turns
    passHours((state.turn - raid.startedAt + turns - 1) / turns + content.rules.day.road)
    markPlace(neighborhood)
    val noise = content.rules.home.noise
    val isLate = state.home.hour > content.rules.day.light
    val isLoud = raid.loudest >= noise.loudFrom
    // However many places somebody goes to, their noise alone never brings anybody to a quiet home.
    val followed = if (isLoud && state.home.loudRaids == 0) noise.afterLoudRaid else 0
    if (isLoud) changeHome { it.copy(loudRaids = it.loudRaids + 1) }
    changeHomeNoise(followed + if (isLate) noise.afterDark else 0, content)
    unpackForHome(content, neighborhood, more = sayGoodbye(content))
}
